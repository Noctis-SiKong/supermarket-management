package nz.ac.aut.pdc.p2;

import java.sql.*;
import java.util.*;

/** Determines which actions the original operator can take using one protected, consistent Derby view. */
public final class Finance {
    public record Check(String state,String target,String key,String kind,String summary,String input,String replacement) {}
    private final Store store;
    public Finance(Store store){this.store=store;}

    static boolean financial(String kind) {return "SALE_CONFIRM".equals(kind)||"AFTERSALE_CONFIRM".equals(kind);}
    private static Check state(String state,String kind,String target,String key) {
        return new Check(state,target,key,kind,"","","");
    }

    public List<Check> scan(Store.Session s) {
        var targets=store.read(s,(c,a)->Sql.rows(c,"""
                select t.kind,t.target_id,t.request_key from (
                  select kind,target_id,request_key from op_intent where actor_id=? and kind in ('SALE_CONFIRM','SEED_SALE','AFTERSALE_CONFIRM')
                  union all
                  select case when d.kind='SALE' then 'SALE_CONFIRM' else 'AFTERSALE_CONFIRM' end,
                         d.document_id,cast(null as char(36)) from document d
                  where d.created_by=? and d.kind in ('SALE','AFTERSALE') and d.status in ('HANDOFF','CONFIRMED','VOIDED')
                    and not exists (select 1 from op_intent i where i.target_id=d.document_id and i.actor_id=d.created_by
                      and ((d.kind='SALE' and i.kind in ('SALE_CONFIRM','SEED_SALE')) or (d.kind='AFTERSALE' and i.kind='AFTERSALE_CONFIRM'))
                      and i.superseded_by is null and not exists (select 1 from aftersale_retired_request x where x.request_key=i.request_key))
                ) as t(kind,target_id,request_key) order by t.target_id,t.request_key
                """,a.id(),a.id()));
        var checks=new ArrayList<Check>();
        for(var t:targets) {
            String kind=(String)t.get("KIND");
            checks.add(reconcile(s,"SEED_SALE".equals(kind)?"SALE_CONFIRM":kind,(String)t.get("TARGET_ID"),(String)t.get("REQUEST_KEY")));
        }
        return List.copyOf(checks);
    }

    /** A typed number must identify this operator's document or request before it can enter recovery. */
    boolean hasPaymentReference(Store.Session session,String kind,String target) {
        if(!financial(kind) || target==null || target.isBlank())return false;
        boolean afterSale="AFTERSALE_CONFIRM".equals(kind);
        return store.read(session,(c,actor)->{
            if(Sql.count(c,"SELECT COUNT(*) FROM document WHERE document_id=? AND created_by=? AND kind=?",
                    target,actor.id(),afterSale?"AFTERSALE":"SALE")>0)return true;
            if(Sql.count(c,"SELECT COUNT(*) FROM op_intent WHERE target_id=? AND actor_id=? AND kind IN (?,?)",
                    target,actor.id(),kind,afterSale?kind:"SEED_SALE")>0)return true;
            // Cancelling a draft without a voucher trace can remove the header.
            return afterSale && Sql.count(c,"SELECT COUNT(*) FROM op_intent i JOIN op_result r ON r.request_key=i.request_key "+
                    "WHERE i.target_id=? AND i.actor_id=? AND i.kind='AFTERSALE_CANCEL'",target,actor.id())>0;
        });
    }

    public Check reconcile(Store.Session session,String kind,String target,String key) {
        if(!financial(kind) || target==null || target.isBlank()){
            store.resolve(session);
            return state("PENDING",kind,target,key);
        }
        var guard=store.reserve(target);
        try {
            store.resolve(session);
            if(!store.exclusive(guard) || !guard.lock.tryLock()) return state("PENDING",kind,target,key);
            try {
                return store.read(session,(c,a)->{
                    store.hit("RECONCILE_READ");
                    var check=inspect(c,a,kind,target,key);
                    if(!"HANDOFF".equals(check.summary()) || !List.of("NO_INTENT","UNPOSTED").contains(check.state()))return check;
                    var order=Sql.one(c,"SELECT version,draft_input FROM document WHERE document_id=?",target);
                    var items=Store.JSON.readValue((String)order.get("DRAFT_INPUT"),AfterSale.Input.class);
                    try{
                        var quote=new AfterSale(store).approvedQuote(c,a,target,((Number)order.get("VERSION")).longValue(),items,store.now());
                        if("UNPOSTED".equals(check.state()) && !quote.basis().equals(
                                Store.JSON.readTree(check.input()).required("input").required("basis").asText()))
                            return state("PENDING",kind,target,check.key());
                    }catch(IllegalArgumentException changed){return state("PENDING",kind,target,check.key());}
                    return check;
                });
            } finally {guard.lock.unlock();}
        } catch(SecurityException e){throw e;}
        catch(RuntimeException e){return state("PENDING",kind,target,key);}
        finally {store.release(target,guard);}
    }

    static Check inspect(Connection c,Store.Actor a,String kind,String target,String key) throws Exception {
        var h=Sql.one(c,"SELECT kind,status,created_by,confirmed_by,version,draft_input FROM document WHERE document_id=?",target);
        if(!h.isEmpty() && !a.id().equals(h.get("CREATED_BY"))) throw new SecurityException("Operation unavailable / 无权查看该操作");
        String alternateKind="SALE_CONFIRM".equals(kind)?"SEED_SALE":kind;
        List<Map<String,Object>> intents= key==null
                ?Sql.rows(c,"SELECT i.* FROM op_intent i WHERE i.target_id=? AND i.kind IN (?,?) AND i.superseded_by IS NULL "+
                        "AND NOT EXISTS (SELECT 1 FROM aftersale_retired_request x WHERE x.request_key=i.request_key)",target,kind,alternateKind)
                :Sql.rows(c,"SELECT * FROM op_intent WHERE request_key=?",key);
        if(intents.size()>1) return state("PENDING",kind,target,key);
        var intent=intents.isEmpty()?Map.<String,Object>of():intents.get(0);
        // A cancellation being checked inside its own write has not advanced the counter yet.
        var cancellations=kind.equals("AFTERSALE_CONFIRM")?Sql.rows(c,
                "SELECT i.actor_id,i.canonical_input,i.content_hash,i.expected_version,r.document_id,r.receipt_snapshot "+
                "FROM op_intent i JOIN op_result r ON r.request_key=i.request_key "+
                "WHERE i.kind='AFTERSALE_CANCEL' AND i.target_id=? "+
                "AND r.commit_ordinal<=(SELECT last_ordinal FROM commit_counter)",target):List.<Map<String,Object>>of();
        if(!intent.isEmpty()) {
            boolean seeded="SALE_CONFIRM".equals(kind) && "SEED_SALE".equals(intent.get("KIND"));
            if(!a.id().equals(intent.get("ACTOR_ID")) || !(kind.equals(intent.get("KIND")) || seeded) || !target.equals(intent.get("TARGET_ID")))
                throw new SecurityException("Operation unavailable / 无权查看该操作");
            key=(String)intent.get("REQUEST_KEY");
            String canonical=(String)intent.get("CANONICAL_INPUT");
            if(!Store.digest(canonical).equals(intent.get("CONTENT_HASH"))
                    || !target.equals(Store.JSON.readTree(canonical).path("target").asText())) return state("PENDING",kind,target,key);
            var result=Sql.one(c,"SELECT * FROM op_result WHERE request_key=?",key);
            if(seeded && (intent.get("SUPERSEDED_BY")!=null || result.isEmpty() ||
                    Sql.count(c,"SELECT COUNT(*) FROM op_intent WHERE target_id=? AND kind IN ('SEED_SALE','SALE_CONFIRM')",target)!=1))
                return state("PENDING",kind,target,key);
            if(intent.get("SUPERSEDED_BY")!=null) {
                var next=Sql.one(c,"SELECT actor_id,kind,target_id FROM op_intent WHERE request_key=?",intent.get("SUPERSEDED_BY"));
                if(!result.isEmpty() || !a.id().equals(next.get("ACTOR_ID")) || !kind.equals(next.get("KIND"))
                        || !target.equals(next.get("TARGET_ID")) || key.equals(intent.get("SUPERSEDED_BY"))
                        || Sql.count(c,"SELECT COUNT(*) FROM money_entry WHERE request_key=?",key)!=0)
                    return state("PENDING",kind,target,key);
                return new Check("SUPERSEDED",target,key,kind,"","",(String)intent.get("SUPERSEDED_BY"));
            }
            var retired="AFTERSALE_CONFIRM".equals(kind)?Sql.one(c,
                    "SELECT x.document_id,v.submitted_by FROM aftersale_retired_request x LEFT JOIN aftersale_application v "+
                    "ON v.document_id=x.document_id AND v.application_version=x.application_version WHERE x.request_key=?",key):Map.of();
            if(!retired.isEmpty()){
                if(!result.isEmpty() || !target.equals(retired.get("DOCUMENT_ID")) || !a.id().equals(retired.get("SUBMITTED_BY"))
                        || Sql.count(c,"SELECT COUNT(*) FROM money_entry WHERE request_key=?",key)!=0)return state("PENDING",kind,target,key);
                return state("REAPPLICATION",kind,target,key);
            }
            if("HANDOFF".equals(h.get("STATUS")) && !consistentHandoff(c,target,a.id(),h,intent))
                return state("PENDING",kind,target,key);
            if(!result.isEmpty()) {
                String snapshot=(String)result.get("RECEIPT_SNAPSHOT");
                if(!cancellations.isEmpty() || !target.equals(result.get("DOCUMENT_ID")) || !a.id().equals(h.get("CONFIRMED_BY"))
                        || !("CONFIRMED".equals(h.get("STATUS")) || "VOIDED".equals(h.get("STATUS")))
                        || !(seeded ? SalesLedger.verifySeedSale(c,target,key,snapshot) : SalesLedger.verify(c,kind,target,key,snapshot)))
                    return state("PENDING",kind,target,key);
                var facts=Store.JSON.readTree(snapshot);
                var display=Store.JSON.createObjectNode();
                display.put("target",target); display.put("amount",new java.math.BigDecimal(facts.required("amount").asText()));
                display.put("receiptOrdinal",((Number)result.get("COMMIT_ORDINAL")).longValue());
                if(facts.has("dispositions")) {
                    var values=display.putArray("dispositions");
                    for(var d:facts.get("dispositions")) values.add(d.path("disposition").asText());
                }
                return new Check("POSTED",target,key,kind,display.toString(),"","");
            }
        }
        if(Sql.count(c,"SELECT COUNT(*) FROM money_entry WHERE document_id=?",target)!=0
                || Sql.count(c,"SELECT COUNT(*) FROM stock_entry s JOIN doc_line l ON l.line_id=s.source_line_id WHERE l.document_id=?",target)!=0
                || Sql.count(c,"SELECT COUNT(*) FROM redemption WHERE aftersale_id=?",target)!=0
                || Sql.count(c,"SELECT COUNT(*) FROM doc_event WHERE document_id=? AND action IN ('SALE_CONFIRM','AFTERSALE_CONFIRM')",target)!=0
                || Sql.count(c,"SELECT COUNT(*) FROM replacement WHERE aftersale_id=?",target)!=0
                || Sql.count(c,"SELECT COUNT(*) FROM loss_record r JOIN doc_line l ON l.line_id=r.source_line_id WHERE l.document_id=?",target)!=0)
            return state("PENDING",kind,target,key);
        if(kind.equals("AFTERSALE_CONFIRM") && (h.isEmpty() || !cancellations.isEmpty() || "CANCELLED".equals(h.get("STATUS")))) {
            if((key==null || !intent.isEmpty()) && cancellationRecorded(c,a,target,key,h,cancellations))
                return state("CANCELLED",kind,target,key);
            return state("PENDING",kind,target,key);
        }
        String status=(String)h.get("STATUS");
        if(!h.isEmpty() && (!"AFTERSALE".equals(h.get("KIND")) || !"AFTERSALE_CONFIRM".equals(kind)
                || !List.of("DRAFT","IN_REVIEW","APPROVED","DECLINED","HANDOFF").contains(status)))
            return state("PENDING",kind,target,key);
        if(intent.isEmpty()) {
            if(h.isEmpty() || !kind.equals("AFTERSALE_CONFIRM") || Sql.count(c,
                    "SELECT COUNT(*) FROM op_intent i WHERE i.target_id=? AND i.kind=? AND i.superseded_by IS NULL "+
                    "AND NOT EXISTS (SELECT 1 FROM aftersale_retired_request x WHERE x.request_key=i.request_key)",target,kind)!=0)
                return state("PENDING",kind,target,key);
            if("HANDOFF".equals(status) && !consistentHandoff(c,target,a.id(),h,intent))
                return state("PENDING",kind,target,key);
            // Only a claimed counter handoff can enter financial recovery without a durable payment intent.
            return new Check("NO_INTENT",target,key,kind,status,"","");
        }
        if(!h.isEmpty() && !List.of("DRAFT","HANDOFF").contains(status))return state("PENDING",kind,target,key);
        return new Check("UNPOSTED",target,key,kind,Objects.toString(status,""),(String)intent.get("CANONICAL_INPUT"),"");
    }

    private static boolean consistentHandoff(Connection c,String target,String actor,Map<String,Object> header,
                                            Map<String,Object> intent) throws Exception {
        var approved=Sql.one(c,"SELECT submitted_by,reviewed_by,reviewed_at,handoff_at,handoff_key,input_snapshot "+
                "FROM aftersale_application WHERE document_id=? AND application_version=? AND decision='APPROVED'",
                target,header.get("VERSION"));
        if(!actor.equals(approved.get("SUBMITTED_BY")) || approved.get("REVIEWED_BY")==null
                || approved.get("REVIEWED_AT")==null || approved.get("HANDOFF_AT")==null || approved.get("HANDOFF_KEY")==null
                || !Objects.equals(approved.get("INPUT_SNAPSHOT"),header.get("DRAFT_INPUT")))return false;
        if(intent.isEmpty())return true;
        var details=Store.JSON.readTree((String)intent.get("CANONICAL_INPUT")).required("input");
        return actor.equals(intent.get("ACTOR_ID")) && approved.get("HANDOFF_KEY").equals(intent.get("REQUEST_KEY"))
                && details.path("version").asLong(-1)==((Number)header.get("VERSION")).longValue()
                && details.required("input").equals(Store.JSON.readTree((String)approved.get("INPUT_SNAPSHOT")));
    }

    private static boolean cancellationRecorded(Connection c,Store.Actor actor,String target,String key,
                                                Map<String,Object> header,List<Map<String,Object>> cancellations) throws Exception {
        if(cancellations.size()!=1)return false;
        var cancellation=cancellations.get(0);
        String canonical=(String)cancellation.get("CANONICAL_INPUT");
        if(!actor.id().equals(cancellation.get("ACTOR_ID")) || !Store.digest(canonical).equals(cancellation.get("CONTENT_HASH")))
            return false;
        var request=Store.JSON.readTree(canonical);
        var receipt=Store.JSON.readTree((String)cancellation.get("RECEIPT_SNAPSHOT"));
        long version=((Number)cancellation.get("EXPECTED_VERSION")).longValue();
        if(!target.equals(request.path("target").asText()) || version!=request.path("input").path("version").asLong(-1)
                || !target.equals(receipt.path("target").asText())
                || receipt.has("financialRequest") && !Objects.equals(key,receipt.path("financialRequest").asText()))
            return false;
        if(Sql.count(c,"SELECT COUNT(*) FROM doc_line WHERE document_id=?",target)!=0 ||
                Sql.count(c,"SELECT COUNT(*) FROM op_result r JOIN op_intent i ON i.request_key=r.request_key "+
                        "WHERE i.kind='AFTERSALE_CONFIRM' AND i.target_id=?",target)!=0)return false;
        long traces=Sql.count(c,"SELECT COUNT(*) FROM read_trace WHERE draft_id=?",target);
        if(header.isEmpty())
            return "DELETED".equals(receipt.path("status").asText()) && cancellation.get("DOCUMENT_ID")==null && traces==0;
        return "CANCELLED".equals(receipt.path("status").asText()) && "AFTERSALE".equals(header.get("KIND"))
                && "CANCELLED".equals(header.get("STATUS")) && header.get("CONFIRMED_BY")==null
                && target.equals(cancellation.get("DOCUMENT_ID")) && ((Number)header.get("VERSION")).longValue()==version+1
                && traces>0 && Sql.count(c,"SELECT COUNT(*) FROM doc_event WHERE document_id=? AND action='CANCELLED' AND actor_id=?",
                        target,actor.id())==1;
    }
}
