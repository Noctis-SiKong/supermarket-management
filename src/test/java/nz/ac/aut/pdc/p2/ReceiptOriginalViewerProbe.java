package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Check navigation, image pixels and zoom in the single viewer opened by the real receipt form. */
final class ReceiptOriginalViewerProbe {
    static void englishControls(GuiDriver g,ReceiptEvidenceSample selected,String window) throws Exception {
        JFrame dialog=g.openReceiptOriginal();
        var actual=new ReceiptPicturesWindow(g,dialog,window+"-en");
        try{
            g.check(g.edt(()->actual.button("previous").getText().equals("Previous")
                    &&actual.button("next").getText().equals("Next")&&actual.button("fit").getText().equals("Fit to window")
                    &&actual.button("larger").getText().equals("Zoom in")&&actual.button("smaller").getText().equals("Zoom out")),
                    "English image navigation and zoom actions");
            actual.state(1,selected);
            actual.capture("fit");
            actual.click("actual");
            actual.capture("100");
            actual.key(KeyEvent.VK_ESCAPE);
            g.check(!g.edt(dialog::isShowing),"Escape closed the original viewer");
        }finally{g.edt(()->{dialog.dispose();return null;});}
    }

    static void check(GuiDriver g,List<ReceiptEvidenceSample> samples,String window) throws Exception {
        JFrame dialog=g.openReceiptOriginal();
        try {
            g.check(dialog.isResizable(),"Original window can be resized");
            ReceiptPicturesWindow test=new ReceiptPicturesWindow(g,dialog,window);
            test.state(1,samples.get(1));
            test.capture("page-2");
            test.zoomAndRead(samples.get(1),1);

            test.click("previous");test.state(0,samples.get(0));test.capture("page-1");
            test.zoomAndRead(samples.get(0),0);
            test.key(KeyEvent.VK_LEFT);test.state(0,samples.get(0));
            test.key(KeyEvent.VK_RIGHT);test.state(1,samples.get(1));
            test.click("next");test.state(2,samples.get(2));test.capture("page-3");
            test.zoomAndRead(samples.get(2),2);
            test.key(KeyEvent.VK_RIGHT);test.state(2,samples.get(2));
            test.key(KeyEvent.VK_LEFT);test.state(1,samples.get(1));test.capture("back-to-2");
            g.check(g.edt(()->dialog.isShowing()),"One viewer completed 2 > 1 > 2 > 3 > 2");
            g.edt(()->{dialog.dispatchEvent(new WindowEvent(dialog,WindowEvent.WINDOW_CLOSING));return null;});
            g.check(!g.edt(dialog::isShowing),"Title-bar close event closed the original viewer");
        } finally {g.edt(()->{dialog.dispose();return null;});}
    }

    private record ReceiptPicturesWindow(GuiDriver g,JFrame dialog,String window) {
        private ReceiptImageViewer.ImageCanvas canvas() {
            return (ReceiptImageViewer.ImageCanvas)GuiDriver.find(dialog,"receipt.originalView");
        }
        private JScrollPane scroll(){return (JScrollPane)GuiDriver.find(dialog,"receipt.originalScroll");}
        private JButton button(String name){return (JButton)GuiDriver.find(dialog,"receipt.original."+name);}
        private String scale(){return ((JLabel)GuiDriver.find(dialog,"receipt.originalScale")).getText();}
        private void key(int key)throws Exception{
            g.edt(()->{dialog.toFront();button("fit").requestFocusInWindow();return null;});
            Robot keys=new Robot(dialog.getGraphicsConfiguration().getDevice());
            keys.waitForIdle();keys.keyPress(key);keys.keyRelease(key);keys.waitForIdle();
            g.edt(()->null);
        }
        private void click(String name)throws Exception{
            g.edt(()->{
                JButton b=button(name);
                if(b==null||!b.isEnabled())throw new AssertionError("Viewer action unavailable: "+name);
                b.doClick(0);dialog.validate();return null;
            });
            g.edt(()->null);
        }

        private void state(int index,ReceiptEvidenceSample sample) throws Exception {
            boolean matches=g.edt(()->{
                var label=(JLabel)GuiDriver.find(dialog,"receipt.originalPage");
                return dialog.isShowing() && label.getText().equals((index+1)+" / 3")
                        && button("previous").isEnabled()==(index>0) && button("next").isEnabled()==(index<2);
            });
            g.check(matches,"Current image "+(index+1)+" / 3 and correct enabled directions");
            fit(sample);
        }

        private void fit(ReceiptEvidenceSample sample)throws Exception {
            g.edt(()->{
                var image=canvas();
                Rectangle box=image.imageBounds(),visible=image.getVisibleRect();
                g.check((scale().contains("适应")||scale().contains("Fit"))&&visible.contains(box),
                        sample.title()+" fits completely at "+scale()+" in "+visible+" fitted="+box);
                sample.checkCorners(paint(image),box);
                return null;
            });
        }

        private void zoomAndRead(ReceiptEvidenceSample sample,int index)throws Exception {
            Rectangle restored=g.edt(dialog::getBounds);
            Dimension fitSize=g.edt(()->canvas().getPreferredSize());
            click("larger");
            Dimension enlarged=g.edt(()->canvas().getPreferredSize());
            g.check(enlarged.width>fitSize.width && enlarged.height>fitSize.height && restored.equals(g.edt(dialog::getBounds)),
                    "Zoom in changes image scale inside the same window: "+fitSize+" > "+enlarged);
            capture("zoom-"+(index+1));
            click("smaller");
            g.check(g.edt(()->canvas().getPreferredSize().width<enlarged.width),"Zoom out reduces the page");
            windowState(Frame.MAXIMIZED_BOTH,restored);
            Rectangle max=g.edt(dialog::getBounds);
            g.check(max.width>=restored.width&&max.height>=restored.height&&!max.equals(restored),"Maximized "+max);
            windowState(Frame.NORMAL,restored);
            g.check(restored.equals(g.edt(dialog::getBounds)),"Restored prior window "+restored);
            g.edt(()->{dialog.setSize(restored.width-55,restored.height-38);dialog.validate();return null;});
            click("fit");fit(sample);
            capture("fit-"+(index+1));
            click("actual");
            g.edt(()->{
                var view=canvas();
                Rectangle box=view.imageBounds();
                Dimension size=new Dimension(sample.width(),sample.height());
                if(!scroll().getViewport().getView().equals(view)||!box.getSize().equals(size)||!scale().equals("100%"))
                    throw new AssertionError("Incorrect original pixel dimensions "+box+" / "+size+" at "+scale());
                BufferedImage inspected=new BufferedImage(size.width,size.height,BufferedImage.TYPE_INT_RGB);
                Graphics2D pen=inspected.createGraphics();
                try{
                    pen.translate(-box.x,-box.y);
                    for(int x:List.of(box.x,box.x+box.width-1))for(int y:List.of(box.y,box.y+box.height-1)){
                        Rectangle edge=new Rectangle(x,y,1,1);
                        view.scrollRectToVisible(edge);
                        Rectangle visible=view.getVisibleRect();
                        if(!visible.contains(edge))throw new AssertionError("Image corner "+edge+" outside "+visible);
                        pen.setClip(visible);view.paint(pen);
                    }
                }finally{pen.dispose();}
                sample.checkCorners(inspected,new Rectangle(size));
                g.check(true,sample.title()+" at 100%, all four source corners reached and checked, pixels="+size);
                return null;
            });
            capture("actual-"+(index+1));
            g.edt(()->{dialog.setBounds(restored);dialog.validate();return null;});
        }

        private void windowState(int state,Rectangle restored)throws Exception{
            g.edt(()->{dialog.setExtendedState(state);return null;});
            long limit=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
            do{
                if(g.edt(()->dialog.getExtendedState()==state
                        && (state==Frame.NORMAL)==restored.equals(dialog.getBounds())))return;
                Thread.sleep(25);
            }while(System.nanoTime()<limit);
            throw new AssertionError("Native viewer state "+state+" bounds "+g.edt(dialog::getBounds));
        }

        private void capture(String name)throws Exception {
            BufferedImage image=g.edt(()->paint(dialog));
            ImageIO.write(image,"png",g.output.resolve("receipt-viewer-"+window+"-"+name+".png").toFile());
        }
        private static BufferedImage paint(Component component){
            var image=new BufferedImage(component.getWidth(),component.getHeight(),BufferedImage.TYPE_INT_RGB);
            Graphics2D pen=image.createGraphics();
            try{component.paint(pen);}finally{pen.dispose();}
            return image;
        }
    }
}
