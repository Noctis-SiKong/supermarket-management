package nz.ac.aut.pdc.p2;

import java.nio.file.Path;
import java.sql.Connection;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import nz.ac.aut.pdc.shared.JsonCodec;
import static nz.ac.aut.pdc.p2.SalesDao.*;

/** Versioned application, manager decision and exclusive physical handover. */
abstract class AfterSaleReview {
    // The original financial basis intentionally excludes display translations. The submitted
    // document additionally freezes the names and units a reviewer can read in either language.
    private abstract static class Localized {
        // Jackson inspects the record field when binding the constructor and its accessor when writing.
        @com.fasterxml.jackson.annotation.JsonIgnore(false)
        @com.fasterxml.jackson.annotation.JsonProperty("text") private Sales.ProductText text;
        @com.fasterxml.jackson.annotation.JsonIgnore(false)
        @com.fasterxml.jackson.annotation.JsonProperty("text") abstract Sales.ProductText text();
    }
    static final com.fasterxml.jackson.databind.ObjectMapper SNAPSHOT=Store.JSON.copy()
            .addMixIn(AfterSale.Original.class,Localized.class).addMixIn(AfterSale.Issue.class,Localized.class);
    final Store store;
    AfterSaleReview(Store store) { this.store=store; }
    abstract AfterSale.Quote calculate(Connection c,Store.Actor a,String id,long version,AfterSale.Input input,Instant asOf) throws Exception;
    abstract String confirm(Store.Session s,String id,long version,AfterSale.Input input,AfterSale.Quote quote,boolean exchanged,String key);

    record Application(String id,long version,String state,String submittedBy,String submittedAt,
                       String reviewedBy,String reviewedAt,String reason,String deliveredBy,String deliveredAt,
                       AfterSale.Input input,AfterSale.Quote quote,List<String> images,
                       java.math.BigDecimal postedAmount,Long receiptOrdinal,List<AfterSale.Original> currentOriginals) {}
    record Attachment(int slot,String name,String digest,int length) {}
    private record Counter(Path store,String document) {}
    private record Holder(Store store,Store.Session login,String key) {}
    private static final Map<Counter,Holder> counters=new ConcurrentHashMap<>();

    private <T> T withCounter(String id,Supplier<T> operation) {
        var guard=store.reserve(id);
        guard.lock.lock();
        try { return operation.get(); }
        finally { guard.lock.unlock(); store.release(id,guard); }
    }
    private Counter counter(String id) {return new Counter(store.path,id);}
    private boolean held(String id) {
        var desk=counter(id);
        var holder=counters.get(desk);
        if(holder==null)return false;
        if(holder.store().activeSession(holder.login()))return true;
        counters.remove(desk,holder);return false;
    }
    void leaveCounter(Store.Session session,String id,String financialKey) {
        if(id!=null && financialKey!=null)
            counters.remove(counter(id),new Holder(store,session,financialKey));
    }
    void checkCounterHolder(Store.Session session,String id,String key) {
        if(held(id))require(new Holder(store,session,key).equals(counters.get(counter(id))),
                "Return to the counter handling this application / 请返回正在办理本单的原柜台");
    }
    static boolean ownsCounter(Store store,Store.Session session,String id,String key) {
        return new Holder(store,session,key).equals(counters.get(new Counter(store.path,id)));
    }
    static void endSession(Store store,Store.Session session) {
        counters.entrySet().removeIf(entry->entry.getValue().store()==store &&
                (session==null || session.equals(entry.getValue().login())));
    }
    static Map<String,Object> documentFor(Connection c,Store.Actor a,String id,boolean managerAllowed) throws Exception {
        var row=Sql.one(c,"select d.* from document d join aftersale s on s.document_id=d.document_id where d.document_id=?",id);
        require(!row.isEmpty() && (a.role().equals("CLERK") && a.id().equals(row.get("CREATED_BY"))
                || managerAllowed && a.role().equals("MANAGER")),"After-sales unavailable / 无法打开该售后单");
        return row;
    }

    static List<Attachment> manifest(List<ReceiptImage> originals) {
        List<Attachment> manifest=new ArrayList<>();
        for(int slot=0;slot<originals.size();slot++){
            var image=originals.get(slot);
            require(image.name().length()<=256,"Image name is too long / 图片名称过长");
            manifest.add(new Attachment(slot+1,image.name(),image.digest(),image.length()));
        }
        return List.copyOf(manifest);
    }

    public String submit(Store.Session s,String id,long expected,AfterSale.Input input,AfterSale.Quote quote,
                         List<ReceiptImage> images,String key) {
        return submit(s,id,expected,input,quote,images,key,null);
    }
    public String submit(Store.Session s,String id,long expected,AfterSale.Input input,AfterSale.Quote quote,
                         List<ReceiptImage> images,String key,String oldFinancialKey) {
        var originals=List.copyOf(images);
        var manifest=manifest(originals);
        return store.write(s,key,"AFTERSALE_SUBMIT",id,
                Map.of("version",expected,"input",input,"basis",quote.basis(),"images",manifest,
                        "retireFinancialRequest",Objects.requireNonNullElse(oldFinancialKey,"")),tx->{
            role(tx.actor(),"CLERK");
            var h=SalesDao.draft(tx.c(),tx.actor(),id);match(version(h),expected);
            if(oldFinancialKey!=null){
                store.hit("RECONCILE_READ");
                require("UNPOSTED".equals(Finance.inspect(tx.c(),tx.actor(),"AFTERSALE_CONFIRM",id,oldFinancialKey).state()),
                        "Only a verified, unposted original request can be revised / 仅可修订已可靠核清尚未入账的原请求");
            }else require(Sql.count(tx.c(),"select count(*) from op_intent i where kind='AFTERSALE_CONFIRM' and target_id=? and superseded_by is null "
                            +"and not exists (select 1 from aftersale_retired_request x where x.request_key=i.request_key)",id)==0,
                            "Check the original financial request before applying / 请先核对原收退款请求");
            var frozen=calculate(tx.c(),tx.actor(),id,expected,input,tx.time().toInstant());
            require(frozen.basis().equals(quote.basis()),"Estimate changed. Preview again / 预计金额已更新，请重新预览");
            long submitted=expected+1;
            Sql.update(tx.c(),"insert into aftersale_application(document_id,application_version,submitted_by,submitted_at,"
                    +"input_snapshot,quote_snapshot,decision) values(?,?,?,?,?,?,'PENDING')",
                    id,submitted,tx.actor().id(),tx.time(),detail(input),SNAPSHOT.writeValueAsString(frozen));
            if(oldFinancialKey!=null)Sql.update(tx.c(),"insert into aftersale_retired_request values(?,?,?)",oldFinancialKey,id,submitted);
            for(var file:manifest){
                Sql.update(tx.c(),"insert into aftersale_application_image values(?,?,?,?,?,?)",
                        id,submitted,file.slot(),file.name(),file.digest(),originals.get(file.slot()-1).bytes());
            }
            Sql.update(tx.c(),"update document set version=?,status='IN_REVIEW',draft_input=? where document_id=?",
                    submitted,detail(input),id);
            event(tx,"APPLICATION_SUBMIT",Map.of("version",submitted,"images",manifest,"net",frozen.net()));
            return detail(Map.of("target",id,"version",submitted,"status","IN_REVIEW"));
        });
    }

    public String review(Store.Session s,String id,long submitted,boolean approve,String reason,String key) {
        String note=Objects.requireNonNullElse(reason,"").strip();
        require(note.length()<=1024 && (approve || !note.isEmpty()),"Enter a review reason (up to 1024 characters) / 请填写审核理由（最多 1024 字）");
        return store.write(s,key,"AFTERSALE_REVIEW",id,Map.of("version",submitted,"approve",approve,"reason",note),tx->{
            role(tx.actor(),"MANAGER");
            var h=documentFor(tx.c(),tx.actor(),id,true);match(version(h),submitted);
            require("IN_REVIEW".equals(h.get("STATUS")),"This version has already left review / 该版本已不在待审列表");
            String decision=approve?"APPROVED":"DECLINED";
            require(Sql.update(tx.c(),"update aftersale_application set decision=?,reviewed_by=?,reviewed_at=?,review_reason=? "
                            +"where document_id=? and application_version=? and decision='PENDING'",
                    decision,tx.actor().id(),tx.time(),note,id,submitted)==1,"Application changed / 申请已更新");
            Sql.update(tx.c(),"update document set status=? where document_id=?",decision,id);
            event(tx,"APPLICATION_REVIEW",Map.of("version",submitted,"decision",decision,"reason",note));
            return detail(Map.of("target",id,"version",submitted,"status",decision));
        });
    }

    public String reviseApplication(Store.Session s,String id,long expected,String key) {
        return store.write(s,key,"AFTERSALE_REVISE",id,Map.of("version",expected),tx->{
            var h=documentFor(tx.c(),tx.actor(),id,false);match(version(h),expected);
            require(Set.of("IN_REVIEW","APPROVED","DECLINED").contains(h.get("STATUS")),
                    "A new application version cannot be started here / 当前状态不能修订申请");
            AfterSaleDraftImages.fromSubmission(tx.c(),id,expected);
            // The original review decision stays on its submitted version.
            Sql.update(tx.c(),"update aftersale_application set decision='WITHDRAWN' where document_id=? and application_version=? and decision='PENDING'",id,expected);
            Sql.update(tx.c(),"update document set status='DRAFT',version=version+1 where document_id=?",id);
            event(tx,"APPLICATION_REVISE",Map.of("previousVersion",expected));
            return detail(Map.of("target",id,"version",expected+1,"status","DRAFT"));
        });
    }

    Application application(Store.Session s,String id) {
        return store.read(s,(c,a)->{
            var h=documentFor(c,a,id,true);
            require(!"DRAFT".equals(h.get("STATUS")),"Open this draft in the voucher form / 请在凭证办理中打开此草稿");
            var row=Sql.one(c,"select x.*,u.username as submitter,m.username as reviewer,f.username as fulfiller "
                    +"from aftersale_application x join account u on u.account_id=x.submitted_by left join account m on m.account_id=x.reviewed_by "
                    +"left join account f on f.account_id=? where x.document_id=? order by x.application_version desc fetch first row only",
                    h.get("CONFIRMED_BY"),id);
            require(!row.isEmpty(),"No versioned application; see original history / 此单请查看原始历史记录");
            long v=((Number)row.get("APPLICATION_VERSION")).longValue();
            var input=JsonCodec.read(str(row,"INPUT_SNAPSHOT"),AfterSale.Input.class);
            var posted=Sql.one(c,"select m.amount_signed,r.commit_ordinal from money_entry m join op_result r on r.request_key=m.request_key "
                    +"join op_intent i on i.request_key=m.request_key where i.kind='AFTERSALE_CONFIRM' and m.leg_key='SETTLEMENT' and m.document_id=?",id);
            var originals=new ArrayList<AfterSale.Original>();
            // Only the stable lines already admitted to this submitted application can be disclosed.
            if(!posted.isEmpty())for(String line:input.surrenders().stream().map(AfterSale.Surrender::originalLineId).distinct().toList()){
                // Once both transactions have been reversed the old application stays readable,
                // but there is no active entitlement on the reversed original receipt.
                var sale=Sql.one(c,"select d.status from document d join doc_line l on l.document_id=d.document_id where l.line_id=?",line);
                if("CONFIRMED".equals(sale.get("STATUS")))originals.add(original(c,line));
            }
            return new Application(id,v,str(h,"STATUS"),str(row,"SUBMITTER"),String.valueOf(row.get("SUBMITTED_AT")),
                    str(row,"REVIEWER"),Objects.toString(row.get("REVIEWED_AT"),""),str(row,"REVIEW_REASON"),
                    str(row,"FULFILLER"),Objects.toString(h.get("CONFIRMED_AT"),""),
                    input, SNAPSHOT.readValue(str(row,"QUOTE_SNAPSHOT"),AfterSale.Quote.class),
                    Sql.rows(c,"select original_name from aftersale_application_image where document_id=? and application_version=? order by slot_no",id,v)
                            .stream().map(r->str(r,"ORIGINAL_NAME")).toList(),
                    money(posted,"AMOUNT_SIGNED"),(Long)posted.get("COMMIT_ORDINAL"),List.copyOf(originals));
        });
    }
    List<String> applications(Store.Session s,String state) {
        return store.read(s,(c,a)->{
            role(a,"CLERK","MANAGER");
            String sql="select d.document_id from document d where d.kind='AFTERSALE' and exists "
                    +"(select 1 from aftersale_application x where x.document_id=d.document_id) and d.status=? ";
            var rows=a.role().equals("MANAGER")?Sql.rows(c,sql+"order by d.created_at desc,d.document_id",state):
                    Sql.rows(c,sql+"and d.created_by=? order by d.created_at desc,d.document_id",state,a.id());
            return rows.stream().map(r->str(r,"DOCUMENT_ID")).toList();
        });
    }
    record PhotoVersion(long version,int count) {}
    List<PhotoVersion> submittedPhotoVersions(Store.Session session,String id) {
        return store.read(session,(c,actor)->{
            documentFor(c,actor,id,true);
            return Sql.rows(c,"select application_version,count(*) as pictures from aftersale_application_image "
                    +"where document_id=? group by application_version order by application_version desc",id)
                    .stream().map(r->new PhotoVersion(((Number)r.get("APPLICATION_VERSION")).longValue(),((Number)r.get("PICTURES")).intValue())).toList();
        });
    }

    ReceiptImage applicationImage(Store.Session s,String id,long version,int slot) {
        return store.read(s,(c,a)->{
            documentFor(c,a,id,true);
            var row=Sql.one(c,"select original_name,content_hash,original_bytes from aftersale_application_image where document_id=? and application_version=? and slot_no=?",id,version,slot);
            require(!row.isEmpty(),"Image unavailable / 无法读取该图片");
            var image=new ReceiptImage(str(row,"ORIGINAL_NAME"),(byte[])row.get("ORIGINAL_BYTES"));
            require(image.digest().equals(str(row,"CONTENT_HASH")),"Saved image does not match its version / 原图与版本不一致");
            return image;
        });
    }

    static List<?> terms(AfterSale.Quote q) {
        return List.of(q.allocations().stream().map(a->List.of(a.line(),a.amount())).toList(),
                q.issues().stream().map(i->List.of(i.line(),i.price(),i.amount())).toList(),q.net());
    }
    AfterSale.Quote approvedQuote(Connection c,Store.Actor actor,String id,long version,AfterSale.Input input,Instant now) throws Exception {
        var row=Sql.one(c,"select input_snapshot,quote_snapshot from aftersale_application where document_id=? and application_version=? and decision='APPROVED'",id,version);
        require(!row.isEmpty() && input.equals(JsonCodec.read(str(row,"INPUT_SNAPSHOT"),AfterSale.Input.class)),
                "The items do not match the approved version / 明细与批准版本不一致");
        var approved=SNAPSHOT.readValue(str(row,"QUOTE_SNAPSHOT"),AfterSale.Quote.class);
        var header=documentFor(c,actor,id,false);match(version(header),version);
        var current="HANDOFF".equals(header.get("STATUS"))?CounterProtection.atSettlement(c,id,version):calculate(c,actor,id,version,input,now);
        require(terms(approved).equals(terms(current)),
                "Settlement changed. Approved net ¥"+approved.net()+", now ¥"+current.net()+"; replacements ¥"+
                        approved.outgoing()+" → ¥"+current.outgoing()+" / 结算已变化，批准差额 ¥"+approved.net()+"，当前 ¥"+
                        current.net()+"，换出金额 ¥"+approved.outgoing()+" → ¥"+current.outgoing()+"。请核对批准版。");
        return current;
    }
    public AfterSale.Quote counterPreview(Store.Session s,String id) {
        return store.read(s,(c,a)->{
            var h=documentFor(c,a,id,false);
            require(Set.of("APPROVED","HANDOFF").contains(h.get("STATUS")),"Open the approved application / 请打开已批准申请");
            return approvedQuote(c,a,id,version(h),JsonCodec.read(str(h,"DRAFT_INPUT"),AfterSale.Input.class),store.now());
        });
    }
    public String beginHandoff(Store.Session s,String id,long submitted,String paymentKey,String key) {
        require(UUID.fromString(paymentKey).toString().equals(paymentKey) && !paymentKey.equals(key),
                "Use separate handover and settlement requests / 接办与结算须使用各自的请求键");
        return withCounter(id,()->{
            store.hit("BEFORE_COUNTER_CLAIM");
            require(!held(id),"Another counter is handling this application / 另一窗口正在办理本单交付");
            store.read(s,(c,a)->{
                var h=documentFor(c,a,id,false);
                require("APPROVED".equals(h.get("STATUS")),"Check the existing handover before exchanging money or goods / 交接前请核对原办理");
                require(Sql.count(c,"select count(*) from op_intent where request_key=?",paymentKey)==0,
                        "Choose a new settlement request / 请使用新的结算请求");
                for(var prior:Sql.rows(c,"select i.canonical_input from op_intent i join op_result r on r.request_key=i.request_key "
                        +"where i.target_id=? and i.kind in ('AFTERSALE_HANDOFF','AFTERSALE_RECOVER')",id)){
                    require(!paymentKey.equals(Store.JSON.readTree(str(prior,"CANONICAL_INPUT")).path("input").path("paymentKey").asText()),
                            "This payment key belongs to an earlier handover / 该请求键已用于此前的柜台交接");
                }
                return null;
            });
            String receipt=store.write(s,key,"AFTERSALE_HANDOFF",id,Map.of("version",submitted,"paymentKey",paymentKey),tx->{
                var h=documentFor(tx.c(),tx.actor(),id,false);match(version(h),submitted);
                require("APPROVED".equals(h.get("STATUS")),"Only an approved application may enter handover / 仅已批准待接办的申请可交付");
                var q=approvedQuote(tx.c(),tx.actor(),id,submitted,JsonCodec.read(str(h,"DRAFT_INPUT"),AfterSale.Input.class),tx.time().toInstant());
                CounterProtection.reserve(tx.c(),id,submitted,q,true);
                Sql.update(tx.c(),"update aftersale_application set handoff_key=?,handoff_at=? where document_id=? and application_version=?",
                        paymentKey,tx.time(),id,submitted);
                Sql.update(tx.c(),"update document set status='HANDOFF' where document_id=?",id);
                event(tx,"COUNTER_HANDOFF",Map.of("version",submitted,"net",q.net()));
                return detail(Map.of("target",id,"version",submitted,"status","HANDOFF","amount",q.net(),"quote",q));
            });
            // Replaying a historical claim cannot grant a second physical handover.
            var current=store.read(s,(c,a)->Sql.one(c,"select d.status,x.handoff_key from document d join aftersale_application x "
                    +"on x.document_id=d.document_id and x.application_version=d.version where d.document_id=?",id));
            require("HANDOFF".equals(current.get("STATUS")) && paymentKey.equals(current.get("HANDOFF_KEY")),
                    "Check the existing handover / 请核对原柜台交接");
            counters.put(counter(id),new Holder(store,s,paymentKey));
            return receipt;
        });
    }
    public String releaseHandoff(Store.Session s,String id,String observedClaim,String key) {
        return withCounter(id,()->{
            store.read(s,(c,a)->documentFor(c,a,id,false));
            require(!held(id),"Another counter is still handling this application / 原交接窗口仍在办理");
            return store.write(s,key,"AFTERSALE_RELEASE",id,Map.of("handoffKey",observedClaim,"noPhysicalExchange",true),tx->{
                var h=documentFor(tx.c(),tx.actor(),id,false);
                require("HANDOFF".equals(h.get("STATUS")),"Check the original handover / 请核对原交接");
                store.hit("RECONCILE_READ");
                var check=Finance.inspect(tx.c(),tx.actor(),"AFTERSALE_CONFIRM",id,null);
                require("NO_INTENT".equals(check.state()) && observedClaim.equals(check.handoffKey()) && !check.delivered(),
                        "Check this counter handover again / 请重新核对本次柜台交接");
                CounterProtection.release(tx.c(),id);
                require(Sql.update(tx.c(),"update aftersale_application set handoff_key=null,handoff_at=null where document_id=? and application_version=? and handoff_key=?",id,version(h),observedClaim)==1,
                        "The handover changed / 柜台接办已变更");
                Sql.update(tx.c(),"update document set status='APPROVED' where document_id=?",id);
                event(tx,"HANDOFF_RELEASED",Map.of("version",version(h),"handoffKey",observedClaim,"noPhysicalExchange",true));
                return detail(Map.of("target",id,"status","APPROVED"));
            });
        });
    }
    /** The clerk explicitly checked that neither money nor goods changed hands. */
    public String reviseUnposted(Store.Session s,String id,String previous,String key) {
        return withCounter(id,()->{
            store.read(s,(c,a)->documentFor(c,a,id,false));
            require(!held(id),"Another counter is still handling this application / 原交接窗口仍在办理");
            return store.write(s,key,"AFTERSALE_REVISE_UNPOSTED",id,Map.of("original",previous,"noPhysicalExchange",true),tx->{
                var h=documentFor(tx.c(),tx.actor(),id,false);
                require("HANDOFF".equals(h.get("STATUS")),"Check the original handover / 请核对原交接");
                store.hit("RECONCILE_READ");
                var check=Finance.inspect(tx.c(),tx.actor(),"AFTERSALE_CONFIRM",id,previous);
                require("UNPOSTED".equals(check.state()) && previous.equals(check.handoffKey()) && !check.delivered(),
                        "Verify the original unposted request / 请核实本次未入账的原请求");
                CounterProtection.release(tx.c(),id);
                AfterSaleDraftImages.fromSubmission(tx.c(),id,version(h));
                Sql.update(tx.c(),"insert into aftersale_retired_request values(?,?,?)",previous,id,version(h));
                Sql.update(tx.c(),"update document set status='DRAFT',version=version+1 where document_id=?",id);
                event(tx,"APPLICATION_REVISE",Map.of("previousVersion",version(h),"noPhysicalExchange",true,"original",previous));
                return detail(Map.of("target",id,"status","DRAFT","version",version(h)+1));
            });
        });
    }
    public String recoverUnprepared(Store.Session s,String id,String observedClaim,AfterSale.Quote quote,boolean exchanged,String freshKey) {
        require(exchanged,"Verify actual counter handover first / 请先核实已实际交接的钱货");
        require(UUID.fromString(freshKey).toString().equals(freshKey),"A new settlement request is required / 请使用新的结算请求");
        return withCounter(id,()->{
            var current=application(s,id);
            require(!held(id),"Original counter is still active / 原柜台窗口仍在办理");
            var checked=store.read(s,(c,a)->{store.hit("RECONCILE_READ");return Finance.inspect(c,a,"AFTERSALE_CONFIRM",id,null);});
            require("NO_INTENT".equals(checked.state()) && observedClaim.equals(checked.handoffKey()),"Handover changed. Check it again / 接办已变更，请重查");
            String postingKey=checked.delivered()?observedClaim:freshKey;
            if(!checked.delivered())store.write(s,Store.key(),"AFTERSALE_RECOVER",id,
                    Map.of("version",current.version(),"handoffKey",observedClaim,"paymentKey",freshKey,"alreadyExchanged",true),tx->{
                var h=documentFor(tx.c(),tx.actor(),id,false);match(version(h),current.version());
                require("HANDOFF".equals(h.get("STATUS")),"Check the original handover / 请核对原交接");
                store.hit("RECONCILE_READ");
                var check=Finance.inspect(tx.c(),tx.actor(),"AFTERSALE_CONFIRM",id,null);
                require("NO_INTENT".equals(check.state()) && observedClaim.equals(check.handoffKey()) && !check.delivered(),
                        "Query the original financial request / 请核对原收退款请求");
                var q=approvedQuote(tx.c(),tx.actor(),id,current.version(),current.input(),tx.time().toInstant());
                require(q.basis().equals(quote.basis()),"Preview the current amount again / 请重新核价");
                require(Sql.count(tx.c(),"select count(*) from op_intent where request_key=?",freshKey)==0 &&
                        !freshKey.equals(observedClaim) && Sql.update(tx.c(),"update aftersale_application set handoff_key=? where document_id=? and application_version=? and handoff_key=?",
                                freshKey,id,current.version(),observedClaim)==1,"Choose a new recovery request / 补记须使用新的请求键");
                event(tx,"COUNTER_RECONCILED",Map.of("version",current.version(),"handoffKey",observedClaim,"paymentKey",freshKey,"alreadyExchanged",true));
                return detail(Map.of("target",id,"version",current.version()));
            });
            counters.put(counter(id),new Holder(store,s,postingKey));
            return confirm(s,id,current.version(),current.input(),quote,true,postingKey);
        });
    }

    String recoverPrepared(Store.Session s,String id,String paymentKey) {
        return withCounter(id,()->{
            store.read(s,(c,a)->documentFor(c,a,id,false));
            require(!held(id),"Original counter is still active / 原柜台窗口仍在办理");
            var check=store.read(s,(c,a)->{store.hit("RECONCILE_READ");return Finance.inspect(c,a,"AFTERSALE_CONFIRM",id,paymentKey);});
            require("UNPOSTED".equals(check.state()) && paymentKey.equals(check.handoffKey()),
                    "Check the original settlement / 请核对原结算");
            var request=JsonCodec.read(JsonCodec.tree(check.input()).required("input").toString(),AfterSale.ConfirmInput.class);
            if(!check.delivered())store.write(s,Store.key(),"AFTERSALE_DELIVERED",id,
                    Map.of("version",request.version(),"paymentKey",paymentKey,"alreadyExchanged",true),tx->{
                store.hit("RECONCILE_READ");
                var current=Finance.inspect(tx.c(),tx.actor(),"AFTERSALE_CONFIRM",id,paymentKey);
                require("UNPOSTED".equals(current.state()) && paymentKey.equals(current.handoffKey()),"Check the original handover / 请核对原接办");
                event(tx,"COUNTER_RECONCILED",Map.of("version",request.version(),"paymentKey",paymentKey,"alreadyExchanged",true));
                return detail(Map.of("target",id,"version",request.version()));
            });
            return confirm(s,id,request.version(),request.input(),counterPreview(s,id),true,paymentKey);
        });
    }
}
