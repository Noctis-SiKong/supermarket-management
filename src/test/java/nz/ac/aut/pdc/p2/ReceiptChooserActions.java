package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Drives the chooser actually opened by the receipt button, including the Swing file list. */
final class ReceiptChooserActions implements AutoCloseable {
    private final GuiDriver g;
    private final JDialog dialog;
    final JFileChooser chooser;

    ReceiptChooserActions(GuiDriver g,String button) throws Exception {
        this.g=g;
        g.edt(()->{JButton action=(JButton)g.component(button);SwingUtilities.invokeLater(action::doClick);return null;});
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        JDialog window;
        do {
            window=g.edt(()->{
                for(Window w:Window.getWindows())if(w instanceof JDialog d&&d.isShowing()&&chooser(d)!=null)return d;
                return null;
            });
            if(window==null)Thread.sleep(25);
        }while(window==null && System.nanoTime()<until);
        if(window==null)throw new AssertionError("Receipt file chooser did not appear");
        dialog=window;chooser=g.edt(()->chooser(dialog));
    }

    private static JFileChooser chooser(Container parent){
        for(Component c:parent.getComponents()){
            if(c instanceof JFileChooser fc)return fc;
            if(c instanceof Container child){JFileChooser fc=chooser(child);if(fc!=null)return fc;}
        }
        return null;
    }

    void shot(String name)throws Exception{
        g.edt(()->{dialog.setSize(780,560);dialog.validate();return null;});
        dialogShot(g,dialog,name);
        g.log("  Displayed chooser current directory "+chooser.getCurrentDirectory()+", UI "+chooser.getUI().getClass().getName());
    }

    void checkLocale(boolean chinese)throws Exception{
        java.util.List<String> visible=new java.util.ArrayList<>();
        g.edt(()->{labels(chooser,visible);return null;});
        for(String expected:chinese?new String[]{"查找","文件名","文件类型","取消"}
                :new String[]{"look in","file name","files of type","cancel"}){
            g.check(visible.stream().anyMatch(text->text.toLowerCase(java.util.Locale.ROOT).startsWith(expected)),
                    "File chooser's own controls include "+expected+" in the selected language");
        }
    }

    private static void labels(Container parent,java.util.List<String> text){
        for(Component c:parent.getComponents()){
            if(c instanceof JLabel l&&l.isShowing()&&l.getText()!=null)text.add(l.getText());
            if(c instanceof AbstractButton b&&b.isShowing()&&b.getText()!=null)text.add(b.getText());
            if(c instanceof Container child)labels(child,text);
        }
    }
    static void dialogShot(GuiDriver g,Window dialog,String name)throws Exception{
        BufferedImage image=g.edt(()->{
            dialog.validate();
            var result=new BufferedImage(dialog.getWidth(),dialog.getHeight(),BufferedImage.TYPE_INT_RGB);
            Graphics2D pen=result.createGraphics();try{dialog.paint(pen);}finally{pen.dispose();}
            return result;
        });
        ImageIO.write(image,"png",g.output.resolve(name+".png").toFile());
        String title=dialog instanceof Frame frame?frame.getTitle():((Dialog)dialog).getTitle();
        g.log("  Displayed window ["+title+"] "+name+".png at "+image.getWidth()+" x "+image.getHeight());
    }

    void locations(String id)throws Exception{
        g.edt(()->{
            JButton button=(JButton)GuiDriver.find(dialog,id);button.doClick(0);
            var path=MenuSelectionManager.defaultManager().getSelectedPath();
            var menu=(JPopupMenu)path[path.length-1];
            g.check(menu.getComponentCount()>0,id+" exposes actual system locations");
            for(Component c:menu.getComponents()){
                var item=(JMenuItem)c;String label=item.getText();
                int available=item.getWidth()-item.getInsets().left-item.getInsets().right;
                g.check(item.getFontMetrics(item.getFont()).stringWidth(label)<=available&&new File(item.getToolTipText()).isDirectory(),
                        "Readable menu location ["+label+"] at "+item.getSize());
            }
            MenuSelectionManager.defaultManager().clearSelectedPath();return null;
        });
    }

    void paste(Path target)throws Exception{
        g.edt(()->{
            var path=(JTextField)GuiDriver.find(dialog,"receipt.file.path");
            path.getToolkit().getSystemClipboard().setContents(new StringSelection(target.toAbsolutePath().toString()),null);
            path.selectAll();path.paste();
            g.check(path.getText().equals(target.toAbsolutePath().toString()),"Pasted complete file or folder path "+path.getText());
            ((JButton)GuiDriver.find(dialog,"receipt.file.go")).doClick(0);return null;
        });
    }

    void doubleClick(Path target)throws Exception{
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        while(System.nanoTime()<until){
            boolean clicked=g.edt(()->{
                JList<?> list=files(chooser,target.toFile());
                if(list==null)return false;
                int index=0;
                while(!target.toFile().equals(list.getModel().getElementAt(index)))index++;
                list.ensureIndexIsVisible(index);
                Rectangle cell=list.getCellBounds(index,index);
                Point p=new Point(cell.x+Math.min(12,cell.width/2),cell.y+cell.height/2);
                for(int count=1;count<=2;count++){
                    for(int event:new int[]{MouseEvent.MOUSE_PRESSED,MouseEvent.MOUSE_RELEASED,MouseEvent.MOUSE_CLICKED})
                        list.dispatchEvent(new MouseEvent(list,event,System.currentTimeMillis(),0,p.x,p.y,count,false,MouseEvent.BUTTON1));
                }
                g.log("  Double-clicked "+target.getFileName()+" in the visible chooser file list at "+p);
                return true;
            });
            if(clicked)return;
            Thread.sleep(25);
        }
        throw new AssertionError("No file-list row for "+target+" in "+chooser.getCurrentDirectory());
    }

    private static JList<?> files(Container parent,File target){
        for(Component c:parent.getComponents()){
            if(c instanceof JList<?> list&&list.isShowing())
                for(int i=0;i<list.getModel().getSize();i++)if(target.equals(list.getModel().getElementAt(i)))return list;
            if(c instanceof Container child){JList<?> found=files(child,target);if(found!=null)return found;}
        }
        return null;
    }
    void cancel()throws Exception{g.edt(()->{chooser.cancelSelection();return null;});}
    @Override public void close()throws Exception{g.edt(()->{if(dialog.isShowing())chooser.cancelSelection();return null;});}
}
