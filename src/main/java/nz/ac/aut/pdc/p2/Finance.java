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
        var targets=store.read(s,(c,a)->Sql.rows(c,"SELECT t.kind,t.target_id,t.request_key FROM ("+
                "SELECT kind,target_id,request_key FROM op_intent WHERE actor_id=? AND kind IN ('SALE_CONFIRM','AFTERSALE_CONFIRM') "
                +"UNION ALL SELECT 'AFTERSALE_CONFIRM',d.document_id,CAST(NULL AS CHAR(36)) FROM document d "
                +"WHERE d.created_by=? AND d.kind='AFTERSALE' AND d.status='DRAFT' AND NOT EXISTS "
                +"(SELECT 1 FROM op_intent i WHERE i.target_id=d.document_id AND i.kind='AFTERSALE_CONFIRM' AND i.actor_id=?)) "
                +"AS t(kind,target_id,request_key) ORDER BY t.target_id,t.request_key",a.id(),a.id(),a.id()));
        var checks=new ArrayList<Check>();
        for(var t:targets) checks.add(reconcile(s,(String)t.get("KIND"),(String)t.get("TARGET_ID"),(String)t.get("REQUEST_KEY")));
        return List.copyOf(checks);
    }

    public Check reconcile(Store.Session session,String kind,String target,String key) {
        store.resolve(session);
        if(!financial(kind) || target==null || target.isBlank()) return state("PENDING",kind,target,key);
        var guard=store.reserve(target);
        try {
            if(!store.exclusive(guard) || !guard.lock.tryLock()) return state("PENDING",kind,target,key);
            try {
                return store.read(session,(c,a)->{store.hit("RECONCILE_READ"); return inspect(c,a,kind,target,key);});
            } finally {guard.lock.unlock();}
        } catch(SecurityException e){throw e;}
        catch(RuntimeException e){return state("PENDING",kind,target,key);}
        finally {store.release(target,guard);}
    }

    static Check inspect(Connection c,Store.Actor a,String kind,String target,String key) throws Exception {
        var h=Sql.one(c,"SELECT kind,status,created_by,confirmed_by,version FROM document WHERE document_id=?",target);
        if(!h.isEmpty() && !a.id().equals(h.get("CREATED_BY"))) throw new SecurityException("Operation unavailable / 无权查看该操作");
        List<Map<String,Object>> intents= key==null
                ?Sql.rows(c,"SELECT * FROM op_intent WHERE target_id=? AND kind=? AND superseded_by IS NULL",target,kind)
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
            if(!a.id().equals(intent.get("ACTOR_ID")) || !kind.equals(intent.get("KIND")) || !target.equals(intent.get("TARGET_ID")))
                throw new SecurityException("Operation unavailable / 无权查看该操作");
            key=(String)intent.get("REQUEST_KEY");
            String canonical=(String)intent.get("CANONICAL_INPUT");
            if(!Store.digest(canonical).equals(intent.get("CONTENT_HASH"))
                    || !target.equals(Store.JSON.readTree(canonical).path("target").asText())) return state("PENDING",kind,target,key);
            var result=Sql.one(c,"SELECT * FROM op_result WHERE request_key=?",key);
            if(intent.get("SUPERSEDED_BY")!=null) {
                var next=Sql.one(c,"SELECT actor_id,kind,target_id FROM op_intent WHERE request_key=?",intent.get("SUPERSEDED_BY"));
                if(!result.isEmpty() || !a.id().equals(next.get("ACTOR_ID")) || !kind.equals(next.get("KIND"))
                        || !target.equals(next.get("TARGET_ID")) || key.equals(intent.get("SUPERSEDED_BY"))
                        || Sql.count(c,"SELECT COUNT(*) FROM money_entry WHERE request_key=?",key)!=0)
                    return state("PENDING",kind,target,key);
                return new Check("SUPERSEDED",target,key,kind,"","",(String)intent.get("SUPERSEDED_BY"));
            }
            if(!result.isEmpty()) {
                String snapshot=(String)result.get("RECEIPT_SNAPSHOT");
                if(!cancellations.isEmpty() || !target.equals(result.get("DOCUMENT_ID")) || !a.id().equals(h.get("CONFIRMED_BY"))
                        || !("CONFIRMED".equals(h.get("STATUS")) || "VOIDED".equals(h.get("STATUS")))
                        || !SalesLedger.verify(c,kind,target,key,snapshot)) return state("PENDING",kind,target,key);
                var facts=Store.JSON.readTree(snapshot);
                var display=Store.JSON.createObjectNode();
                display.put("target",target); display.set("amount",facts.get("amount"));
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
        if(!h.isEmpty() && (!"DRAFT".equals(h.get("STATUS")) || !"AFTERSALE".equals(h.get("KIND"))))
            return state("PENDING",kind,target,key);
        if(intent.isEmpty()) {
            if(h.isEmpty() || !kind.equals("AFTERSALE_CONFIRM") || Sql.count(c,"SELECT COUNT(*) FROM op_intent WHERE target_id=? AND kind=?",target,kind)!=0)
                return state("PENDING",kind,target,key);
            return state("NO_INTENT",kind,target,key);
        }
        return new Check("UNPOSTED",target,key,kind,"",(String)intent.get("CANONICAL_INPUT"),"");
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
