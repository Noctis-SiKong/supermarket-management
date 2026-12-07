package nz.ac.aut.pdc.p2;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.math.BigDecimal;
import java.sql.Connection;
import java.time.*;
import java.util.*;
import nz.ac.aut.pdc.shared.JsonCodec;
import nz.ac.aut.pdc.supermarket.aftersale.QuotaCalculator;
import nz.ac.aut.pdc.supermarket.aftersale.QuotaView;
import nz.ac.aut.pdc.supermarket.aftersale.SettlementContext;
import static nz.ac.aut.pdc.p2.SalesDao.*;

/** Applies exact-voucher admission, entitlement and settlement in separate authorized transactions. */
public final class AfterSale extends AfterSaleReview {
    public record Surrender(String lineId,String originalLineId,String kind,int quantity,boolean opened,boolean quality,
                            String reason,String disposition) {}
    public record Outgoing(String lineId,String barcode,int quantity,String qualityLineId) {}
    public record Input(List<Surrender> surrenders,List<Outgoing> outgoing) {
        public Input { surrenders=List.copyOf(surrenders);outgoing=List.copyOf(outgoing); }
        public static Input empty() { return new Input(List.of(),List.of()); }
    }
    public record Draft(String id,long version,Input input,List<ReceiptImage> images) {}
    public record Original(String saleId,String lineId,String barcode,String name,String soldAt,int quantity,BigDecimal unitPrice,
                           BigDecimal discount,BigDecimal paid,int remaining,BigDecimal remainingAmount,String promotion,
                           @JsonIgnore Sales.ProductText text) {
        public String displayName(boolean chinese){return text==null?name:text.name(chinese,barcode,name);}
        public String displayUnit(boolean chinese){return text==null?"":text.unit(chinese);}
    }
    public record Allocation(Surrender line,Original original,BigDecimal amount,int beforeQuantity,BigDecimal beforeMoney,
                             int remaining,BigDecimal remainingAmount) {}
    public record Issue(Outgoing line,String name,BigDecimal price,BigDecimal amount,@JsonIgnore Sales.ProductText text) {
        public String displayName(boolean chinese){return text==null?name:text.name(chinese,line.barcode(),name);}
        public String displayUnit(boolean chinese){return text==null?"":text.unit(chinese);}
    }
    public record Quote(List<Allocation> allocations,List<Issue> issues,BigDecimal credit,BigDecimal refunds,BigDecimal outgoing,
                        BigDecimal net,String basis) {}
    public record ConfirmInput(String target,long version,Input input,String basis,boolean cashConfirmed) {}
    public AfterSale(Store store) { super(store); }

    private void create(Store.Tx tx,Input input) throws Exception {
        document(tx,"AFTERSALE","DRAFT",false,detail(input));
        Sql.update(tx.c(),"insert into aftersale values(?)",tx.target());
    }
    public String saveDraft(Store.Session s,String id,long expected,Input input,String key) {
        return saveDraft(s,id,expected,input,null,key);
    }
    public String saveDraft(Store.Session s,String id,long expected,Input input,List<ReceiptImage> selected,String key) {
        id(id);
        var images=selected==null?null:List.copyOf(selected);
        // The old service method edits details only and retains the original request envelope on replay.
        var request=images==null?Map.of("version",expected,"input",input)
                :Map.of("version",expected,"input",input,"images",manifest(images));
        return store.write(s,key,"AFTERSALE_SAVE",id,request,tx->{
            role(tx.actor(),"CLERK");
            if(expected==0) create(tx,input);
            else {
                var row=SalesDao.draft(tx.c(),tx.actor(),id); match(version(row),expected);
                Sql.update(tx.c(),"update document set version=version+1,draft_input=? where document_id=? and version=?",
                        detail(input),id,expected);
            }
            if(images!=null)AfterSaleDraftImages.replace(tx,images,store);
            event(tx,"DRAFT_SAVE",input);
            return detail(Map.of("target",id,"version",expected+1));
        });
    }
    record DraftSaveReceipt(long savedVersion,long currentVersion,String currentStatus,Draft currentDraft) {}

    Optional<DraftSaveReceipt> draftSaveReceipt(Store.Session session,String id,String key) {
        var guard=store.reserve(id);
        try {
            if(!store.exclusive(guard) || !guard.lock.tryLock())
                throw new IllegalStateException("Draft save in progress / 正在办理草稿保存");
            try {
                return store.read(session,(c,actor)->{
                    role(actor,"CLERK");store.hit("AFTERSALE_DRAFT_SAVE_LOOKUP");
                    var request=Sql.one(c,"select i.target_id,i.actor_id,i.kind,r.document_id,r.receipt_snapshot "
                            +"from op_intent i left join op_result r on r.request_key=i.request_key where i.request_key=?",key);
                    if(request.isEmpty())return Optional.empty();
                    require(id.equals(request.get("TARGET_ID")) && actor.id().equals(request.get("ACTOR_ID"))
                            && "AFTERSALE_SAVE".equals(request.get("KIND")),"Draft save unavailable / 无权核对本次保存");
                    if(request.get("RECEIPT_SNAPSHOT")==null)return Optional.empty();
                    var receipt=JsonCodec.tree(str(request,"RECEIPT_SNAPSHOT"));
                    var edition=receipt.required("version");
                    require(id.equals(receipt.required("target").textValue()) && edition.isIntegralNumber() &&
                            edition.canConvertToLong() && edition.longValue()>0,"Invalid draft save receipt / 草稿保存回执有误");
                    long saved=edition.longValue();
                    // Cancelling a draft without any voucher reads removes its header and clears receipt pointers.
                    if(request.get("DOCUMENT_ID")==null)
                        return Optional.of(new DraftSaveReceipt(saved,0,"DELETED",null));
                    require(id.equals(request.get("DOCUMENT_ID")),"Draft save receipt mismatch / 草稿保存回执与原单不符");
                    var header=documentFor(c,actor,id,false);
                    var status=str(header,"STATUS");
                    long current=version(header);
                    require(current>=saved,"Draft version precedes the save receipt / 当前版本早于保存回执");
                    Draft draft="DRAFT".equals(status)?savedDraft(c,id,header):null;
                    return Optional.of(new DraftSaveReceipt(saved,current,status,draft));
                });
            } finally { guard.lock.unlock(); }
        } finally {store.release(id,guard);}
    }
    List<DocumentChoice> drafts(Store.Session session) {
        return store.read(session,(c,a)->{
            var choices=new ArrayList<DocumentChoice>();
            for(var row:Sql.rows(c,"SELECT d.document_id,d.created_at,d.draft_input, "
                    +"(SELECT COUNT(*) FROM read_trace t WHERE t.draft_id=d.document_id AND t.reader_id=d.created_by) AS reads "
                    +"FROM document d JOIN aftersale s "
                    +"ON s.document_id=d.document_id WHERE d.kind='AFTERSALE' AND d.status='DRAFT' AND d.created_by=? "
                    +"ORDER BY d.created_at DESC,d.document_id",a.id())){
                var input=JsonCodec.read(str(row,"DRAFT_INPUT"),Input.class);
                String en,zh;
                if(!input.surrenders().isEmpty()){
                    var first=input.surrenders().get(0);
                    en=("EXCHANGE".equals(first.kind())?"Exchange":"Refund")+" × "+first.quantity()+" · "+first.reason();
                    zh=("EXCHANGE".equals(first.kind())?"换货":"退货")+" × "+first.quantity()+" · "+first.reason();
                }else if(!input.outgoing().isEmpty()){
                    var first=input.outgoing().get(0);
                    en="Replacement "+first.barcode()+" × "+first.quantity();
                    zh="替代商品 "+first.barcode()+" × "+first.quantity();
                }else{
                    boolean traced=((Number)row.get("READS")).intValue()>0;
                    en=traced?"Voucher read · no saved lines":"No saved lines";
                    zh=traced?"已核对凭证 · 尚无保存的明细":"尚无保存的明细";
                }
                // Only the owner's saved input contributes to this summary. Cross-clerk sale
                // facts still require the separately authorized and traced original-sale read.
                choices.add(new DocumentChoice(str(row,"DOCUMENT_ID"),DocumentKind.AFTERSALE,
                        DocumentChoice.businessDate(row.get("CREATED_AT")),"DRAFT",en,zh));
            }
            return List.copyOf(choices);
        });
    }
    void checkDraftAccess(Store.Session session,String target,long expected){
        store.read(session,(c,a)->{
            role(a,"CLERK");
            if(expected!=0)match(version(SalesDao.draft(c,a,target)),expected);
            return null;
        });
    }
    public Draft draft(Store.Session s,String id) {
        return store.read(s,(c,a)->savedDraft(c,id,SalesDao.draft(c,a,id)));
    }
    private static Draft savedDraft(Connection c,String id,Map<String,Object> header) throws Exception {
        return new Draft(id,version(header),JsonCodec.read(str(header,"DRAFT_INPUT"),Input.class),AfterSaleDraftImages.read(c,id));
    }
    public String cancelDraft(Store.Session s,String id,long expected,String key) {
        return store.write(s,key,"AFTERSALE_CANCEL",id,Map.of("version",expected),tx->{
            var c=tx.c(); var row=SalesDao.draft(c,tx.actor(),id); match(version(row),expected);
            store.hit("RECONCILE_READ");
            var payment=Finance.inspect(c,tx.actor(),"AFTERSALE_CONFIRM",id,null);
            require(List.of("NO_INTENT","UNPOSTED").contains(payment.state()),
                    "Check the original payment before cancelling / 请先核实原收退款结果再取消");
            boolean traced=!Sql.one(c,"select event_id from read_trace where draft_id=? fetch first row only",id).isEmpty();
            if(traced) {
                Sql.update(c,"update document set status='CANCELLED',version=version+1 where document_id=? and version=?",id,expected);
                event(tx,"CANCELLED",Map.of("previous","DRAFT"));
            } else {
                require(Sql.one(c,"select line_id from doc_line where document_id=? fetch first row only",id).isEmpty(),
                        "Draft has posted details / 草稿已有业务效果");
                Sql.update(c,"update op_intent set draft_id=null where draft_id=?",id);
                Sql.update(c,"update op_result set document_id=null where document_id=?",id);
                Sql.update(c,"delete from doc_event where document_id=?",id);
                Sql.update(c,"delete from aftersale where document_id=?",id);
                Sql.update(c,"delete from document where document_id=?",id);
            }
            var result=new LinkedHashMap<String,Object>();
            result.put("target",id);result.put("status",traced?"CANCELLED":"DELETED");
            if(payment.key()!=null)result.put("financialRequest",payment.key());
            return detail(result);
        });
    }
    private List<String> scope(Connection c,String voucher,List<String> selected) throws Exception {
        var sale=Sql.one(c,"select document_id from sale where document_id=?",voucher);
        Set<String> exact=new TreeSet<>(selected);
        if(sale.isEmpty()) {
            var original=original(c,voucher);
            require(exact.isEmpty() || exact.equals(Set.of(original.lineId())),"Line voucher scope is restricted / 行凭证只允许读取该行");
            return List.of(original.lineId());
        }
        var allowed=new TreeSet<String>();
        for(var row:Sql.rows(c,"select l.line_id from doc_line l join sale_line s on s.line_id=l.line_id where l.document_id=?",voucher))
            allowed.add(str(row,"LINE_ID"));
        require(!allowed.isEmpty() && allowed.containsAll(exact),"Invalid voucher selection / 凭证行不匹配");
        return List.copyOf(exact.isEmpty()?allowed:exact);
    }

    public List<Original> readOriginal(Store.Session s,String id,String voucher,List<String> selected,String key) {
        id(id);id(voucher);
        var chosen=List.copyOf(new TreeSet<>(selected));
        store.write(s,key,"VOUCHER_READ",id,Map.of("voucher",voucher,"selected",chosen),tx->{
            role(tx.actor(),"CLERK");
            var c=tx.c();
            if(Sql.one(c,"select document_id from document where document_id=?",id).isEmpty()) create(tx,Input.empty());
            else SalesDao.draft(c,tx.actor(),id);
            List<String> scope=scope(c,voucher,chosen);
            var sale=original(c,scope.get(0)).saleId();
            for(String line:scope) require(original(c,line).saleId().equals(sale),"Voucher mismatch / 凭证不匹配");
            String event=event(tx,"READ_FOR_AFTERSALE",Map.of("returned_sale_line_ids",scope,"sale",sale,"key",key));
            Sql.update(c,"insert into read_trace(event_id,draft_id,reader_id,sale_id,request_key) values(?,?,?,?,?)",
                    event,id,tx.actor().id(),sale,key);
            store.hit("TRACE");
            return detail(Map.of("target",id,"status","RECORDED"));
        });
        return disclose(s,id,key);
    }
    public List<String> readKeys(Store.Session s,String draftId) {
        return store.read(s,(c,a)->{
            SalesDao.draft(c,a,draftId);
            return traces(c,draftId,a.id()).stream().map(r->str(r,"REQUEST_KEY")).toList();
        });
    }
    public List<Original> disclose(Store.Session s,String id,String key) {
        return store.read(s,(c,a)->{
            SalesDao.draft(c,a,id);
            store.hit("DISCLOSURE_READ");
            var trace=Sql.one(c,"""
                    select t.sale_id,e.detail_snapshot from read_trace t join doc_event e on e.event_id=t.event_id
                    where t.request_key=? and t.draft_id=? and t.reader_id=? and e.actor_id=t.reader_id
                    and e.document_id=t.draft_id and e.action='READ_FOR_AFTERSALE'
                    """,key,id,a.id());
            require(!trace.isEmpty(),"Read incomplete / 读取未完成");
            List<Original> result=new ArrayList<>();
            for(String line:traceSet(trace)) {
                var o=original(c,line);
                require(o.saleId().equals(str(trace,"SALE_ID")),"Read incomplete / 读取未完成");
                result.add(o);
            }
            require(!result.isEmpty(),"Read incomplete / 读取未完成");
            return List.copyOf(result);
        });
    }

    public Quote preview(Store.Session s,String id,long expected,Input input) {
        return store.read(s,(c,a)->{
            SalesDao.draft(c,a,id);
            return calculate(c,a,id,expected,input,store.now());
        });
    }
    /** Return draft line identifiers only. Existing voucher reads establish the eligible original barcodes. */
    List<String> matchingQualityLines(Store.Session session,String id,long expected,Input input,String barcode,int quantity) {
        return store.read(session,(c,actor)->{
            role(actor,"CLERK");
            match(version(SalesDao.draft(c,actor,id)),expected);
            var authorized=new HashSet<String>();
            for(var trace:traces(c,id,actor.id()))authorized.addAll(traceSet(trace));
            var paired=new HashSet<String>();
            for(var issue:input.outgoing())if(issue.qualityLineId()!=null)paired.add(issue.qualityLineId());
            var matches=new ArrayList<String>();
            for(var line:input.surrenders()){
                if(line.quality() && line.kind().equals("EXCHANGE") && line.quantity()==quantity
                        && !paired.contains(line.lineId()) && authorized.contains(line.originalLineId())
                        && original(c,line.originalLineId()).barcode().equals(barcode))matches.add(line.lineId());
            }
            return List.copyOf(matches);
        });
    }
    @Override Quote calculate(Connection c,Store.Actor actor,String id,long expected,Input input,Instant now) throws Exception {
        role(actor,"CLERK");
        match(version(documentFor(c,actor,id,false)),expected);
        require(!input.surrenders().isEmpty(),"Add a surrendered item / 请添加交回商品");
        var permitted=new HashMap<String,String>();
        for(var t:traces(c,id,actor.id())) for(var line:traceSet(t)) permitted.put(line,str(t,"SALE_ID"));
        var ids=new HashSet<String>();
        var allocations=new ArrayList<Allocation>();
        var remaining=new HashMap<String,Allocation>();
        var originals=new HashMap<String,Original>();
        var exchanges=new HashMap<String,Allocation>();
        BigDecimal credit=ZERO,refund=ZERO;
        var surrenderLines=new ArrayList<>(input.surrenders());
        surrenderLines.sort(Comparator.comparing(Surrender::kind).thenComparing(Surrender::lineId));
        LocalDate today=now.atZone(ZoneId.of("Asia/Shanghai")).toLocalDate();
        for(var l:surrenderLines) {
            id(l.lineId());quantity(l.quantity());
            require(ids.add(l.lineId()),"Repeated line / 行号重复");
            require(permitted.containsKey(l.originalLineId()),"Read this original line with a voucher first / 请先凭证读取本行");
            require(Set.of("EXCHANGE","REFUND").contains(l.kind()),"Choose refund or exchange / 请选择退换方式");
            require(l.quality() || !l.opened(),"Opened goods require a quality issue / 已开封商品仅受理质量问题");
            require(l.quality() || l.reason()!=null && !l.reason().isBlank(),"Enter reason / 请输入具体原因");
            require(l.disposition()!=null && !l.disposition().isBlank(),"Enter actual disposition / 请输入交回品实际去向");
            var o=originals.get(l.originalLineId());
            if(o==null) { o=original(c,l.originalLineId()); originals.put(o.lineId(),o); }
            require(o.saleId().equals(permitted.get(o.lineId())),"Read incomplete / 读取未完成");
            var date=Instant.parse(o.soldAt()).atZone(ZoneId.of("Asia/Shanghai")).toLocalDate();
            require(!date.isAfter(today) && !today.isAfter(date.plusDays(30)),"Outside 30-day window / 超出售后时限");
            var prev=remaining.get(o.lineId());
            int before=prev==null?o.remaining():prev.remaining();
            var beforeAmount=prev==null?o.remainingAmount():prev.remainingAmount();
            var held=CounterProtection.held(c,o.lineId());
            int free=before-held.units();
            BigDecimal freeAmount=beforeAmount.subtract(held.amount());
            if(held.units()>0)require(l.quantity()<=free && freeAmount.signum()>=0,
                    "Another counter is handling "+held.units()+" units of this receipt line. Available: "+free+" / 原行有 "+
                            held.units()+" 件已由其他柜台接办，可办理 "+free+" 件／¥"+freeAmount+"。请勿交接钱货");
            require(l.quantity()<=before,"Insufficient original entitlement: "+l.quantity()+" requested, "+before+
                    " available (¥"+beforeAmount+") / 原行剩余额度不足，申请 "+l.quantity()+" 件，剩余 "+before+" 件／¥"+beforeAmount);
            var view=new QuotaView(o.lineId(),o.quantity(),o.paid(),0,ZERO,0,ZERO,free,freeAmount);
            var amount=new QuotaCalculator().allocate(l.quantity(),view,new SettlementContext(l.quantity()==free));
            var allocation=new Allocation(l,o,amount,before,beforeAmount,before-l.quantity(),beforeAmount.subtract(amount));
            allocations.add(allocation);remaining.put(o.lineId(),allocation);
            if(l.kind().equals("EXCHANGE")) {credit=credit.add(amount);exchanges.put(l.lineId(),allocation);}
            else refund=refund.add(amount);
        }
        var issues=new ArrayList<Issue>();
        var paired=new HashSet<String>();
        var aggregate=new TreeMap<String,Integer>();
        BigDecimal outgoing=ZERO,neutralized=ZERO;
        int ordinaryIssues=0;
        for(var l:input.outgoing()) {
            id(l.lineId());quantity(l.quantity()); require(ids.add(l.lineId()),"Repeated line / 行号重复");
            var product=Inventory.product(c,l.barcode());var price=product.price();
            var amount=price.multiply(BigDecimal.valueOf(l.quantity()));
            issues.add(new Issue(l,product.name(),price,amount,Sales.ProductText.from(product)));
            aggregate.merge(l.barcode(),l.quantity(),Math::addExact);
            outgoing=outgoing.add(amount);
            if(l.qualityLineId()==null) ordinaryIssues++;
            else {
                var exchange=exchanges.get(l.qualityLineId());
                require(exchange!=null && exchange.line().quality() && paired.add(l.qualityLineId())
                        && exchange.original().barcode().equals(l.barcode()) && exchange.line().quantity()==l.quantity(),
                        "Quality exchange must pair the same product and quantity once / 质量平换须唯一对应同款同量");
                neutralized=neutralized.add(amount.subtract(exchange.amount()));
            }
        }
        for(var issue:issues)if(issue.line().qualityLineId()==null){
            boolean missingPair=exchanges.values().stream().anyMatch(exchange->
                    !paired.contains(exchange.line().lineId()) && exchange.line().quality()
                    && exchange.original().barcode().equals(issue.line().barcode())
                    && exchange.line().quantity()==issue.line().quantity());
            require(!missingPair,"Remove this replacement and add it to the matching quality return / 请移除此换出行，再为对应的质量换货明细追加替代品");
        }
        require((ordinaryIssues>0)==(exchanges.size()>paired.size()),"Ordinary exchanges need surrendered and outgoing goods / 普通换货须有交回及换出商品");
        for(var item:aggregate.entrySet()) shelf(c,item.getKey(),item.getValue());
        BigDecimal net=outgoing.subtract(credit).subtract(refund).subtract(neutralized);
        String basis=digest(List.of(allocations,issues,net));
        return new Quote(List.copyOf(allocations),List.copyOf(issues),credit,refund,outgoing,net,basis);
    }
    public String confirm(Store.Session s,String id,long version,Input input,Quote reviewed,boolean cashConfirmed,String key) {
        return confirm(s,id,version,input,reviewed,cashConfirmed,key,null);
    }
    public String confirm(Store.Session s,String id,long version,Input input,Quote reviewed,boolean cashConfirmed,String key,String replaces) {
        checkCounterHolder(s,id,key);
        try {
            return post(s,new ConfirmInput(id,version,input,reviewed.basis(),cashConfirmed),key,replaces);
        } finally {
            if(cashConfirmed)leaveCounter(s,id,key);
        }
    }
    public String retry(Store.Session s,String canonical,String key) {
        var request=JsonCodec.tree(canonical);
        if(request.has("input") && request.has("version") && request.get("version").asInt()==1 && !request.has("basis")) request=request.required("input");
        var input=JsonCodec.read(request.toString(),ConfirmInput.class);
        checkCounterHolder(s,input.target(),key);
        return post(s,input,key,null);
    }
    private String post(Store.Session s,ConfirmInput input,String key,String replaces) {
        require(input.cashConfirmed(),"Verify settlement first / 请核对实际收退或零差结算");
        return store.write(s,key,"AFTERSALE_CONFIRM",input.target(),input,replaces,tx->{
            var c=tx.c();
            var header=documentFor(c,tx.actor(),tx.target(),false);
            Quote q;
            if("HANDOFF".equals(header.get("STATUS"))){
                var claim=Sql.one(c,"select handoff_key from aftersale_application where document_id=? and application_version=?",tx.target(),input.version());
                require(key.equals(claim.get("HANDOFF_KEY")),"Check the original handover / 请核对原柜台交接");
                q=approvedQuote(c,tx.actor(),tx.target(),input.version(),input.input(),tx.time().toInstant());
            } else {
                // New financial requests cannot be prepared for DRAFT. Only an exact outstanding
                // pre-migration request can reach the old settlement rule with that status.
                require("DRAFT".equals(header.get("STATUS")),"An approved counter handover is required / 需先审核并接办");
                q=calculate(c,tx.actor(),tx.target(),input.version(),input.input(),tx.time().toInstant());
            }
            require(q.basis().equals(input.basis()),"Settlement changed. Preview again / 结算已变，请重新预览");
            var dispositions=new ArrayList<Map<String,Object>>();
            for(var a:q.allocations()) {
                var l=a.line();
                line(tx,l.lineId(),"SURRENDER",a.original().barcode(),l.quantity(),l.disposition());
                Sql.update(c,"insert into redemption(redemption_id,source_line_id,aftersale_id,original_sale_line_id,kind,effect,amount,opened,quality_problem,reason_text,request_key) values(?,?,?,?,?,'CONSUME',?,?,?,?,?)",
                        l.lineId(),l.lineId(),tx.target(),l.originalLineId(),l.kind(),a.amount(),l.opened()?1:0,l.quality()?1:0,l.reason(),tx.key());
                String loss=Store.id("LOSS");
                Sql.update(c,"insert into loss_record(loss_id,source_line_id,origin,source_position,disposition,disposition_state) values(?,?,'CUSTOMER',null,?,'PENDING')",
                        loss,l.lineId(),l.disposition());
                dispositions.add(Map.of("line",l.lineId(),"original",l.originalLineId(),"loss",loss,"disposition",l.disposition(),
                        "quantity",l.quantity(),"amount",a.amount(),"remaining",a.remaining(),"remainingAmount",a.remainingAmount()));
                store.hit("PARTIAL");
            }
            var shelfBalances=new TreeMap<String,Long>();
            for(var i:q.issues()) {
                var l=i.line();line(tx,l.lineId(),"REPLACEMENT",l.barcode(),l.quantity(),null);
                Sql.update(c,"""
                        insert into replacement(line_id,aftersale_id,product_name_snapshot,unit_price_snapshot,replacement_amount,
                        exchange_kind,quality_redemption_id,product_name_en_snapshot,product_name_zh_snapshot,unit_en_snapshot,unit_zh_snapshot)
                        values(?,?,?,?,?,?,?,?,?,?,?)
                        """,l.lineId(),tx.target(),i.name(),i.price(),i.amount(),l.qualityLineId()==null?"ORDINARY":"QUALITY",
                        l.qualityLineId(),i.text().nameEn(),i.text().nameZh(),i.text().unitEn(),i.text().unitZh());
                issueStock(tx,l.lineId(),l.quantity());
                shelfBalances.put(l.barcode(),Sql.balance(c,l.barcode(),"S"));
            }
            money(tx,q.net());
            if("HANDOFF".equals(header.get("STATUS")))CounterProtection.release(c,tx.target());
            require(Sql.update(c,"update document set confirmed_by=?,confirmed_at=?,status='CONFIRMED',version=version+1,draft_input=? where document_id=? and version=?",
                    tx.actor().id(),tx.time(),detail(input.input()),tx.target(),input.version())==1,"Draft changed / 草稿已更新");
            event(tx,"AFTERSALE_CONFIRM",Map.of("key",key,"net",q.net(),"dispositions",dispositions));
            return detail(Map.of("target",tx.target(),"actor",tx.actor().id(),"amount",q.net(),"dispositions",dispositions,
                    "issues",q.issues(),"shelf",shelfBalances,"ordinal",tx.ordinal()));
        });
    }
}
