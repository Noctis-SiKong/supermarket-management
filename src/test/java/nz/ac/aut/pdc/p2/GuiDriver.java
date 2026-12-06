package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.text.JTextComponent;

/** Runs the delivered Desktop.main in this JVM and drives actual enabled, showing Swing components. */
public final class GuiDriver {
    @FunctionalInterface public interface Route { void run(GuiDriver driver,String stage) throws Exception; }
    public Desktop ui;
    public final Path db,output;
    public String sourceId(String visible) { return ui.store().internalNumber(visible); }
    public String visibleId(String source) { return ui.number(source); }
    public final String stage;
    private int passedChecks;
    private GuiDriver(String[] args) {
        stage=args[0];db=Path.of(args[1]).toAbsolutePath().normalize();output=Path.of(args[2]).toAbsolutePath().normalize();
    }
    public static void launch(String[] args,Route route){
        if(args.length!=3)throw new IllegalArgumentException("STAGE DATABASE_DIRECTORY EVIDENCE_DIRECTORY");
        GuiDriver driver=new GuiDriver(args);
        int result=0;
        try{
            Files.createDirectories(driver.output);driver.log("Stage "+driver.stage+" | database "+driver.db+" | JVM "+ProcessHandle.current().pid());
            Desktop.main(new String[]{"--db",driver.db.toString()});
            long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(45);
            while(driver.ui==null && System.nanoTime()<until){
                driver.ui=driver.edt(()->{
                    for(Frame f:Frame.getFrames())if(f instanceof Desktop d && d.isShowing())return d;
                    return null;
                });
                if(driver.ui==null)Thread.sleep(50);
            }
            if(driver.ui==null)throw new IllegalStateException("Desktop did not open");
            route.run(driver,driver.stage);
            driver.log("GUI assertions passed: "+driver.passedChecks);
            driver.log("PASS "+driver.stage);
        }catch(Throwable failure){
            failure.printStackTrace();
            try{if(driver.ui!=null){
                String status=driver.edt(()->find(driver.ui,"status") instanceof JLabel label?label.getText():"");
                driver.log("FAIL "+failure+" | status "+status);driver.shot(driver.stage+"-failure");
            }}catch(Exception ignored){}
            result=1;
        }finally{
            if(driver.ui!=null){try{driver.edt(()->{driver.ui.dispatchEvent(new WindowEvent(driver.ui,WindowEvent.WINDOW_CLOSING));return null;});}
                catch(Exception shutdown){shutdown.printStackTrace();result=1;}}
        }
        System.exit(result);
    }
    public <T>T edt(Callable<T> op)throws Exception{
        if(SwingUtilities.isEventDispatchThread())return op.call();
        FutureTask<T> task=new FutureTask<>(op);
        SwingUtilities.invokeAndWait(task);
        try{return task.get();}catch(ExecutionException e){
            if(e.getCause() instanceof Exception x)throw x;if(e.getCause() instanceof Error x)throw x;throw e;
        }
    }
    static Component find(Component parent,String name) {
        if(name.equals(parent.getName())&&parent.isShowing())return parent;
        if(parent instanceof Container group)for(Component child:group.getComponents()){
            Component hit=find(child,name);if(hit!=null)return hit;
        }return null;
    }
    public Component component(String id){
        Component c=find(ui,id);
        if(c==null)throw new AssertionError("Control not visible · "+id+" · "+ui.getTitle());
        return c;
    }
    public void type(String id,String value)throws Exception{
        edt(()->{JTextComponent c=(JTextComponent)component(id);if(!c.isEnabled()||!c.isEditable())throw new AssertionError("Field disabled "+id);c.setText(value);return null;});
    }
    public String read(String id)throws Exception{
        return edt(()->{
            Component c=component(id);
            if(c instanceof JTextComponent t)return t.getText();if(c instanceof JLabel l)return l.getText();
            if(c instanceof AbstractButton b)return b.getText();return c.toString();
        });
    }
    public void click(String id)throws Exception{
        edt(()->{
            if(id.startsWith("nav.") && find(ui,id)==null && find(ui,"nav.modules") instanceof JComboBox<?> modules){
                String module=id.substring(4);
                for(int i=0;i<modules.getItemCount();i++)if(module.equals(modules.getItemAt(i))){
                    modules.setSelectedIndex(i);return null;
                }
            }
            AbstractButton b=(AbstractButton)component(id.equals("language")?(ui.isChinese()?"language.en":"language.zh"):id);if(!b.isEnabled())throw new AssertionError("Disabled · "+id+" · "+read("status"));
            b.doClick(0);return null;});
    }
    public void confirm(String id)throws Exception{
        edt(()->{
            javax.swing.Timer t=new javax.swing.Timer(30,null);
            t.addActionListener(e->{
                for(Window w:Window.getWindows())if(w instanceof JDialog && w.isShowing()){
                    JButton accept=id.equals("receipt.cancelEdit")?buttonText(w,"Discard changes","放弃修改")
                            :buttonText(w,"Continue","继续");
                    if(accept!=null){t.stop();accept.doClick(0);return;}
                }
            });t.start();try{click(id);}finally{t.stop();}return null;
        });
    }
    private static JButton buttonText(Container parent,String a,String b){
        for(Component c:parent.getComponents()){
            if(c instanceof JButton btn && (a.equals(btn.getText())||b.equals(btn.getText())))return btn;
            if(c instanceof Container child){JButton hit=buttonText(child,a,b);if(hit!=null)return hit;}
        }return null;
    }
    public JTable table(String id)throws Exception {return edt(()->(JTable)component(id));}
    public void row(String id,int row)throws Exception{edt(()->{table(id).setRowSelectionInterval(row,row);return null;});}
    public void combo(String id,Object value)throws Exception{edt(()->{((JComboBox<?>)component(id)).setSelectedItem(value);return null;});}
    public void tab(String id,int index)throws Exception{edt(()->{((JTabbedPane)component(id)).setSelectedIndex(index);return null;});}
    public void login(String account)throws Exception{
        String pw=switch(account){case "clerk.a"->"DemoClerkA26";case "clerk.b"->"DemoClerkB26";case "admin.demo"->"DemoAdmin26";case "manager.demo"->"DemoManager26";default->throw new IllegalArgumentException(account);};
        type("username",account);type("password",pw);click("login");check(read("identity").contains(account),"Signed in as "+account);
    }
    public JFrame openReceiptOriginal()throws Exception{
        edt(()->{var open=(JButton)component("receipt.viewImage");SwingUtilities.invokeLater(open::doClick);return null;});
        return awaitReceiptOriginal();
    }
    JFrame awaitReceiptOriginal()throws Exception{
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(6);
        do {
            JFrame dialog=edt(()->{
                for(Window w:Window.getWindows())if(w instanceof ReceiptImageViewer viewer && viewer.isShowing())return viewer;
                return null;
            });
            if(dialog!=null)return dialog;
            Thread.sleep(25);
        }while(System.nanoTime()<until);
        throw new AssertionError("The original image did not open");
    }
    public void shot(String name)throws Exception{
        BufferedImage image=edt(()->{
            ui.validate();BufferedImage result=new BufferedImage(ui.getWidth(),ui.getHeight(),BufferedImage.TYPE_INT_RGB);
            Graphics2D g=result.createGraphics();try{
                g.setColor(ui.getBackground());g.fillRect(0,0,result.getWidth(),result.getHeight());
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);ui.paint(g);}finally{g.dispose();}return result;
        });
        ImageIO.write(image,"png",output.resolve(name+".png").toFile());
        edt(()->{audit(ui);return null;});
        DesktopScreenRecord.record(this,name+".png");
        log("  Checked visible labels and rendered table/combo values in "+name+".png");
    }
    private static void checkText(String value) {
        if(Desktop.technical(value))throw new AssertionError("Technical text visible in desktop: "+value);
    }
    private static void rendered(Component c){
        if(c instanceof JLabel label)checkText(label.getText());
        if(c instanceof AbstractButton button)checkText(button.getText());
        if(c instanceof JTextComponent field)checkText(field.getText());
    }
    @SuppressWarnings({"rawtypes","unchecked"})
    private static void audit(Component c) {
        if(!c.isShowing())return;
        rendered(c);
        if(c instanceof AbstractButton b && java.util.Set.of("language.en","language.zh","sale.add","sale.find","sale.confirm").contains(b.getName()==null?"":b.getName())){
            Insets in=b.getInsets();
            int available=b.getWidth()-in.left-in.right;
            if(b.getFontMetrics(b.getFont()).stringWidth(b.getText())>available+1)
                throw new AssertionError("Clipped button: "+b.getText()+" at "+b.getWidth()+" px");
        }
        if(c instanceof JTable table){
            for(int col=0;col<table.getColumnCount();col++){
                checkText(String.valueOf(table.getColumnModel().getColumn(col).getHeaderValue()));
                for(int row=0;row<table.getRowCount();row++)
                    rendered(table.prepareRenderer(table.getCellRenderer(row,col),row,col));
            }
        }else if(c instanceof JComboBox combo && combo.getRenderer()!=null){
            rendered(combo.getRenderer().getListCellRendererComponent(new JList<>(),combo.getSelectedItem(),-1,false,false));
        }else if(c instanceof JTabbedPane tabs){
            for(int i=0;i<tabs.getTabCount();i++)checkText(tabs.getTitleAt(i));
        }
        if(c instanceof Container panel)for(Component child:panel.getComponents())audit(child);
    }
    public void log(String s)throws IOException{
        System.out.println(s);
        Files.writeString(output.resolve(stage+".log"),s+System.lineSeparator(),StandardCharsets.UTF_8,StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    }
    public void check(boolean condition,String message)throws IOException{if(!condition)throw new AssertionError(message);passedChecks++;log("  "+message);}
}
