package nz.ac.aut.pdc.p2;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import javax.swing.*;
import nz.ac.aut.pdc.supermarket.promotion.Promotion;

/** Checks unposted form transitions against a second Derby connection, then opens both saved offers. */
public final class PromotionDraftProbe {
    private static final String PERCENT="DESK-PERCENT", REDUCTION="DESK-REDUCTION";
    private final GuiDriver g;

    private PromotionDraftProbe(GuiDriver driver) { g=driver; }

    public static void main(String[] args) {
        GuiDriver.launch(args,(g,stage)->new PromotionDraftProbe(g).run(stage));
    }

    private List<?> ledger() throws Exception {
        try(Connection db=DriverManager.getConnection("jdbc:derby:"+g.db)) {
            return List.of(Sql.rows(db,"select * from promotion order by promotion_id"),
                    Sql.rows(db,"select * from promotion_scope order by promotion_id,barcode"),
                    Sql.count(db,"select last_ordinal from commit_counter"));
        }
    }

    private void run(String stage) throws Exception {
        g.login("manager.demo");
        g.click("nav.offers");
        if(stage.endsWith("-reopen")) {
            g.check(g.table("offer.list").getRowCount()==2,"Two independently saved promotions in the list");
            for(String code:List.of(PERCENT,REDUCTION)) {
                g.click("offer.new");
                g.type("offer.id",code);
                g.click("offer.load");
                String content=g.read(code.equals(PERCENT)?"offer.percent":"offer.reduction");
                g.check(g.read("offer.id").equals(code)&&new java.math.BigDecimal(content).intValueExact()==
                        (code.equals(PERCENT)?90:3),"Reopened "+code+" with saved parameter "+content);
                g.shot("reopened-"+code);
            }
            g.log("Independent Derby read after restart "+ledger());
            return;
        }
        var empty=ledger();
        for(int i=0;i<2;i++){
            g.click("offer.new");
            g.check(g.read("offer.editorState").contains("Unsaved")&&g.read("offer.firstStep").contains("code"),
                    "New action gives a local unsaved state and the first field");
            g.check(empty.equals(ledger()),"New action leaves all configurations, scopes and ordinal intact");
        }
        g.shot("blank-new-offer");
        g.type("offer.id",PERCENT);g.type("offer.scope","82000001");
        choose("offer.new","Keep editing","new-keep");
        g.check(PERCENT.equals(g.read("offer.id"))&&empty.equals(ledger()),"Keep editing retains the draft");
        choose("offer.new","Discard changes","new-discard");
        g.check(g.read("offer.id").isEmpty()&&empty.equals(ledger()),"Explicit discard returns to a clean new form");
        g.type("offer.id","NOT-SAVED");g.confirm("offer.cancel");
        g.check(g.read("offer.id").isEmpty()&&empty.equals(ledger()),"Cancelling a new draft does not post");
        g.click("offer.new");g.type("offer.id",PERCENT);g.type("offer.scope","82000001");g.click("offer.save");
        var percent=ledger();
        g.check(!empty.equals(percent)&&g.table("offer.list").getRowCount()==1,"Only the explicit save added the percentage offer");
        g.shot("saved-percentage");
        g.type("offer.percent","85");
        choose("offer.new","Keep editing","existing-keep");
        g.check(g.read("offer.percent").equals("85")&&percent.equals(ledger()),"Unsaved edit to saved offer retained");
        choose("offer.new","Discard changes","existing-discard");
        g.check(g.read("offer.id").isEmpty()&&percent.equals(ledger()),"Starting a new draft left the existing offer intact");
        g.row("offer.list",0);g.click("offer.new");
        g.check(g.read("offer.id").isEmpty()&&percent.equals(ledger()),"New from a selected saved offer identifies a separate draft");
        g.type("offer.id",REDUCTION);g.combo("offer.kind",Promotion.Kind.REDUCTION);
        g.type("offer.threshold","10");g.type("offer.reduction","3");g.type("offer.scope","82000002");
        g.shot("new-spend-and-save");g.click("offer.save");
        g.check(g.table("offer.list").getRowCount()==2,"Spend-and-save added exactly one more offer");
        g.log("Initial "+empty+" | after percentage "+percent+" | after spend-and-save "+ledger());
    }

    private void choose(String action,String caption,String shot) throws Exception {
        var error=new AtomicReference<Throwable>();
        var chosen=new AtomicReference<Boolean>(false);
        g.edt(()->{
            Timer timer=new Timer(40,null);
            timer.addActionListener(event->{
                for(Window w:Window.getWindows()) if(w instanceof JDialog dialog && dialog.isShowing()){
                    timer.stop();
                    try{
                        JButton button=button(dialog,caption);
                        if(button==null)throw new AssertionError("Missing dialog choice "+caption);
                        var image=new BufferedImage(dialog.getWidth(),dialog.getHeight(),BufferedImage.TYPE_INT_RGB);
                        Graphics graphics=image.getGraphics();try{dialog.paint(graphics);}finally{graphics.dispose();}
                        ImageIO.write(image,"png",g.output.resolve(shot+".png").toFile());
                        g.log("Dialog screenshot "+shot+".png | manager.demo | English | "+dialog.getSize()+" | "+caption);
                        chosen.set(true);button.doClick(0);
                    }catch(Throwable failure){error.set(failure);dialog.dispose();}
                }
            });
            timer.start();try{g.click(action);}finally{timer.stop();}
            return null;
        });
        if(error.get()!=null)throw new AssertionError("Dialog failed",error.get());
        g.check(chosen.get(),"Explicit choice "+caption);
    }

    private static JButton button(Container container,String text) {
        for(Component item:container.getComponents()){
            if(item instanceof JButton b && text.equals(b.getText()))return b;
            if(item instanceof Container inner){JButton found=button(inner,text);if(found!=null)return found;}
        }
        return null;
    }
}
