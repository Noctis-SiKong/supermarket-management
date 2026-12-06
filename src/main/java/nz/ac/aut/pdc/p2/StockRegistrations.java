package nz.ac.aut.pdc.p2;

import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import static nz.ac.aut.pdc.p2.InventoryDao.*;

/** Reconciles a single opening or store loss against the original request and its stock ledger. */
final class StockRegistrations {
    enum Kind { OPENING, LOSS_RECORD }
    enum State { NOT_FOUND, UNKNOWN, ROLLED_BACK, POSTED }
    record Operation(Kind kind,String target,String key,Inventory.StockForm opening,Loss.Form loss) {
        String barcode(){return kind==Kind.OPENING?opening.barcode():loss.barcode();}
        String position(){return kind==Kind.OPENING?opening.position():loss.position();}
        int quantity(){return kind==Kind.OPENING?opening.quantity():loss.quantity();}
        int delta(){return kind==Kind.OPENING?quantity():-quantity();}
        String reason(){return kind==Kind.OPENING?opening.source():loss.reason();}
    }
    record Receipt(String line,String actor,long warehouse,long shelf,long ordinal) {}
    record Check(State state,Operation operation,Receipt receipt) {}
    private final Store store;
    StockRegistrations(Store store){this.store=store;}

    static Kind kindOf(String kind){
        return switch(kind){case "OPENING" -> Kind.OPENING; case "LOSS_RECORD" -> Kind.LOSS_RECORD; default -> null;};
    }
    static Operation opening(String target,String key,Inventory.StockForm form){
        return new Operation(Kind.OPENING,target,key,form,null);
    }
    static Operation loss(String target,String key,Loss.Form form){
        return new Operation(Kind.LOSS_RECORD,target,key,null,form);
    }
    static String lineId(String key){return "L-"+key;}
    static void authorize(Store.Actor actor,Kind kind){
        if(kind==Kind.OPENING)role(actor,"MANAGER","ADMIN");else role(actor,"MANAGER");
    }
    static IllegalStateException checkOriginal(){
        return new IllegalStateException("Check the original stock registration / 请核对原库存登记");
    }

    List<String> recent(Store.Session session,Kind kind){
        return store.read(session,(c,a)->{
            authorize(a,kind);store.hit("STOCK_REGISTRATION_LIST");
            return Sql.rows(c,"SELECT target_id FROM op_intent WHERE actor_id=? AND kind=? AND target_id<>? "+
                    "ORDER BY created_at DESC,request_key",a.id(),kind.name(),DemoData.SEED_OPENING)
                    .stream().map(r->str(r,"TARGET_ID")).toList();
        });
    }
    Check lookup(Store.Session session,Kind kind,String target,Operation expected){
        var guard=store.reserve(target);
        try{
            if(!store.exclusive(guard)||!guard.lock.tryLock())return new Check(State.UNKNOWN,expected,null);
            try{
                return store.read(session,(c,a)->{
                    authorize(a,kind);store.hit("STOCK_REGISTRATION_LOOKUP");
                    return inspect(c,a,kind,target,expected);
                });
            }finally{guard.lock.unlock();}
        }catch(SecurityException e){throw e;}
        catch(RuntimeException e){return new Check(State.UNKNOWN,expected,null);}
        finally{store.release(target,guard);}
    }
    static Check inspect(Connection c,Store.Actor actor,Kind kind,String target,Operation expected) throws Exception {
        var intents=Sql.rows(c,"SELECT i.*,r.receipt_snapshot,r.document_id,r.commit_ordinal,r.completed_at "+
                "FROM op_intent i LEFT JOIN op_result r ON i.request_key=r.request_key WHERE i.kind=? AND i.target_id=?",
                kind.name(),target);
        var doc=Sql.one(c,"SELECT * FROM document WHERE document_id=?",target);
        if(intents.isEmpty() && doc.isEmpty() && expected==null)return new Check(State.NOT_FOUND,null,null);
        var unknown=new Check(State.UNKNOWN,expected,null);
        if(intents.size()!=1)return unknown;
        var row=intents.get(0);
        if(!actor.id().equals(str(row,"ACTOR_ID")))
            throw new SecurityException("This registration belongs to another account / 此登记属于其他经办人");
        String key=str(row,"REQUEST_KEY"),raw=str(row,"CANONICAL_INPUT");
        if(row.get("SUPERSEDED_BY")!=null || !Store.digest(raw).equals(str(row,"CONTENT_HASH")))return unknown;
        var envelope=Store.JSON.readTree(raw);
        if(envelope.path("version").asInt()!=1 || !target.equals(envelope.path("target").textValue()))return unknown;
        var input=envelope.required("input");
        var op=kind==Kind.OPENING?opening(target,key,Store.JSON.treeToValue(input,Inventory.StockForm.class)):
                loss(target,key,Store.JSON.treeToValue(input,Loss.Form.class));
        if(expected!=null && !expected.equals(op))return unknown;
        unknown=new Check(State.UNKNOWN,op,null);
        if(Sql.count(c,"SELECT COUNT(*) FROM money_entry WHERE document_id=? OR request_key=?",target,key)!=0)return unknown;
        if(row.get("COMMIT_ORDINAL")==null){
            if(doc.isEmpty() && row.get("TRANSFER_ROLLED_BACK_AT")!=null &&
                    Sql.count(c,"SELECT COUNT(*) FROM loss_record WHERE loss_id=?",target)==0 &&
                    Sql.count(c,"SELECT COUNT(*) FROM doc_line WHERE line_id=?",lineId(key))==0)
                return new Check(State.ROLLED_BACK,op,null);
            return unknown;
        }
        String docKind=kind==Kind.OPENING?"OPENING":"LOSS";
        Object time=row.get("COMPLETED_AT");
        if(row.get("TRANSFER_ROLLED_BACK_AT")!=null || !target.equals(row.get("DOCUMENT_ID")) ||
                !docKind.equals(doc.get("KIND")) || !List.of("CONFIRMED","VOIDED").contains(str(doc,"STATUS")) ||
                !actor.id().equals(doc.get("CREATED_BY")) || !actor.id().equals(doc.get("CONFIRMED_BY")) ||
                !time.equals(doc.get("CONFIRMED_AT")) || !time.equals(doc.get("CREATED_AT")) ||
                !op.reason().equals(doc.get("REASON")))return unknown;
        String action=kind==Kind.OPENING?"OPENING":"REGISTER_LOSS";
        String snapshot=str(row,"RECEIPT_SNAPSHOT");
        var event=Sql.one(c,"SELECT * FROM doc_event WHERE document_id=? AND version=1",target);
        if(!action.equals(event.get("ACTION")) || !actor.id().equals(event.get("ACTOR_ID")) ||
                !time.equals(event.get("OCCURRED_AT")) || !snapshot.equals(event.get("DETAIL_SNAPSHOT")))return unknown;
        long ordinal=number(row,"COMMIT_ORDINAL");
        var receipt=verifyStock(c,op,docKind,actor.id(),ordinal,Store.JSON.readTree(snapshot));
        return receipt==null?unknown:new Check(State.POSTED,op,receipt);
    }

    private static Receipt verifyStock(Connection c,Operation op,String docKind,String actor,long ordinal,JsonNode saved)
            throws Exception {
        var lines=Sql.rows(c,"SELECT * FROM doc_line WHERE document_id=?",op.target());
        if(lines.size()!=1 || !op.target().equals(saved.path("document").textValue()))return null;
        var line=lines.get(0);
        String id=str(line,"LINE_ID");
        if(!docKind.equals(line.get("LINE_KIND")) || !op.barcode().equals(line.get("BARCODE")) ||
                op.quantity()!=number(line,"QUANTITY"))return null;
        var movements=Sql.rows(c,"SELECT * FROM stock_entry WHERE commit_ordinal=? OR source_line_id=?",ordinal,id);
        if(movements.size()!=1)return null;
        var movement=movements.get(0);
        String suffix=op.kind()==Kind.OPENING?"-OPEN":"-LOSS";
        if(!id.equals(movement.get("SOURCE_LINE_ID")) || !op.position().equals(movement.get("POSITION")) ||
                op.delta()!=number(movement,"QUANTITY_DELTA") || ordinal!=number(movement,"COMMIT_ORDINAL") ||
                !(id+suffix).equals(movement.get("EVENT_KEY")) || movement.get("REVERSE_OF_ID")!=null ||
                movement.get("TRANSFER_KEY")!=null || movement.get("RECEIPT_REVIEW_ID")!=null)return null;
        long warehouse=balanceAt(c,op.barcode(),"W",ordinal),shelf=balanceAt(c,op.barcode(),"S",ordinal);
        if(op.kind()==Kind.OPENING){
            if(!id.equals(saved.path("line").textValue()) || line.get("DISPOSITION")!=null ||
                    !sameNumber(saved,"warehouse",warehouse) || !sameNumber(saved,"shelf",shelf))return null;
        }else{
            // The earlier LOSS receipt omitted the line ID. Its unique source row still identifies it.
            if(saved.has("line") && !id.equals(saved.path("line").textValue()))return null;
            var balance=saved.path("balance");
            if(!op.barcode().equals(balance.path("barcode").textValue()) ||
                    !sameNumber(balance,"warehouseAfter",warehouse) || !sameNumber(balance,"shelfAfter",shelf) ||
                    !sameNumber(balance,"warehouseDelta",op.position().equals("W")?op.delta():0) ||
                    !sameNumber(balance,"shelfDelta",op.position().equals("S")?op.delta():0) ||
                    !Store.JSON.valueToTree(op.loss()).equals(saved.path("registration")) ||
                    !Objects.equals(op.loss().disposition(),line.get("DISPOSITION")))return null;
            var loss=Sql.one(c,"SELECT * FROM loss_record WHERE loss_id=?",op.target());
            if(!id.equals(loss.get("SOURCE_LINE_ID")) || !"STORE".equals(loss.get("ORIGIN")) ||
                    !op.position().equals(loss.get("SOURCE_POSITION")))return null;
            if(Sql.count(c,"SELECT COUNT(*) FROM doc_event WHERE document_id=? AND action='DISPOSE'",op.target())==0 &&
                    (!op.loss().disposition().equals(loss.get("DISPOSITION")) ||
                    !(op.loss().pending()?"PENDING":"DISPOSED").equals(loss.get("DISPOSITION_STATE"))))return null;
        }
        return new Receipt(id,actor,warehouse,shelf,ordinal);
    }
    private static long balanceAt(Connection c,String barcode,String position,long ordinal) throws Exception {
        return Sql.count(c,"SELECT COALESCE(SUM(CAST(s.quantity_delta AS BIGINT)),0) FROM stock_entry s "+
                "JOIN doc_line l ON l.line_id=s.source_line_id WHERE l.barcode=? AND s.position=? AND s.commit_ordinal<=?",
                barcode,position,ordinal);
    }
    private static boolean sameNumber(JsonNode node,String field,long expected){
        var value=node.path(field);
        return value.isIntegralNumber() && value.canConvertToLong() && value.longValue()==expected;
    }
}
