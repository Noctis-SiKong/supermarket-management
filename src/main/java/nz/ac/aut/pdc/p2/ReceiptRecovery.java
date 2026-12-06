package nz.ac.aut.pdc.p2;

import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Connection;
import java.util.*;
import static nz.ac.aut.pdc.p2.InventoryDao.*;

/** Recover a single saved step; pending evidence never enables a new posting. */
final class ReceiptRecovery {
    record Check(String status,String key,String kind,String target,long version,String round,Receipt.Form form,String result) {}
    private final Store store;
    ReceiptRecovery(Store store){this.store=store;}

    Check lookup(Store.Session session,String target,String key){
        store.resolve(session);
        var guard=store.reserve(target);
        try{
            if(!store.exclusive(guard)||!guard.lock.tryLock())return unknown(target,key);
            try{return store.read(session,(c,a)->{store.hit("RECEIPT_LOOKUP");return inspect(c,a,target,key);});}
            finally{guard.lock.unlock();}
        }catch(SecurityException denied){throw denied;}
        catch(RuntimeException failed){return unknown(target,key);}
        finally{store.release(target,guard);}
    }
    private static Check unknown(String target,String key){return new Check("UNKNOWN",key,"",target,0,null,null,null);}
    static Check inspect(Connection c,Store.Actor actor,String target,String key)throws Exception{
        var row=Sql.one(c,"SELECT * FROM DOCUMENT WHERE DOCUMENT_ID=?",target);
        Receipt.View v=null;
        if(!row.isEmpty()){
            v=Receipt.load(c,target);Receipt.readAccess(actor,v);
        }else role(actor,"MANAGER");
        String query="SELECT I.*,R.RECEIPT_SNAPSHOT,R.COMMIT_ORDINAL FROM OP_INTENT I LEFT JOIN OP_RESULT R ON R.REQUEST_KEY=I.REQUEST_KEY WHERE I.TARGET_ID=? AND I.ACTOR_ID=? AND I.KIND LIKE 'RECEIPT_%'";
        List<Map<String,Object>> rows=key==null?Sql.rows(c,query+" AND I.SUPERSEDED_BY IS NULL ORDER BY I.CREATED_AT DESC FETCH FIRST ROW ONLY",target,actor.id()):
                Sql.rows(c,query+" AND I.REQUEST_KEY=?",target,actor.id(),key);
        if(rows.size()!=1){if(key!=null)return unknown(target,key);return new Check("NONE",null,"",target,0,null,null,null);}
        var intent=rows.get(0);key=str(intent,"REQUEST_KEY");String kind=str(intent,"KIND"),canonical=str(intent,"CANONICAL_INPUT");
        if(!Store.digest(canonical).equals(str(intent,"CONTENT_HASH")))return unknown(target,key);
        JsonNode root=Store.JSON.readTree(canonical),in=root.path("input");
        if(!target.equals(root.path("target").asText()))return unknown(target,key);
        if(!in.has("version")) return new Check("NONE",key,kind,target,0,null,null,null);
        long version=in.path("version").asLong();
        String round=in.path("round").isTextual()?in.path("round").asText():null;
        if(intent.get("SUPERSEDED_BY")!=null)return new Check("SUPERSEDED",key,kind,target,version,round,null,null);
        var form=in.has("form")?Store.JSON.treeToValue(in.path("form"),Receipt.Form.class):null;
        if(intent.get("COMMIT_ORDINAL")!=null){
            String result=str(intent,"RECEIPT_SNAPSHOT");var saved=Store.JSON.readValue(result,Receipt.Saved.class);
            if(!target.equals(saved.document()) || saved.version()!=version+1 || v==null || v.version()<saved.version())return unknown(target,key);
            var event=Sql.one(c,"SELECT EVENT_ID,ACTOR_ID,ACTION,DETAIL_SNAPSHOT FROM DOC_EVENT WHERE DOCUMENT_ID=? AND VERSION=?",target,saved.version());
            if(event.isEmpty() || !actor.id().equals(event.get("ACTOR_ID")))return unknown(target,key);
            if(form!=null && !form.equals(Store.JSON.readValue(str(event,"DETAIL_SNAPSHOT"),Receipt.Form.class)))return unknown(target,key);
            if(kind.equals("RECEIPT_APPROVE") && Sql.count(c,"SELECT COUNT(*) FROM STOCK_ENTRY WHERE RECEIPT_REVIEW_ID=? AND COMMIT_ORDINAL=?",saved.review(),intent.get("COMMIT_ORDINAL"))!=saved.postings().size())return unknown(target,key);
            return new Check("POSTED",key,kind,target,version,round,null,result);
        }
        if(v==null&&version!=0 || v!=null&&v.version()!=version)return unknown(target,key);
        if(kind.equals("RECEIPT_SAVE") || kind.equals("RECEIPT_SUBMIT") || kind.equals("RECEIPT_RESUBMIT")){
            if(v!=null)Receipt.editAccess(actor,v,round);
        }else if(kind.equals("RECEIPT_APPROVE")||kind.equals("RECEIPT_RETURN"))role(actor,"MANAGER","ADMIN");
        if(Sql.count(c,"SELECT COUNT(*) FROM DOC_EVENT WHERE DOCUMENT_ID=? AND VERSION>?",target,version)!=0)return unknown(target,key);
        if(v!=null && form!=null){
            for(var slot:form.images())if(!v.form().images().contains(slot)&&Sql.count(c,
                "SELECT COUNT(*) FROM ATTACHMENT WHERE RECEIPT_ID=? AND ATTACHMENT_ID=? AND IMAGE_VERSION=?",target,slot.id(),slot.version())!=0)return unknown(target,key);
        }
        return new Check("UNPOSTED",key,kind,target,version,round,form,null);
    }
}

