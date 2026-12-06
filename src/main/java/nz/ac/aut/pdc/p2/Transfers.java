package nz.ac.aut.pdc.p2;

import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Connection;
import java.util.*;
import static nz.ac.aut.pdc.p2.InventoryDao.*;

/** One replenishment is one durable request, with two inventory movements for every submitted line. */
public final class Transfers {
    public record Line(String id, String barcode, int quantity) {}
    public record Form(List<Line> lines) {
        public Form { lines = List.copyOf(lines); }
    }
    public record Balance(String barcode,String original,String en,String zh,long warehouseBefore,long warehouseAfter,
                   long shelfBefore,long shelfAfter) {
        String label(boolean chinese) { return Inventory.displayName(barcode,original,chinese?zh:en,chinese); }
    }
    record Receipt(String document,Form form,List<Balance> balances) {}
    enum State { NOT_FOUND, UNKNOWN, ROLLED_BACK, POSTED }
    record Operation(String target,String key,Form form,Inventory.StockForm legacy) {}
    record Check(State state,Operation operation,Receipt receipt) {}
    private final Store store;
    Transfers(Store store){this.store=store;}

    List<Balance> preview(Store.Session session,Form form) {
        return store.read(session,(c,a)->{role(a,"MANAGER","CLERK");return balances(c,form);});
    }
    private static List<Balance> balances(Connection c,Form form) throws Exception {
        require(!form.lines().isEmpty(),"Enter at least one line","请至少录入一条上架明细");
        var ids=new HashSet<String>();
        var quantities=new LinkedHashMap<String,Long>();
        for(var l:form.lines()){
            require(l.id()!=null&&!l.id().isBlank()&&l.id().length()<=64&&ids.add(l.id()),
                    "Choose distinct transfer lines","请选择独立的上架明细");
            units(l.quantity());
            quantities.merge(l.barcode(),(long)l.quantity(),Math::addExact);
        }
        var products=InventoryDao.productsByBarcode(c,quantities.keySet());
        var result=new ArrayList<Balance>();
        for(var item:quantities.entrySet()){
            var p=products.get(item.getKey());
            require(p!=null,"Unknown product: "+item.getKey(),"未找到商品 "+item.getKey());
            long n=item.getValue();
            stock(p.barcode(),"W",n,p.warehouse());
            result.add(new Balance(p.barcode(),p.name(),p.enName(),p.zhName(),p.warehouse(),p.warehouse()-n,p.shelf(),p.shelf()+n));
        }
        return List.copyOf(result);
    }
    static Operation single(String target,String key,Inventory.StockForm form) {
        require("W".equals(form.position()),"Transfer starts in W","上架须从在仓转出");
        return new Operation(target,key,new Form(List.of(new Line("L-"+key,form.barcode(),form.quantity()))),form);
    }
    String confirm(Store.Session session,Operation op) {
        return store.write(session,op.key(),"TRANSFER",op.target(),op.legacy()==null?op.form():op.legacy(),tx->{
            role(tx.actor(),"MANAGER","CLERK");
            var snapshot=new Receipt(op.target(),op.form(),balances(tx.c(),op.form()));
            doc(tx.c(),tx.time(),op.target(),"TRANSFER","CONFIRMED",tx.actor().id(),null,null,true);
            for(var l:op.form().lines()){
                line(tx.c(),l.id(),op.target(),"TRANSFER",l.barcode(),l.quantity(),null);
                movement(tx,l.id(),"W",-l.quantity(),l.id()+"-W",null,l.id(),null);
                store.hit("TRANSFER_BEFORE_SHELF");
                movement(tx,l.id(),"S",l.quantity(),l.id()+"-S",null,l.id(),null);
            }
            String result;
            if(op.legacy()==null)result=Store.json(snapshot);
            else{
                var one=snapshot.balances().get(0);
                result=Store.json(Map.of("document",op.target(),"line",op.form().lines().get(0).id(),
                        "warehouse",one.warehouseAfter(),"shelf",one.shelfAfter()));
            }
            event(tx.c(),tx.time(),op.target(),1,"TRANSFER",tx.actor().id(),result);
            return result;
        });
    }

    List<DocumentChoice> recent(Store.Session session){
        return store.read(session,(c,a)->{
            role(a,"MANAGER","CLERK");
            return InventoryDao.recentEntries(c,a,"TRANSFER",DocumentKind.TRANSFER);
        });
    }

    /** A consistent read under the same target guard as posting. It never starts a retry. */
    Check lookup(Store.Session session,String target,Operation expected){
        var guard=store.reserve(target);
        try{
            if(!store.exclusive(guard)||!guard.lock.tryLock())return new Check(State.UNKNOWN,expected,null);
            try{
                return store.read(session,(c,a)->{
                    role(a,"MANAGER","CLERK");store.hit("TRANSFER_LOOKUP");
                    return inspect(c,a,target,expected);
                });
            }finally{guard.lock.unlock();}
        }catch(SecurityException e){throw e;}
        catch(RuntimeException e){return new Check(State.UNKNOWN,expected,null);}
        finally{store.release(target,guard);}
    }
    static Check inspect(Connection c,Store.Actor actor,String target,Operation expected) throws Exception {
        var entries=Sql.rows(c,"SELECT i.*,r.receipt_snapshot,r.document_id,r.commit_ordinal,r.completed_at FROM op_intent i "+
                "LEFT JOIN op_result r ON i.request_key=r.request_key WHERE i.kind='TRANSFER' AND i.target_id=?",target);
        var doc=Sql.one(c,"SELECT * FROM document WHERE document_id=?",target);
        if(entries.isEmpty()&&doc.isEmpty())
            return new Check(expected==null?State.NOT_FOUND:State.UNKNOWN,expected,null);
        var unknown=new Check(State.UNKNOWN,expected,null);
        if(entries.size()!=1)return unknown;
        var intent=entries.get(0);
        if(!actor.id().equals(str(intent,"ACTOR_ID")))throw new SecurityException("Transfer unavailable for this account / 当前账号不能查询此上架操作");
        String key=str(intent,"REQUEST_KEY"),raw=str(intent,"CANONICAL_INPUT");
        if(!Store.digest(raw).equals(str(intent,"CONTENT_HASH"))||intent.get("SUPERSEDED_BY")!=null)return unknown;
        var root=Store.JSON.readTree(raw);
        if(!target.equals(root.path("target").asText()))return unknown;
        JsonNode input=root.path("input");
        Operation op=input.has("lines")?new Operation(target,key,Store.JSON.treeToValue(input,Form.class),null):
                single(target,key,Store.JSON.treeToValue(input,Inventory.StockForm.class));
        if(expected!=null&&!op.equals(expected))return unknown;
        if(intent.get("COMMIT_ORDINAL")==null)
            return doc.isEmpty() && intent.get("TRANSFER_ROLLED_BACK_AT")!=null?new Check(State.ROLLED_BACK,op,null):unknown;
        if(intent.get("TRANSFER_ROLLED_BACK_AT")!=null)return unknown;
        if(!target.equals(intent.get("DOCUMENT_ID"))||!"TRANSFER".equals(doc.get("KIND"))||
                !actor.id().equals(doc.get("CONFIRMED_BY"))||!Objects.equals(doc.get("CONFIRMED_AT"),intent.get("COMPLETED_AT")))return unknown;
        String saved=str(intent,"RECEIPT_SNAPSHOT");
        var event=Sql.one(c,"SELECT detail_snapshot FROM doc_event WHERE document_id=? AND version=1 AND action='TRANSFER'",target);
        if(!saved.equals(event.get("DETAIL_SNAPSHOT")))return unknown;
        long ordinal=number(intent,"COMMIT_ORDINAL");
        var rootReceipt=Store.JSON.readTree(saved);
        Receipt receipt;
        if(rootReceipt.has("form")){
            receipt=Store.JSON.treeToValue(rootReceipt,Receipt.class);
            if(!receipt.form().equals(op.form()))return unknown;
        }else{
            // Older single-line receipts registered their line ID while the business transaction ran.
            var f=op.legacy();if(f==null)return unknown;
            var line=new Line(rootReceipt.path("line").asText(),f.barcode(),f.quantity());
            var product=Inventory.product(c,f.barcode());
            long w=rootReceipt.path("warehouse").asLong(),s=rootReceipt.path("shelf").asLong();
            receipt=new Receipt(rootReceipt.path("document").asText(),new Form(List.of(line)),List.of(new Balance(
                    f.barcode(),product.name(),product.enName(),product.zhName(),w+f.quantity(),w,s-f.quantity(),s)));
        }
        if(!target.equals(receipt.document())||!verifyLegs(c,receipt,ordinal))return unknown;
        return new Check(State.POSTED,op,receipt);
    }
    private static boolean verifyLegs(Connection c,Receipt receipt,long ordinal) throws Exception {
        var expected=new HashMap<String,Line>();
        for(var line:receipt.form().lines())expected.put(line.id(),line);
        if(Sql.count(c,"SELECT COUNT(*) FROM doc_line WHERE document_id=?",receipt.document())!=expected.size())return false;
        var legs=Sql.rows(c,"SELECT l.line_id,l.barcode,l.quantity,s.position,s.quantity_delta,s.transfer_key,s.commit_ordinal "+
                "FROM doc_line l JOIN stock_entry s ON s.source_line_id=l.line_id WHERE l.document_id=?",receipt.document());
        var paired=new HashSet<List<String>>();
        for(var leg:legs){
            var l=expected.get(str(leg,"LINE_ID")); String pos=str(leg,"POSITION");
            if(l==null||!l.barcode().equals(leg.get("BARCODE"))||number(leg,"QUANTITY")!=l.quantity()||
                    !l.id().equals(leg.get("TRANSFER_KEY"))||number(leg,"COMMIT_ORDINAL")!=ordinal||
                    number(leg,"QUANTITY_DELTA")!=("W".equals(pos)?-l.quantity():l.quantity())||
                    !paired.add(List.of(l.id(),pos)))return false;
        }
        return paired.size()==expected.size()*2;
    }
}
