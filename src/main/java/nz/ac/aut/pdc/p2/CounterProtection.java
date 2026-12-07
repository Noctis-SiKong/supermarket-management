package nz.ac.aut.pdc.p2;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.*;
import static nz.ac.aut.pdc.p2.SalesDao.*;

/** Outstanding physical counter instructions. Rows are created and released in the caller's business transaction. */
final class CounterProtection {
    private CounterProtection() {}
    record Allowance(int units,BigDecimal amount) {
        Allowance plus(Allowance other){return new Allowance(Math.addExact(units,other.units),amount.add(other.amount));}
    }
    record Captured(AfterSale.Quote quote,Map<String,Sales.ProductText> itemText) {}
    static void upgrade(Connection c) throws Exception {
        Sql.update(c,"""
                create table aftersale_counter_claim(
                    document_id varchar(64) primary key,application_version bigint not null,quote_snapshot clob not null,
                    verified smallint not null check(verified in (0,1)),
                    foreign key(document_id,application_version) references aftersale_application(document_id,application_version))
                """);
        Sql.update(c,"""
                create table aftersale_counter_quota(
                    document_id varchar(64) not null references aftersale_counter_claim,original_line_id varchar(64) not null references sale_line,
                    units int not null check(units>0),amount decimal(31,2) not null check(amount>=0),primary key(document_id,original_line_id))
                """);
        Sql.update(c,"create index counter_original on aftersale_counter_quota(original_line_id)");
        Sql.update(c,"""
                create table aftersale_counter_stock(
                    document_id varchar(64) not null references aftersale_counter_claim,barcode varchar(14) not null references product,
                    units int not null check(units>0),primary key(document_id,barcode))
                """);
        Sql.update(c,"create index counter_item on aftersale_counter_stock(barcode)");
        for(var row:Sql.rows(c,"select d.document_id,d.version,d.created_by,d.draft_input,x.submitted_by,x.input_snapshot,x.quote_snapshot, "
                +"x.decision,x.reviewed_by,x.reviewed_at,x.handoff_key,x.handoff_at from document d join aftersale_application x "
                +"on x.document_id=d.document_id and x.application_version=d.version where d.status='HANDOFF'")){
            String id=str(row,"DOCUMENT_ID");long v=version(row);
            var approved=AfterSaleReview.SNAPSHOT.readValue(str(row,"QUOTE_SNAPSHOT"),AfterSale.Quote.class);
            var captured=migratedHandoff(c,row,approved);
            reserve(c,id,v,captured==null?approved:captured,captured!=null);
        }
    }

    /** Follow the last completed claim, including any later operator-confirmed recovery that changed its payment key. */
    private static AfterSale.Quote migratedHandoff(Connection c,Map<String,Object> header,AfterSale.Quote approved) throws SQLException {
        String id=str(header,"DOCUMENT_ID"),actor=str(header,"CREATED_BY");long version=version(header);
        if(!"APPROVED".equals(header.get("DECISION")) || !actor.equals(header.get("SUBMITTED_BY"))
                || header.get("REVIEWED_BY")==null || header.get("REVIEWED_AT")==null || header.get("HANDOFF_AT")==null
                || !Objects.equals(header.get("DRAFT_INPUT"),header.get("INPUT_SNAPSHOT")))return null;
        var chain=Sql.rows(c,"select i.kind,i.actor_id,i.canonical_input,i.content_hash,r.document_id,r.receipt_snapshot "
                +"from op_intent i join op_result r on r.request_key=i.request_key where i.target_id=? and i.expected_version=? "
                +"and i.kind in ('AFTERSALE_HANDOFF','AFTERSALE_RECOVER') order by r.commit_ordinal desc",id,version);
        int claim=0;
        while(claim<chain.size() && !"AFTERSALE_HANDOFF".equals(chain.get(claim).get("KIND")))claim++;
        if(claim==chain.size())return null;
        String key=null;
        AfterSale.Quote captured=null;
        try {
            for(int i=claim;i>=0;i--){
                var op=chain.get(i);String raw=str(op,"CANONICAL_INPUT"),result=str(op,"RECEIPT_SNAPSHOT");
                if(!actor.equals(op.get("ACTOR_ID")) || !id.equals(op.get("DOCUMENT_ID")) || !Store.digest(raw).equals(op.get("CONTENT_HASH")))return null;
                var envelope=Store.JSON.readTree(raw);var input=envelope.required("input");var receipt=Store.JSON.readTree(result);
                if(!id.equals(envelope.required("target").asText()) || input.required("version").asLong(-1)!=version
                        || !id.equals(receipt.required("target").asText()) || receipt.required("version").asLong(-1)!=version)return null;
                if(input.has("handoffKey") && !Objects.equals(key,input.get("handoffKey").asText()))return null;
                key=UUID.fromString(input.required("paymentKey").asText()).toString();
                if(i!=claim)continue;
                if(!"HANDOFF".equals(receipt.required("status").asText()))return null;
                // Read the original decimal tokens directly. A generic JSON tree rounds away trailing cent precision.
                captured=AfterSaleReview.SNAPSHOT.readerFor(AfterSale.Quote.class).at("/quote").readValue(result);
                if(!AfterSaleReview.terms(captured).equals(AfterSaleReview.terms(approved))
                        || captured.net().compareTo(receipt.required("amount").decimalValue())!=0)return null;
            }
            if(!Objects.equals(key,header.get("HANDOFF_KEY")))return null;
            // The old receipt omitted translated item labels. Its lines have just been matched against the approved copy.
            var issues=new ArrayList<AfterSale.Issue>();
            for(int i=0;i<captured.issues().size();i++){
                var item=captured.issues().get(i);
                var text=approved.issues().get(i).text();
                issues.add(new AfterSale.Issue(item.line(),item.name(),item.price(),item.amount(),text));
            }
            var allocations=new ArrayList<AfterSale.Allocation>();
            for(int i=0;i<captured.allocations().size();i++){
                var a=captured.allocations().get(i);var old=a.original();
                var text=approved.allocations().get(i).original().text();
                var localized=new AfterSale.Original(old.saleId(),old.lineId(),old.barcode(),old.name(),old.soldAt(),old.quantity(),
                        old.unitPrice(),old.discount(),old.paid(),old.remaining(),old.remainingAmount(),old.promotion(),text);
                allocations.add(new AfterSale.Allocation(a.line(),localized,a.amount(),a.beforeQuantity(),a.beforeMoney(),a.remaining(),a.remainingAmount()));
            }
            return new AfterSale.Quote(List.copyOf(allocations),List.copyOf(issues),captured.credit(),captured.refunds(),captured.outgoing(),captured.net(),captured.basis());
        } catch (java.io.IOException | IllegalArgumentException | NullPointerException e) {
            // Unreadable or contradictory evidence retains the approved quantities as a protected, query-only handover.
            return null;
        }
    }
    static long availableShelf(Connection c,String barcode) throws SQLException {
        return Sql.balance(c,barcode,"S")-Sql.count(c,"select coalesce(sum(cast(units as bigint)),0) from aftersale_counter_stock where barcode=?",barcode);
    }
    static Allowance held(Connection c,String line) throws SQLException {
        var row=Sql.one(c,"select coalesce(sum(units),0) as units,coalesce(sum(amount),0.00) as amount from aftersale_counter_quota where original_line_id=?",line);
        return new Allowance(num(row,"UNITS"),money(row,"AMOUNT"));
    }
    static void reserve(Connection c,String id,long version,AfterSale.Quote q,boolean verified) throws Exception {
        Map<String,Sales.ProductText> names=new TreeMap<>();
        for(var issue:q.issues()){
            var text=issue.text()==null?new Sales.ProductText(issue.name(),issue.name(),"","",""):issue.text();
            names.put(issue.line().lineId(),text);
        }
        Sql.update(c,"insert into aftersale_counter_claim values(?,?,?,?)",id,version,AfterSaleReview.SNAPSHOT.writeValueAsString(new Captured(q,names)),verified?1:0);
        for(var row:stockFor(q).entrySet())Sql.update(c,"insert into aftersale_counter_stock values(?,?,?)",id,row.getKey(),row.getValue());
        for(var row:quotaFor(q).entrySet())Sql.update(c,"insert into aftersale_counter_quota values(?,?,?,?)",id,row.getKey(),row.getValue().units(),row.getValue().amount());
    }
    private static Map<String,Integer> stockFor(AfterSale.Quote q){
        var stock=new TreeMap<String,Integer>();
        for(var item:q.issues())stock.merge(item.line().barcode(),item.line().quantity(),Math::addExact);
        return stock;
    }
    private static Map<String,Allowance> quotaFor(AfterSale.Quote q){
        var quota=new TreeMap<String,Allowance>();
        for(var item:q.allocations())quota.merge(item.line().originalLineId(),new Allowance(item.line().quantity(),item.amount()),Allowance::plus);
        return quota;
    }
    static AfterSale.Quote verify(Connection c,String id,long version) throws Exception {
        var claim=Sql.one(c,"select quote_snapshot,verified from aftersale_counter_claim where document_id=? and application_version=?",id,version);
        require(Integer.valueOf(1).equals(claim.get("VERIFIED")) || Short.valueOf((short)1).equals(claim.get("VERIFIED")),
                "Check the original counter records / 原柜台记录尚待核对");
        var saved=AfterSaleReview.SNAPSHOT.readValue(str(claim,"QUOTE_SNAPSHOT"),Captured.class);
        var base=saved.quote();var issues=new ArrayList<AfterSale.Issue>();
        for(var issue:base.issues()){
            var text=saved.itemText().get(issue.line().lineId());
            require(text!=null,"Original replacement snapshot incomplete / 原换出行记录不完整");
            issues.add(new AfterSale.Issue(issue.line(),issue.name(),issue.price(),issue.amount(),text));
        }
        var q=new AfterSale.Quote(base.allocations(),List.copyOf(issues),base.credit(),base.refunds(),base.outgoing(),base.net(),base.basis());
        var shelf=new TreeMap<String,Integer>();var quota=new TreeMap<String,Allowance>();
        for(var row:Sql.rows(c,"select barcode,units from aftersale_counter_stock where document_id=?",id))shelf.put(str(row,"BARCODE"),num(row,"UNITS"));
        for(var row:Sql.rows(c,"select original_line_id,units,amount from aftersale_counter_quota where document_id=?",id))
            quota.put(str(row,"ORIGINAL_LINE_ID"),new Allowance(num(row,"UNITS"),money(row,"AMOUNT")));
        require(shelf.equals(stockFor(q)) && quota.equals(quotaFor(q)),"Counter quantities differ from the original handover / 接办原记录与占用不一致");
        return q;
    }
    /** Preserve the agreed allocation and price. Receipt closing balances reflect the actual posting order. */
    static AfterSale.Quote atSettlement(Connection c,String id,long version) throws Exception {
        var frozen=verify(c,id,version);
        for(var item:frozen.issues())require(availableShelf(c,item.line().barcode())>=0,
                "Shelf balance cannot cover outstanding handovers / 在架余额与已接办数量不一致");
        var allocations=new ArrayList<AfterSale.Allocation>();
        var remainder=new HashMap<String,Allowance>();
        for(var a:frozen.allocations()){
            var original=original(c,a.line().originalLineId());var held=held(c,original.lineId());
            require(original.remaining()>=held.units() && original.remainingAmount().compareTo(held.amount())>=0,
                    "Original entitlement cannot cover outstanding handovers / 原行额度与已接办数量不一致");
            var before=remainder.getOrDefault(original.lineId(),new Allowance(original.remaining(),original.remainingAmount()));
            var after=new Allowance(before.units()-a.line().quantity(),before.amount().subtract(a.amount()));
            allocations.add(new AfterSale.Allocation(a.line(),original,a.amount(),before.units(),before.amount(),after.units(),after.amount()));
            remainder.put(original.lineId(),after);
        }
        return new AfterSale.Quote(List.copyOf(allocations),frozen.issues(),frozen.credit(),frozen.refunds(),frozen.outgoing(),frozen.net(),frozen.basis());
    }
    static void release(Connection c,String id)throws SQLException{
        Sql.update(c,"delete from aftersale_counter_stock where document_id=?",id);
        Sql.update(c,"delete from aftersale_counter_quota where document_id=?",id);
        Sql.update(c,"delete from aftersale_counter_claim where document_id=?",id);
    }
}
