package nz.ac.aut.pdc.p2;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.*;
import nz.ac.aut.pdc.shared.JsonCodec;
import static nz.ac.aut.pdc.p2.SalesDao.*;

/** Checks original ledger facts and creates full releases only during an authorized whole reversal. */
final class SalesLedger {
    private SalesLedger() {}

    static List<String> activeHandoffs(Connection c,String sale) throws SQLException {
        return Sql.rows(c,"""
                select distinct h.document_id from aftersale_counter_quota h
                join doc_line l on l.line_id=h.original_line_id where l.document_id=? order by h.document_id
                """,sale).stream().map(row->str(row,"DOCUMENT_ID")).toList();
    }

    static boolean hasEffectiveAfterSale(Connection c,String sale) throws Exception {
        if(!activeHandoffs(c,sale).isEmpty())return true;
        var open=Sql.rows(c,"""
                select r.redemption_id,r.aftersale_id from redemption r join doc_line orig on orig.line_id=r.original_sale_line_id
                join doc_line consumed on consumed.line_id=r.source_line_id where orig.document_id=? and r.effect='CONSUME' and not exists
                (select 1 from redemption rel join doc_line reversal_line on rel.source_line_id=reversal_line.line_id
                 join reversal v on v.document_id=reversal_line.document_id
                 where rel.reverse_of_id=r.redemption_id and rel.effect='RELEASE' and rel.amount=r.amount
                 and rel.original_sale_line_id=r.original_sale_line_id and rel.aftersale_id=r.aftersale_id
                 and reversal_line.quantity=consumed.quantity and v.target_document_id=r.aftersale_id)
                """,sale);
        return !open.isEmpty();
    }
    static void reverseAllocations(Store.Tx tx,String original,String reversal,Map<String,String> reverseLines) throws Exception {
        for(var r:Sql.rows(tx.c(),"select * from redemption where aftersale_id=? and effect='CONSUME'",original)) {
            String line=reverseLines.get(str(r,"SOURCE_LINE_ID"));
            require(line!=null && tx.target().equals(reversal),"Missing reversal line / 冲销行不存在");
            Sql.update(tx.c(),"insert into redemption(redemption_id,source_line_id,aftersale_id,original_sale_line_id,kind,effect,amount,opened,quality_problem,reason_text,reverse_of_id,request_key) values(?,?,?,?,?,'RELEASE',?,?,?,?,?,?)",
                    Store.id("REL"),line,original,str(r,"ORIGINAL_SALE_LINE_ID"),str(r,"KIND"),money(r,"AMOUNT"),
                    r.get("OPENED"),r.get("QUALITY_PROBLEM"),str(r,"REASON_TEXT"),str(r,"REDEMPTION_ID"),tx.key());
        }
    }

    /** The v1 opening sale has a smaller receipt than an interactive checkout. Read its original postings. */
    static boolean verifySeedSale(Connection c,String target,String key,String snapshot) throws Exception {
        if(!"SALE-DEMO-01".equals(target) || !DemoData.seedKey(target).equals(key))return false;
        var posting=Sql.one(c,"""
                select i.canonical_input,i.actor_id,d.created_by,d.confirmed_by,i.created_at,d.confirmed_at,
                       r.completed_at,r.commit_ordinal,s.gross_total,s.discount_total,s.paid_total,s.paid_confirmed,
                       s.promotion_snapshot,m.amount_signed,e.detail_snapshot
                from op_intent i join op_result r on r.request_key=i.request_key
                join document d on d.document_id=r.document_id and d.document_id=i.target_id
                join sale s on s.document_id=d.document_id
                join money_entry m on m.request_key=i.request_key and m.document_id=d.document_id
                join doc_event e on e.document_id=d.document_id and e.actor_id=i.actor_id and e.occurred_at=d.confirmed_at
                where i.kind='SEED_SALE' and i.request_key=? and d.document_id=? and d.kind='SALE'
                and m.leg_key='SETTLEMENT' and m.reverse_of_id is null and e.action='SALE_CONFIRM'
                and r.commit_ordinal<=(select last_ordinal from commit_counter where singleton_id=1)
                """,key,target);
        if(posting.isEmpty())return false;
        var canonical=JsonCodec.tree(str(posting,"CANONICAL_INPUT"));
        var receipt=JsonCodec.tree(snapshot);
        var event=JsonCodec.tree(str(posting,"DETAIL_SNAPSHOT"));
        String operator=str(posting,"ACTOR_ID");
        BigDecimal paid=money(posting,"PAID_TOTAL");
        if(!canonical.path("seed").isIntegralNumber() || canonical.path("seed").asInt()!=1
                || !target.equals(canonical.path("target").asText()) || !target.equals(receipt.path("target").asText())
                || !"clerk.b".equals(operator) || !operator.equals(receipt.path("actor").asText()) || !operator.equals(posting.get("CREATED_BY"))
                || !operator.equals(posting.get("CONFIRMED_BY")) || !posting.get("CREATED_AT").equals(posting.get("CONFIRMED_AT"))
                || !posting.get("COMPLETED_AT").equals(posting.get("CONFIRMED_AT")) || !key.equals(event.path("key").asText())
                || paid.compareTo(new BigDecimal(receipt.required("amount").asText()))!=0
                || paid.compareTo(new BigDecimal(event.required("paid").asText()))!=0 || paid.compareTo(money(posting,"AMOUNT_SIGNED"))!=0
                || paid.compareTo(money(posting,"GROSS_TOTAL"))!=0 || money(posting,"DISCOUNT_TOTAL").signum()!=0
                || num(posting,"PAID_CONFIRMED")!=1 || !"NONE".equals(str(posting,"PROMOTION_SNAPSHOT")))return false;
        long ordinal=((Number)posting.get("COMMIT_ORDINAL")).longValue();
        var line=Sql.one(c,"""
                select l.line_id,l.line_kind,l.barcode,l.quantity,s.unit_price_snapshot,s.gross_amount,s.paid_amount,s.discount_amount,
                       s.eligible,s.promotion_snapshot from doc_line l left join sale_line s on s.line_id=l.line_id
                where l.document_id=?
                """,target);
        if(line.isEmpty() || !"SALE".equals(str(line,"LINE_KIND")) || !"SL-DEMO-01".equals(str(line,"LINE_ID"))
                || !"82000003".equals(str(line,"BARCODE")) || num(line,"QUANTITY")!=2
                || ordinal!=2 || paid.compareTo(new BigDecimal("16.00"))!=0
                || money(line,"UNIT_PRICE_SNAPSHOT").multiply(BigDecimal.valueOf(num(line,"QUANTITY"))).compareTo(paid)!=0
                || paid.compareTo(money(line,"PAID_AMOUNT"))!=0 || paid.compareTo(money(line,"GROSS_AMOUNT"))!=0
                || money(line,"DISCOUNT_AMOUNT").signum()!=0 || num(line,"ELIGIBLE")!=0
                || !"NONE".equals(str(line,"PROMOTION_SNAPSHOT")))return false;
        return issued(c,ordinal,str(line,"LINE_ID"),num(line,"QUANTITY"))
                && Sql.count(c,"select count(*) from stock_entry where commit_ordinal=?",ordinal)==1
                && Sql.count(c,"select count(*) from stock_entry where source_line_id=?",str(line,"LINE_ID"))==1
                && Sql.count(c,"select count(*) from money_entry where request_key=? or document_id=?",key,target)==1
                && Sql.count(c,"select count(*) from doc_event where document_id=? and action='SALE_CONFIRM'",target)==1;
    }
    static boolean verify(Connection c,String kind,String target,String key,String snapshot) throws Exception {
        var receipt=JsonCodec.tree(snapshot);
        var r=Sql.one(c,"""
                select r.commit_ordinal,r.completed_at,i.actor_id,i.canonical_input,i.content_hash,d.confirmed_at,d.confirmed_by,d.kind
                from op_result r join op_intent i on i.request_key=r.request_key join document d on r.document_id=d.document_id
                where r.request_key=? and r.document_id=? and i.target_id=r.document_id and i.kind=?
                """,key,target,kind);
        if(r.isEmpty() || !Objects.equals(r.get("CONFIRMED_BY"),r.get("ACTOR_ID"))
                || !Objects.equals(r.get("COMPLETED_AT"),r.get("CONFIRMED_AT"))
                || !kind.equals(r.get("KIND")+"_CONFIRM") || !target.equals(receipt.path("target").asText())
                || !str(r,"ACTOR_ID").equals(receipt.path("actor").asText())) return false;
        long ordinal=((Number)r.get("COMMIT_ORDINAL")).longValue();
        if(ordinal!=receipt.path("ordinal").asLong()) return false;
        String canonical=str(r,"CANONICAL_INPUT");
        if(!Store.digest(canonical).equals(str(r,"CONTENT_HASH")))return false;
        var input=JsonCodec.tree(canonical).required("input");
        var payments=Sql.rows(c,"select amount_signed from money_entry where request_key=? and document_id=? and reverse_of_id is null",
                key,target);
        if(payments.size()!=1 || !same(receipt.required("amount"),money(payments.get(0),"AMOUNT_SIGNED")))return false;
        var event=Sql.one(c,"select detail_snapshot from doc_event where document_id=? and action=? and actor_id=? and occurred_at=?",
                target,kind,r.get("ACTOR_ID"),r.get("CONFIRMED_AT"));
        if(event.isEmpty() || !key.equals(JsonCodec.tree(str(event,"DETAIL_SNAPSHOT")).path("key").asText()))return false;
        Set<String> affected=new TreeSet<>();
        for(var stock:Sql.rows(c,"select distinct l.barcode from stock_entry s join doc_line l on l.line_id=s.source_line_id where s.commit_ordinal=?",ordinal))
            affected.add(str(stock,"BARCODE"));
        Set<String> recorded=new TreeSet<>();
        receipt.required("shelf").fieldNames().forEachRemaining(recorded::add);
        if(!affected.equals(recorded))return false;
        var balances=receipt.required("shelf").properties().iterator();
        while(balances.hasNext()) {
            var item=balances.next();
            if(item.getValue().asLong()!=Sql.count(c,"select coalesce(sum(cast(s.quantity_delta as bigint)),0) from stock_entry s join doc_line l on s.source_line_id=l.line_id where l.barcode=? and s.position='S' and s.commit_ordinal<=?",
                    item.getKey(),ordinal))return false;
        }
        return kind.equals("SALE_CONFIRM")?verifySale(c,target,ordinal,input,receipt):verifyAfter(c,target,key,ordinal,input,receipt);
    }
    private static boolean same(JsonNode node,BigDecimal value) {
        return node.isNumber() && value!=null && node.decimalValue().compareTo(value)==0;
    }
    private static boolean issued(Connection c,long ordinal,String id,int quantity) throws Exception {
        return Sql.count(c,"select count(*) from stock_entry where commit_ordinal=? and source_line_id=? and position='S' and quantity_delta=? and reverse_of_id is null",
                ordinal,id,-quantity)==1;
    }
    private static boolean verifySale(Connection c,String target,long ordinal,JsonNode input,JsonNode receipt) throws Exception {
        var sale=Sql.one(c,"select * from sale where document_id=?",target);
        if(sale.isEmpty() || !same(receipt.required("amount"),money(sale,"PAID_TOTAL")) || !input.required("cashConfirmed").asBoolean()
                || !receipt.required("promotion").asText().equals(str(sale,"PROMOTION_SNAPSHOT")))return false;
        var basket=new LinkedHashMap<String,Sales.Item>();
        for(var node:input.required("items")) {
            var item=JsonCodec.read(node.toString(),Sales.Item.class);
            basket.merge(item.barcode(),item,(left,right)->new Sales.Item(left.lineId(),left.barcode(),left.quantity()+right.quantity()));
        }
        var lines=receipt.required("lines");
        if(lines.size()!=basket.size() || Sql.count(c,"select count(*) from doc_line where document_id=?",target)!=lines.size()
                || Sql.count(c,"select count(*) from stock_entry where commit_ordinal=?",ordinal)!=lines.size())return false;
        BigDecimal total=ZERO;
        for(var l:lines) {
            var fact=Sql.one(c,"select l.barcode,l.quantity,s.* from doc_line l join sale_line s on s.line_id=l.line_id where l.document_id=? and l.line_id=?",target,l.required("lineId").asText());
            if(fact.isEmpty())return false;
            var item=basket.remove(str(fact,"BARCODE"));
            if(item==null || !item.lineId().equals(str(fact,"LINE_ID")) || num(fact,"QUANTITY")!=item.quantity()
                    || !l.required("barcode").asText().equals(item.barcode()) || l.required("quantity").asInt()!=item.quantity()
                    || !l.required("name").asText().equals(str(fact,"PRODUCT_NAME_SNAPSHOT"))
                    || !l.required("unit").asText().equals(str(fact,"UNIT_SNAPSHOT"))
                    || l.required("eligible").asBoolean()!=(num(fact,"ELIGIBLE")==1)
                    || !same(l.required("price"),money(fact,"UNIT_PRICE_SNAPSHOT")) || !same(l.required("gross"),money(fact,"GROSS_AMOUNT"))
                    || !same(l.required("discount"),money(fact,"DISCOUNT_AMOUNT")) || !same(l.required("paid"),money(fact,"PAID_AMOUNT"))
                    || !issued(c,ordinal,item.lineId(),item.quantity()))return false;
            total=total.add(money(fact,"PAID_AMOUNT"));
        }
        return basket.isEmpty() && same(receipt.required("amount"),total);
    }
    private static boolean verifyAfter(Connection c,String target,String key,long ordinal,JsonNode input,JsonNode receipt) throws Exception {
        var form=JsonCodec.read(input.required("input").toString(),AfterSale.Input.class);
        if(Sql.count(c,"select count(*) from doc_event where document_id=? and action='APPLICATION_SUBMIT'",target)>0
                || Sql.count(c,"select count(*) from aftersale_application where document_id=?",target)>0){
            var agreed=Sql.one(c,"""
                    select submitted_by,reviewed_by,reviewed_at,handoff_at,input_snapshot,quote_snapshot from aftersale_application
                    where document_id=? and application_version=? and handoff_key=? and decision='APPROVED'
                    """,target,input.required("version").asLong(),key);
            if(!receipt.required("actor").asText().equals(agreed.get("SUBMITTED_BY"))
                    || agreed.get("REVIEWED_BY")==null || agreed.get("REVIEWED_AT")==null || agreed.get("HANDOFF_AT")==null
                    || !form.equals(JsonCodec.read(str(agreed,"INPUT_SNAPSHOT"),AfterSale.Input.class))
                    || !same(receipt.required("amount"),JsonCodec.tree(str(agreed,"QUOTE_SNAPSHOT")).required("net").decimalValue()))return false;
        }
        var consumed=Sql.rows(c,"""
                select r.source_line_id,r.original_sale_line_id,r.amount,r.kind,r.opened,r.quality_problem,r.reason_text,
                l.quantity,l.disposition,k.loss_id,k.disposition as current_disposition,k.disposition_state
                from redemption r join doc_line l on l.line_id=r.source_line_id join loss_record k on k.source_line_id=l.line_id
                where r.request_key=? and r.aftersale_id=? and l.document_id=? and r.effect='CONSUME' and k.origin='CUSTOMER' and k.source_position is null
                """,key,target,target);
        var expected=receipt.required("dispositions");
        if(consumed.size()!=form.surrenders().size() || expected.size()!=consumed.size())return false;
        var amounts=new HashMap<String,BigDecimal>();
        var ordered=new ArrayList<>(form.surrenders());
        ordered.sort(Comparator.comparing(AfterSale.Surrender::kind).thenComparing(AfterSale.Surrender::lineId));
        var running=new HashMap<String,Quota>();
        BigDecimal net=ZERO;
        for(var line:ordered) {
            var r=consumed.stream().filter(row->line.lineId().equals(row.get("SOURCE_LINE_ID"))).findFirst().orElse(Map.of());
            if(r.isEmpty() || !line.originalLineId().equals(r.get("ORIGINAL_SALE_LINE_ID")) || !line.kind().equals(r.get("KIND"))
                    || line.quantity()!=num(r,"QUANTITY") || !line.disposition().equals(r.get("DISPOSITION"))
                    || (line.opened()?1:0)!=num(r,"OPENED") || (line.quality()?1:0)!=num(r,"QUALITY_PROBLEM")
                    || !Objects.equals(line.reason(),r.get("REASON_TEXT")))return false;
            var quota=running.get(line.originalLineId());
            if(quota==null)quota=before(c,line.originalLineId(),ordinal);
            quota=new Quota(quota.quantity()-line.quantity(),quota.amount().subtract(money(r,"AMOUNT")));
            running.put(line.originalLineId(),quota);
            boolean matches=false;
            for(var e:expected) if(line.lineId().equals(e.path("line").asText()) && line.originalLineId().equals(e.path("original").asText())
                    && line.disposition().equals(e.path("disposition").asText()) && str(r,"LOSS_ID").equals(e.path("loss").asText())
                    && same(e.required("amount"),money(r,"AMOUNT")) && line.quantity()==e.path("quantity").asInt()
                    && quota.quantity()==e.required("remaining").asInt() && same(e.required("remainingAmount"),quota.amount()))matches=true;
            if(!matches)return false;
            if("PENDING".equals(r.get("DISPOSITION_STATE")) && !line.disposition().equals(r.get("CURRENT_DISPOSITION")))return false;
            var amount=money(r,"AMOUNT");amounts.put(line.lineId(),amount);net=net.subtract(amount);
        }
        if(Sql.count(c,"select count(*) from replacement where aftersale_id=?",target)!=form.outgoing().size()
                || Sql.count(c,"select count(*) from stock_entry where commit_ordinal=?",ordinal)!=form.outgoing().size())return false;
        var recordedIssues=receipt.required("issues");
        if(recordedIssues.size()!=form.outgoing().size())return false;
        for(var line:form.outgoing()) {
            var r=Sql.one(c,"select l.barcode,l.quantity,p.* from doc_line l join replacement p on l.line_id=p.line_id where p.line_id=? and p.aftersale_id=?",
                    line.lineId(),target);
            if(r.isEmpty() || !line.barcode().equals(r.get("BARCODE")) || line.quantity()!=num(r,"QUANTITY")
                    || !Objects.equals(line.qualityLineId(),r.get("QUALITY_REDEMPTION_ID")) || !issued(c,ordinal,line.lineId(),line.quantity()))return false;
            boolean matches=false;
            for(var issue:recordedIssues){
                if(line.equals(JsonCodec.read(issue.required("line").toString(),AfterSale.Outgoing.class))
                        && issue.required("name").asText().equals(str(r,"PRODUCT_NAME_SNAPSHOT"))
                        && same(issue.required("amount"),money(r,"REPLACEMENT_AMOUNT"))
                        && same(issue.required("price"),money(r,"UNIT_PRICE_SNAPSHOT")))matches=true;
            }
            if(!matches)return false;
            net=net.add(line.qualityLineId()==null?money(r,"REPLACEMENT_AMOUNT"):amounts.get(line.qualityLineId()));
        }
        return same(receipt.required("amount"),net);
    }

    private record Quota(int quantity,BigDecimal amount) {}
    /** Reconstruct the original entitlement just before this successful confirmation, even after later releases. */
    private static Quota before(Connection c,String original,long ordinal)throws Exception {
        var initial=Sql.one(c,"select l.quantity,s.paid_amount from sale_line s join doc_line l on l.line_id=s.line_id where s.line_id=?",original);
        int quantity=num(initial,"QUANTITY");
        BigDecimal amount=money(initial,"PAID_AMOUNT");
        for(var entry:Sql.rows(c,"""
                select l.quantity,r.amount,r.effect from redemption r join doc_line l on r.source_line_id=l.line_id
                join op_result op on op.request_key=r.request_key where r.original_sale_line_id=? and op.commit_ordinal<?
                """,original,ordinal)){
            int sign="CONSUME".equals(entry.get("EFFECT"))?1:-1;
            quantity-=sign*num(entry,"QUANTITY");
            amount=amount.subtract(money(entry,"AMOUNT").multiply(BigDecimal.valueOf(sign)));
        }
        return new Quota(quantity,amount);
    }
}
