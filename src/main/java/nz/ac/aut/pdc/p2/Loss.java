package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import static nz.ac.aut.pdc.p2.InventoryDao.*;

public final class Loss {
    public record Form(String barcode,String position,int quantity,String reason,String disposition,boolean pending) {}
    public record Facts(String loss,String document,String barcode,String position,int quantity,String reason,String disposition,String state,long version) {}
    public record Correction(String loss,long version,String position,int quantity,String reason,String disposition) {}
    public record Difference(String barcode,long warehouseAfter,long shelfAfter,int warehouseDelta,int shelfDelta) {}
    private final Store store;
    public Loss(Store store){this.store=store;}
    public Difference preview(Store.Session s,Form f) {return store.read(s,(c,a)->{role(a,"MANAGER");return check(c,f);});}
    private static Difference check(Connection c,Form f) throws Exception {
        units(f.quantity());position(f.position());text(f.reason(),"Enter the reason for loss","请输入报损原因");
        text(f.disposition(),"Enter the disposition or pending status","请输入实际去向或待处置状态");
        var p=Inventory.product(c,f.barcode());stock(f.barcode(),f.position(),f.quantity(),f.position().equals("W")?p.warehouse():CounterProtection.availableShelf(c,f.barcode()));
        int w=f.position().equals("W")?-f.quantity():0,s=f.position().equals("S")?-f.quantity():0;
        return new Difference(f.barcode(),p.warehouse()+w,p.shelf()+s,w,s);
    }
    public String record(Store.Session s,String key,String id,Form f) {
        return store.write(s,key,"LOSS_RECORD",id,f,tx->{
            role(tx.actor(),"MANAGER");var d=check(tx.c(),f);String l=StockRegistrations.lineId(key);
            doc(tx.c(),tx.time(),id,"LOSS","CONFIRMED",tx.actor().id(),f.reason(),null,true);
            line(tx.c(),l,id,"LOSS",f.barcode(),f.quantity(),f.disposition());
            Sql.update(tx.c(),"INSERT INTO LOSS_RECORD(LOSS_ID,SOURCE_LINE_ID,ORIGIN,SOURCE_POSITION,DISPOSITION,DISPOSITION_STATE) VALUES (?,?,'STORE',?,?,?)",id,l,f.position(),f.disposition(),f.pending()?"PENDING":"DISPOSED");
            movement(tx,l,f.position(),-f.quantity(),l+"-LOSS",null,null,null);
            String result=Store.json(Map.of("document",id,"line",l,"balance",d,"registration",f));event(tx.c(),tx.time(),id,1,"REGISTER_LOSS",tx.actor().id(),result);return result;
        });
    }
    /** Reconstruct effective corrected facts. VOIDED corrections keep their historical snapshot. */
    static Facts facts(Connection c,String loss) throws Exception {
        var r=Sql.one(c,"SELECT X.*,L.BARCODE,L.QUANTITY,L.DOCUMENT_ID,D.REASON,D.STATUS,D.VERSION FROM LOSS_RECORD X JOIN DOC_LINE L ON X.SOURCE_LINE_ID=L.LINE_ID JOIN DOCUMENT D ON D.DOCUMENT_ID=L.DOCUMENT_ID WHERE X.LOSS_ID=?",loss);
        require(!r.isEmpty() && !"VOIDED".equals(r.get("STATUS")),"Choose an effective loss","请选择有效报损记录");
        var current=new Facts(loss,str(r,"DOCUMENT_ID"),str(r,"BARCODE"),str(r,"SOURCE_POSITION"),(int)number(r,"QUANTITY"),str(r,"REASON"),str(r,"DISPOSITION"),str(r,"DISPOSITION_STATE"),number(r,"VERSION"));
        var revisions=Sql.rows(c,"SELECT X.BEFORE_AFTER_SNAPSHOT,D.CONFIRMED_AT FROM LOSS_CORRECTION X JOIN DOCUMENT D ON D.DOCUMENT_ID=X.DOCUMENT_ID WHERE X.LOSS_ID=? AND D.STATUS='CONFIRMED' ORDER BY X.CORRECTION_VERSION DESC FETCH FIRST ROW ONLY",loss);
        if(revisions.isEmpty())return current;
        var revised=new ObjectMapper().readTree(str(revisions.get(0),"BEFORE_AFTER_SNAPSHOT")).get("after");
        boolean disposedLater=Sql.count(c,"SELECT COUNT(*) FROM DOC_EVENT WHERE DOCUMENT_ID=? AND ACTION='DISPOSE' AND OCCURRED_AT>?",current.document(),revisions.get(0).get("CONFIRMED_AT"))>0;
        return new Facts(loss,current.document(),current.barcode(),revised.get("position").asText(),revised.get("quantity").asInt(),current.reason(),
                disposedLater?current.disposition():revised.path("disposition").asText(),current.state(),current.version());
    }
    public Facts open(Store.Session s,String loss){return store.read(s,(c,a)->{role(a,"MANAGER","ADMIN");return facts(c,loss);});}
    public String dispose(Store.Session s,String key,String loss,long version,String destination) {
        text(destination,"Enter the actual disposition","请输入实际去向");
        return store.write(s,key,"LOSS_DISPOSE",loss,List.of(version,destination),tx->{
            role(tx.actor(),"MANAGER");Facts f=facts(tx.c(),loss);
            require(f.version()==version && f.state().equals("PENDING"),"Loss changed or already disposed","报损记录已更新或已处置");
            Sql.update(tx.c(),"UPDATE LOSS_RECORD SET DISPOSITION=?,DISPOSITION_STATE='DISPOSED' WHERE LOSS_ID=?",destination,loss);
            Sql.update(tx.c(),"UPDATE DOCUMENT SET VERSION=VERSION+1 WHERE DOCUMENT_ID=?",f.document());
            String result=Store.json(Map.of("loss",loss,"previous",f.disposition(),"disposition",destination));
            event(tx.c(),tx.time(),f.document(),nextEvent(tx.c(),f.document()),"DISPOSE",tx.actor().id(),result);return result;
        });
    }
    static Difference difference(Connection c,Facts f,Correction edit) throws Exception {
        require(f.position()!=null && f.version()==edit.version(),"Loss changed. Reopen current registration","报损记录已更新，请重新读取");
        position(edit.position());require(edit.quantity()>=0 && edit.quantity()<=9999,"Enter 0–9999 corrected units","修正数量须为 0 至 9999");
        text(edit.reason(),"Explain the correction","请说明修正原因");text(edit.disposition(),"Enter the disposition","请输入去向");
        var p=Inventory.product(c,f.barcode());
        int w=(f.position().equals("W")?f.quantity():0)-(edit.position().equals("W")?edit.quantity():0);
        int shelf=(f.position().equals("S")?f.quantity():0)-(edit.position().equals("S")?edit.quantity():0);
        stock(f.barcode(),"W",-w,p.warehouse());
        if(shelf<0)stock(f.barcode(),"S",-shelf,CounterProtection.availableShelf(c,f.barcode()));
        return new Difference(f.barcode(),p.warehouse()+w,p.shelf()+shelf,w,shelf);
    }
    public Difference previewCorrection(Store.Session s,Correction edit) {return store.read(s,(c,a)->{role(a,"ADMIN");return difference(c,facts(c,edit.loss()),edit);});}
    public String correct(Store.Session s,String key,String id,Correction edit) {
        return store.write(s,key,"LOSS_CORRECT",id,edit,tx->{
            role(tx.actor(),"ADMIN");Facts before=facts(tx.c(),edit.loss());var plan=difference(tx.c(),before,edit);
            String snapshot=Store.json(Map.of("before",before,"after",edit,"correction",id));
            doc(tx.c(),tx.time(),id,"LOSS_CORRECTION","CONFIRMED",tx.actor().id(),edit.reason(),null,true);
            String line=Store.id("L");
            int unitsMoved=Math.max(Math.abs(plan.warehouseDelta()),Math.abs(plan.shelfDelta()));
            if(unitsMoved>0)line(tx.c(),line,id,"CORRECTION",before.barcode(),unitsMoved,edit.disposition());
            if(plan.warehouseDelta()!=0)movement(tx,line,"W",plan.warehouseDelta(),line+"-W",null,null,null);
            if(plan.shelfDelta()!=0)movement(tx,line,"S",plan.shelfDelta(),line+"-S",null,null,null);
            long version=Sql.count(tx.c(),"SELECT COALESCE(MAX(CORRECTION_VERSION),0)+1 FROM LOSS_CORRECTION WHERE LOSS_ID=?",before.loss());
            Sql.update(tx.c(),"INSERT INTO LOSS_CORRECTION(DOCUMENT_ID,LOSS_ID,CORRECTION_VERSION,QUANTITY_DIFFERENCE,BEFORE_AFTER_SNAPSHOT) VALUES (?,?,?,?,?)",id,before.loss(),version,before.quantity()-edit.quantity(),snapshot);
            Sql.update(tx.c(),"UPDATE DOCUMENT SET VERSION=VERSION+1 WHERE DOCUMENT_ID=?",before.document());
            event(tx.c(),tx.time(),before.document(),nextEvent(tx.c(),before.document()),"CORRECTION",tx.actor().id(),snapshot);
            event(tx.c(),tx.time(),id,1,"CORRECTION",tx.actor().id(),snapshot);return Store.json(Map.of("document",id,"loss",before.loss(),"balance",plan));
        });
    }
}

