package nz.ac.aut.pdc.p2;

import java.math.BigDecimal;
import java.sql.Connection;
import java.util.*;
import static nz.ac.aut.pdc.p2.InventoryDao.*;

/** D1 dependency groups are excluded only when their individual signed effects match. */
public final class Reversal {
    public record Plan(String document,long version,List<Map<String,Object>> lines,List<Map<String,Object>> stock,
                       List<Map<String,Object>> money,List<Map<String,Object>> allocations,List<String> blockers) {}
    private final Store store;
    public Reversal(Store store){this.store=store;}
    private static final String MOVES="SELECT S.*,L.BARCODE,L.DOCUMENT_ID FROM STOCK_ENTRY S JOIN DOC_LINE L ON L.LINE_ID=S.SOURCE_LINE_ID ";
    private static final String ALLOCS="SELECT R.*,L.DOCUMENT_ID,L.QUANTITY FROM REDEMPTION R JOIN DOC_LINE L ON L.LINE_ID=R.SOURCE_LINE_ID ";
    private static List<Map<String,Object>> moves(Connection c,String id)throws Exception {return Sql.rows(c,MOVES+"WHERE L.DOCUMENT_ID=? ORDER BY S.STOCK_ENTRY_ID",id);}
    private static List<Map<String,Object>> money(Connection c,String id)throws Exception {return Sql.rows(c,"SELECT * FROM MONEY_ENTRY WHERE DOCUMENT_ID=? ORDER BY MONEY_ENTRY_ID",id);}
    private static List<Map<String,Object>> allocs(Connection c,String id)throws Exception {return Sql.rows(c,ALLOCS+"WHERE L.DOCUMENT_ID=? ORDER BY R.REDEMPTION_ID",id);}
    static boolean paired(Connection c,String candidate) throws Exception {
        var rev=Sql.one(c,"SELECT R.* FROM REVERSAL R JOIN DOCUMENT O ON O.DOCUMENT_ID=R.TARGET_DOCUMENT_ID JOIN DOCUMENT D ON D.DOCUMENT_ID=R.DOCUMENT_ID JOIN ACCOUNT A ON A.ACCOUNT_ID=R.AUTHORIZED_BY WHERE (R.TARGET_DOCUMENT_ID=? OR R.DOCUMENT_ID=?) AND O.STATUS='VOIDED' AND D.STATUS='CONFIRMED' AND A.ROLE IN ('MANAGER','ADMIN')",candidate,candidate);
        if(rev.isEmpty())return false;
        String orig=str(rev,"TARGET_DOCUMENT_ID"),reverse=str(rev,"DOCUMENT_ID");
        if(SalesLedger.blockSale(c,orig)!=null)return false;
        var oldStock=moves(c,orig);var revStock=moves(c,reverse);
        if(oldStock.size()!=revStock.size())return false;
        for(var old:oldStock) if(revStock.stream().filter(r->Objects.equals(r.get("REVERSE_OF_ID"),old.get("STOCK_ENTRY_ID"))
            && Objects.equals(r.get("BARCODE"),old.get("BARCODE")) && Objects.equals(r.get("POSITION"),old.get("POSITION"))
            && number(r,"QUANTITY_DELTA")==-number(old,"QUANTITY_DELTA")).count()!=1)return false;
        var oldMoney=money(c,orig);var revMoney=money(c,reverse);
        if(oldMoney.size()!=revMoney.size())return false;
        for(var old:oldMoney) if(revMoney.stream().filter(r->Objects.equals(r.get("REVERSE_OF_ID"),old.get("MONEY_ENTRY_ID"))
            && ((BigDecimal)r.get("AMOUNT_SIGNED")).add((BigDecimal)old.get("AMOUNT_SIGNED")).signum()==0).count()!=1)return false;
        var oldAlloc=allocs(c,orig);var revAlloc=allocs(c,reverse);
        if(oldAlloc.size()!=revAlloc.size())return false;
        for(var old:oldAlloc) if(revAlloc.stream().filter(r->Objects.equals(r.get("REVERSE_OF_ID"),old.get("REDEMPTION_ID"))
            && Objects.equals(r.get("ORIGINAL_SALE_LINE_ID"),old.get("ORIGINAL_SALE_LINE_ID")) && "RELEASE".equals(r.get("EFFECT"))
            && number(r,"QUANTITY")==number(old,"QUANTITY") && ((BigDecimal)r.get("AMOUNT")).compareTo((BigDecimal)old.get("AMOUNT"))==0).count()!=1)return false;
        return true;
    }
    public Plan preview(Store.Session s,String id){return store.read(s,(c,a)->{role(a,"MANAGER","ADMIN");return plan(c,id);});}
    private record Location(String barcode,String position) {}
    static Plan plan(Connection c,String id) throws Exception {
        var h=header(c,id);
        require(List.of("APPROVED","CONFIRMED").contains(h.get("STATUS"))&&!"REVERSAL".equals(h.get("KIND")),
                "Choose an effective original document","请选择已生效的原单");
        var lines=Sql.rows(c,"SELECT * FROM DOC_LINE WHERE DOCUMENT_ID=? ORDER BY LINE_ID",id);
        var stock=moves(c,id);var blockers=new LinkedHashSet<String>();
        String saleBlock=SalesLedger.blockSale(c,id);if(saleBlock!=null)blockers.add(saleBlock);
        var claims=Sql.rows(c,"SELECT DISTINCT R.AFTERSALE_ID FROM REDEMPTION R JOIN DOC_LINE L ON L.LINE_ID=R.ORIGINAL_SALE_LINE_ID WHERE L.DOCUMENT_ID=? AND R.EFFECT='CONSUME'",id);
        for(var claim:claims){
            String aftersale=str(claim,"AFTERSALE_ID");
            if(!paired(c,aftersale))blockers.add("After-sale / 售后 "+aftersale);
        }
        var corrections=Sql.rows(c,"SELECT X.DOCUMENT_ID FROM LOSS_CORRECTION X JOIN DOCUMENT D ON D.DOCUMENT_ID=X.DOCUMENT_ID JOIN LOSS_RECORD K ON K.LOSS_ID=X.LOSS_ID JOIN DOC_LINE L ON L.LINE_ID=K.SOURCE_LINE_ID WHERE D.STATUS='CONFIRMED' AND (L.DOCUMENT_ID=? OR EXISTS (SELECT 1 FROM LOSS_CORRECTION Y WHERE Y.DOCUMENT_ID=? AND Y.LOSS_ID=X.LOSS_ID AND Y.CORRECTION_VERSION<X.CORRECTION_VERSION))",id,id);
        for(var r:corrections)blockers.add("Loss correction / 报损修正 "+r.get("DOCUMENT_ID"));
        Map<Location,Long> deltas=new LinkedHashMap<>();
        Map<String,Boolean> exclusions=new HashMap<>();
        for(var effect:stock) {
            String code=str(effect,"BARCODE"),pos=str(effect,"POSITION");
            var later=Sql.rows(c,MOVES+"WHERE L.BARCODE=? AND S.POSITION=? AND S.QUANTITY_DELTA<0 AND S.COMMIT_ORDINAL>? ORDER BY S.COMMIT_ORDINAL",
                    code,pos,number(effect,"COMMIT_ORDINAL"));
            for(var row:later) {
                String candidate=str(row,"DOCUMENT_ID");
                if(!exclusions.containsKey(candidate))exclusions.put(candidate,paired(c,candidate));
                if(!exclusions.get(candidate))blockers.add(code+" "+pos+row.get("QUANTITY_DELTA")+" · "+candidate);
            }
            deltas.merge(new Location(code,pos),-number(effect,"QUANTITY_DELTA"),Long::sum);
        }
        for(var e:deltas.entrySet()) {
            Location loc=e.getKey();
            if(Sql.balance(c,loc.barcode(),loc.position())+e.getValue()<0)blockers.add(loc.barcode()+" "+loc.position()+" — Insufficient balance / 余额不足");
        }
        return new Plan(id,number(h,"VERSION"),lines,stock,money(c,id),allocs(c,id),List.copyOf(blockers));
    }
    public String confirm(Store.Session s,String key,String reverse,String original,long version,String reason) {
        text(reason,"Enter a reversal reason","请输入冲销原因");
        return store.write(s,key,"REVERSAL",reverse,List.of(original,version,reason),tx->{
            role(tx.actor(),"MANAGER","ADMIN");var p=plan(tx.c(),original);
            require(version==p.version(),"Original changed. Preview again","原单已更新，请重新预览");
            require(p.blockers().isEmpty(),"Whole reversal blocked: "+String.join(", ",p.blockers()),"整单冲销受阻 "+String.join("，",p.blockers()));
            doc(tx.c(),tx.time(),reverse,"REVERSAL","CONFIRMED",tx.actor().id(),reason,null,true);
            Sql.update(tx.c(),"INSERT INTO REVERSAL(DOCUMENT_ID,TARGET_DOCUMENT_ID,AUTHORIZED_BY) VALUES (?,?,?)",reverse,original,tx.actor().id());
            Map<String,String> lines=new LinkedHashMap<>(),pairs=new LinkedHashMap<>();
            for(var l:p.lines()){
                String id=Store.id("L");lines.put(str(l,"LINE_ID"),id);
                line(tx.c(),id,reverse,"REVERSAL",str(l,"BARCODE"),(int)number(l,"QUANTITY"),str(l,"DISPOSITION"));
            }
            for(var row:p.stock()){
                String old=str(row,"STOCK_ENTRY_ID"),line=lines.get(str(row,"SOURCE_LINE_ID"));
                pairs.put(old,movement(tx,line,str(row,"POSITION"),-(int)number(row,"QUANTITY_DELTA"),"REVERSE-"+old,null,row.get("TRANSFER_KEY")==null?null:line,old));
            }
            for(var row:p.money()){
                String old=str(row,"MONEY_ENTRY_ID"),id=Store.id("M");
                Sql.update(tx.c(),"INSERT INTO MONEY_ENTRY(MONEY_ENTRY_ID,DOCUMENT_ID,AMOUNT_SIGNED,REQUEST_KEY,LEG_KEY,REVERSE_OF_ID) VALUES (?,?,?,?,?,?)",id,reverse,((BigDecimal)row.get("AMOUNT_SIGNED")).negate(),key,"REV-"+old,old);
                pairs.put(old,id);
            }
            SalesLedger.reverseAllocations(tx,original,reverse,lines);
            Sql.update(tx.c(),"UPDATE DOCUMENT SET STATUS='VOIDED',VERSION=VERSION+1 WHERE DOCUMENT_ID=?",original);
            String receipt=Store.json(Map.of("document",reverse,"original",original,"reason",reason,"pairs",pairs));
            event(tx.c(),tx.time(),original,nextEvent(tx.c(),original),"VOIDED",tx.actor().id(),receipt);
            event(tx.c(),tx.time(),reverse,1,"REVERSAL",tx.actor().id(),receipt);return receipt;
        });
    }
}

