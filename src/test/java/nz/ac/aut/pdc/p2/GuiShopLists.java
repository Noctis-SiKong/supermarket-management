package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.util.List;
import java.util.Map;
import javax.swing.JTabbedPane;
import javax.swing.JTable;

/** Permanent GUI regression check for manager personal payments, 50-row movement order, and role isolation in SHOP. */
public final class GuiShopLists {
    private static Map<String,Object> ledger(GuiDriver g) throws Exception {
        try(Connection c=Startup.connect(g.db,false)) {
            c.setReadOnly(true);
            return Sql.one(c,"SELECT last_ordinal,(SELECT COUNT(*) FROM stock_entry) AS movements,"
                    +"(SELECT COUNT(*) FROM money_entry) AS payments,(SELECT COUNT(*) FROM money_entry m "
                    +"JOIN op_intent i ON i.request_key=m.request_key WHERE i.actor_id='manager.demo') AS manager_payments "
                    +"FROM commit_counter");
        }
    }
    private static String cell(GuiDriver g,String table,int row,int col) throws Exception {
        return g.edt(()->String.valueOf(((JTable)g.component(table)).getValueAt(row,col)));
    }

    public static void main(String[] args) {
        GuiDriver.launch(args,(g,stage)->{
            var before=ledger(g);
            g.log("Ledger on opening: "+before);

            g.login("manager.demo");
            g.click("language.zh");
            g.click("nav.recovery");
            int payments=g.table("recovery.results").getRowCount();
            g.check(payments==1,"Manager personal payment list has 1 posted row, got "+payments);
            String receipt=cell(g,"recovery.results",0,0);
            g.check(receipt.matches("SALE-[0-9]{8}-[0-9]{4,}") && "+3.00".equals(cell(g,"recovery.results",0,3)),
                    "Posted manager sale "+receipt+" for +3.00");
            g.row("recovery.results",0);
            g.check(g.read("recovery.evidence").contains("3.00"),"Selected manager sale opens its 3.00 collection");
            try(Connection c=Startup.connect(g.db,false)) {
                c.setReadOnly(true);
                var m=Sql.one(c,"SELECT m.amount_signed,i.actor_id,l.barcode FROM money_entry m "
                        +"JOIN op_intent i ON i.request_key=m.request_key JOIN doc_line l ON l.document_id=m.document_id "
                        +"WHERE m.document_id=?",g.sourceId(receipt));
                g.check("manager.demo".equals(m.get("ACTOR_ID")) && "3.00".equals(String.valueOf(m.get("AMOUNT_SIGNED")))
                        && "00183021".equals(m.get("BARCODE")),"Derby payment agrees with displayed row: "+m);
                g.check(Sql.balance(c,"00183021","S")==0,"Sparkling-water shelf balance remains zero");
            }
            g.shot("manager-payments");

            g.click("nav.history");
            g.tab("history.tabs",1);
            int guiCount=g.table("history.movements").getRowCount();
            g.check(guiCount==50,"Product movements first screen loads exactly 50 rows, got "+guiCount);
            List<Map<String,Object>> sqlRows;
            try(Connection c=Startup.connect(g.db,false)) {
                c.setReadOnly(true);
                sqlRows=Sql.rows(c,"SELECT s.stock_entry_id,l.document_id,l.barcode,s.position,s.quantity_delta "
                        +"FROM stock_entry s JOIN doc_line l ON l.line_id=s.source_line_id "
                        +"ORDER BY s.commit_ordinal DESC,s.event_key FETCH FIRST 50 ROWS ONLY");
            }
            g.check(sqlRows.size()==50,"Independent SQL returned 50 rows");
            boolean allMatch=true;
            for(int i=0;i<50;i++) {
                String guiDoc=cell(g,"history.movements",i,0);
                String guiBarcode=cell(g,"history.movements",i,2);
                String guiPos=cell(g,"history.movements",i,4);
                String guiDelta=cell(g,"history.movements",i,5);
                var r=sqlRows.get(i);
                String sqlDoc=g.visibleId(String.valueOf(r.get("DOCUMENT_ID")));
                String sqlBarcode=String.valueOf(r.get("BARCODE"));
                String sqlPos="W".equals(r.get("POSITION"))?"\u4ed3\u5e93":"\u8d27\u67b6";
                String sqlDelta=String.valueOf(r.get("QUANTITY_DELTA"));
                if(!guiDoc.equals(sqlDoc) || !guiBarcode.equals(sqlBarcode)
                        || !guiPos.equals(sqlPos) || !guiDelta.equals(sqlDelta)) {
                    g.log("MISMATCH row "+i+": GUI=["+guiDoc+","+guiBarcode+","+guiPos+","+guiDelta
                            +"] SQL=["+sqlDoc+","+sqlBarcode+","+sqlPos+","+sqlDelta+"]");
                    allMatch=false;
                }
            }
            g.check(allMatch,"All 50 GUI movement rows match independent SQL order (commit_ordinal DESC, event_key)");
            g.shot("manager-movements");

            g.type("history.barcode","00183021");
            g.click("history.trace");
            int filtered=g.table("history.movements").getRowCount();
            g.check(filtered==2,"Filtering 00183021 returns 2 rows, got "+filtered);
            int saleRow=-1;
            for(int row=0;row<filtered;row++) {
                if(receipt.equals(cell(g,"history.movements",row,0)))saleRow=row;
            }
            g.check(saleRow>=0,"Filtered movements include exact manager sale "+receipt);
            g.row("history.movements",saleRow);
            g.click("history.source");
            String detail=g.read("history.detail");
            g.check(detail.contains(receipt) && detail.contains("00183021") && detail.contains("3.00"),
                    "Opened source document matches exact receipt "+receipt+", barcode 00183021 and amount 3.00");

            g.click("history.back");
            g.type("history.barcode","99999999999999");
            g.click("history.trace");
            g.check(g.table("history.movements").getRowCount()==0,"Unknown barcode returns 0 rows");
            g.type("history.barcode","");
            g.click("history.trace");
            g.check(g.table("history.movements").getRowCount()==50,"Clearing barcode filter restores 50 rows");

            g.click("logout");
            g.login("clerk.a");
            g.click("nav.history");
            int clerkTabs=g.edt(()->((JTabbedPane)g.component("history.tabs")).getTabCount());
            g.check(clerkTabs==1,"Clerk sees only 1 History tab (no Product movements tab), got "+clerkTabs);

            g.click("logout");
            g.type("username","clerk.trial");
            g.type("password","DemoTrial26");
            g.click("login");
            g.click("nav.recovery");
            g.check(g.table("recovery.results").getRowCount()==0,"Trial clerk sees 0 rows in personal payments");
            g.click("nav.checkout");

            g.check(before.equals(ledger(g)),"All GUI queries remained read-only: "+before);
        });
    }
}
