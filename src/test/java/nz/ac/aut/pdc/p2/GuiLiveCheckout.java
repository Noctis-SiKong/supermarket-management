package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.sql.Connection;
import java.util.List;
import javax.swing.*;

/** Each stage owns a new file store. A second live session changes the stock while the cashier stays in Checkout. */
public final class GuiLiveCheckout {
    private static final String CODE="00073451", CUP="82000004";
    private record Book(long stock,long money,long sales,long receipts,long d2,long w,long s,long held){}
    public static void main(String[] args) {GuiDriver.launch(args,GuiLiveCheckout::exercise);}
    private static Book book(GuiDriver d,String code,String label)throws Exception {
        try(var c=Startup.connect(d.db,false)){
            c.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);c.setAutoCommit(false);
            try {
                var result=new Book(Sql.count(c,"select count(*) from stock_entry"),Sql.count(c,"select count(*) from money_entry"),
                        Sql.count(c,"select count(*) from sale"),Sql.count(c,"select count(*) from op_result"),
                        Sql.count(c,"select last_ordinal from commit_counter"),Sql.balance(c,code,"W"),Sql.balance(c,code,"S"),
                        Sql.count(c,"select coalesce(sum(units),0) from aftersale_counter_stock where barcode=?",code));
                d.log(label+" | barcode="+code+" | "+result+" | clerk.a sale requests="+Sql.rows(c,
                        "select i.target_id,i.request_key,r.commit_ordinal,m.amount_signed from op_intent i left join op_result r on r.request_key=i.request_key "+
                        "left join money_entry m on m.request_key=i.request_key where i.kind='SALE_CONFIRM' and i.actor_id='clerk.a'"));
                c.commit();return result;
            }catch(Exception e){c.rollback();throw e;}
        }
    }
    private static void newProduct(Inventory inventory, Store.Session manager) {
        inventory.saveProduct(manager,Store.key(),new Inventory.ProductEdit(CODE,"Juniper notebook","piece",new BigDecimal("3.50"),
                null,0,"Juniper notebook","piece","杜松笔记本","本"));
    }
    private static void otherSale(Store other,Store.Session b,String code,int count) {
        var sales=new Sales(other);var basket=List.of(new Sales.Item(other.number("SL"),code,count));
        sales.confirm(b,other.number("SALE"),basket,sales.quote(b,basket),true,Store.key());
    }
    private static void locate(GuiDriver d,String term,String barcode,long available,boolean instant)throws Exception {
        d.edt(()->{d.ui.toFront();d.component("sale.search").requestFocusInWindow();return null;});
        var robot=new Robot();robot.waitForIdle();
        d.type("sale.search",term);
        if(instant) {
            String choice=d.edt(()->{
                for(var window:Window.getWindows())if(window.isShowing() && GuiDriver.find(window,"sale.suggestions") instanceof JList<?> list){
                    var p=(Inventory.Product)list.getModel().getElementAt(0);
                    if(!p.barcode().equals(barcode))throw new AssertionError("Unexpected suggestion "+p);
                    @SuppressWarnings("unchecked") var typed=(JList<Inventory.Product>)list;
                    return ((JLabel)typed.getCellRenderer().getListCellRendererComponent(typed,p,0,false,false)).getText();
                }
                throw new AssertionError("Suggestion list did not open");
            });
            d.check(choice.contains(barcode) && (choice.contains("Available "+available)||choice.contains("On shelf "+available)),
                    "Instant list: "+choice);
            robot.keyPress(KeyEvent.VK_ENTER);robot.keyRelease(KeyEvent.VK_ENTER);robot.waitForIdle();
        }else d.click("sale.find");
        String shown=d.read("sale.stock");
        d.check(d.edt(()->((JComboBox<?>)d.component("sale.product")).getSelectedItem() instanceof Inventory.Product product
                        && barcode.equals(product.barcode())),"Selected "+barcode+" on the original checkout page");
        d.check(shown.contains("Available "+available)||shown.contains("On shelf (S)  "+available),"Selected stock: "+shown);
    }
    private static void exercise(GuiDriver d,String stage)throws Exception{
        try(var other=Store.open(d.db)){
            var mgr=other.login("manager.demo","DemoManager26");var b=other.login("clerk.b","DemoClerkB26");
            var inv=new Inventory(other);
            boolean held=stage.equals("checkout-held"),fresh=stage.equals("checkout-new");
            String code=held?CUP:CODE;
            if(!held && !fresh){
                newProduct(inv,mgr);
                boolean initialShelf=stage.equals("checkout-sold-out")||stage.equals("checkout-stale-preview");
                inv.opening(mgr,Store.key(),other.number("OPEN"),new Inventory.StockForm(code,initialShelf?"S":"W",initialShelf?1:3,"Counter test opening"));
            }
            if(held)otherSale(other,b,CUP,2);
            d.login("clerk.a");d.click("nav.checkout");
            if(held){
                locate(d,code,code,1,false);
                var after=new AfterSale(other);String id=other.number("AS");
                after.readOriginal(b,id,"SL-DEMO-01",List.of(),Store.key());
                var form=new AfterSale.Input(List.of(new AfterSale.Surrender("IN-HOLD","SL-DEMO-01","EXCHANGE",1,false,false,"Sealed cup","Return bin")),
                        List.of(new AfterSale.Outgoing("OUT-HOLD",CUP,1,null)));
                String pay=Store.key();AfterSaleFixture.counter(after,b,mgr,id,1,form,pay);
                d.log("Clerk B approved exchange target="+id+" original=SL-DEMO-01 approved version=2, payment key="+pay);
                var before=book(d,code,"Claim established");d.check(before.s==1 && before.held==1,"Physical shelf 1 held 1");
                locate(d,code,code,0,true);d.type("sale.qty","1");
                d.check(!d.edt(()->d.component("sale.confirm").isEnabled()),"Held unit cannot be quoted or sold");
                d.shot("checkout-physical-one-available-zero");d.check(book(d,code,"After cashier attempt").equals(before),"No effect");return;
            }
            if(fresh){
                d.type("sale.search",code);
                d.check(d.edt(()->((JComboBox<?>)d.component("sale.product")).getItemCount()==0),"Initial search empty");
                newProduct(inv,mgr);inv.opening(mgr,Store.key(),other.number("OPEN"),new Inventory.StockForm(code,"W",3,"New item opening"));
            }else if(stage.equals("checkout-sold-out")||stage.equals("checkout-stale-preview")){
                locate(d,code,code,1,false);
                if(stage.equals("checkout-stale-preview")){d.type("sale.qty","1");d.check(d.read("sale.amount").contains("3.50"),"A sees quote 3.50");}
                otherSale(other,b,code,1);var before=book(d,code,"B sold last unit");
                if(stage.equals("checkout-sold-out")){
                    locate(d,code,code,0,true);locate(d,code,code,0,false);d.type("sale.qty","1");
                    d.check(!d.edt(()->d.component("sale.confirm").isEnabled()),"A cannot quote the sold-out unit");
                }else {d.click("sale.confirm");d.check(d.read("status").contains("Shelf shortage"),"A clicked old confirmation; feedback="+d.read("status"));}
                d.shot(stage);d.check(book(d,code,"After cashier's lookup or rejection").equals(before),"Sale, shelf, money and posted ordinal unchanged");return;
            }else locate(d,code,code,0,false);
            inv.confirmTransfer(mgr,Store.key(),other.number("TR"),new Inventory.StockForm(code,"W",3));
            var before=book(d,code,"External stocking complete");d.check(before.w==0 && before.s==3,"3 units shelved");
            locate(d,code,code,3,true);locate(d,fresh?"Juniper notebook":code,code,3,false);
            if(fresh){locate(d,"杜松笔记本",code,3,true);locate(d,code,code,3,false);}
            d.type("sale.qty","1");d.check(d.read("sale.amount").contains("3.50"),"A can quote one for 3.50");d.shot(stage);
            d.check(book(d,code,"After search and quote").equals(before),"Browsing and quote have zero effects");
            if(stage.equals("checkout-settle")){
                d.click("sale.confirm");var end=book(d,code,"After actual collection");
                d.check(end.s==2 && end.stock==before.stock+1 && end.money==before.money+1 && end.sales==before.sales+1
                        && end.receipts==before.receipts+1 && end.d2==before.d2+1,"Single new sale, money receipt and shelf decrement");
                try(var c=Startup.connect(d.db,false)){
                    d.check(Sql.count(c,"select count(*) from money_entry m join document d on d.document_id=m.document_id where d.created_by='clerk.a' and amount_signed=3.50")==1,"One signed +3.50");
                }
                d.shot("checkout-settled");
            }
        }
    }
}
