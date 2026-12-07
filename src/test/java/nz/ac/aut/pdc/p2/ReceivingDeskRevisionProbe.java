package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.plaf.basic.ComboPopup;

/** The selected receipt, file dialog and unsaved recount all use the delivered desktop entry points. */
public final class ReceivingDeskRevisionProbe {
    public static void main(String[] args){
        if(args[0].equals("receipt-file-correction-reopen")){CorrectionEditProbe.main(args);return;}
        GuiDriver.launch(args,(g,stage)->{
            if(stage.equals("receipt-file-correction"))correction(g);
            else if(stage.equals("receipt-desk-before")||stage.equals("receipt-desk-states"))desk(g,stage.endsWith("before"));
            else throw new IllegalArgumentException(stage);
        });
    }

    private static void window(GuiDriver g,int width,int height)throws Exception {
        g.edt(()->{g.ui.setSize(width,height);g.ui.validate();return null;});g.edt(()->null);
    }
    private static Map<String,Object> facts(GuiDriver g)throws Exception{
        try(var c=DriverManager.getConnection("jdbc:derby:"+g.db)){
            return Sql.one(c,"SELECT last_ordinal AS d2,(SELECT COUNT(*) FROM document) AS documents,"
                    +"(SELECT COUNT(*) FROM attachment) AS images,(SELECT COUNT(*) FROM stock_entry) AS movements,"
                    +"(SELECT COUNT(*) FROM money_entry) AS payments FROM commit_counter");
        }
    }
    private static ReceiptPage page(GuiDriver g)throws Exception{
        return g.edt(()->(ReceiptPage)SwingUtilities.getAncestorOfClass(ReceiptPage.class,g.component("receipt.documents")));
    }
    private static void desk(GuiDriver g,boolean before)throws Exception {
        g.click("language.zh");g.login("manager.demo");g.click("nav.inventory");
        window(g,1160,780);
        var page=page(g);var initial=facts(g);
        g.log("Receipt chooser on entry: visible number ["+g.read("receipt.id")+"] state ["+g.read("receipt.state")+"] before="+before+" JDBC "+initial);
        g.shot("empty-receipt-wide-zh");
        for(boolean zh:new boolean[]{false,true}){
            g.click(zh?"language.zh":"language.en");
            window(g,740,690);g.tab("receipt.narrow",0);
            LabelStyle line=style(g,"receipt.state");
            g.shot("empty-receipt-lines-"+(zh?"zh":"en"));
            g.tab("receipt.narrow",1);
            LabelStyle image=style(g,"receipt.imageState");
            g.shot("empty-receipt-images-"+(zh?"zh":"en"));
            g.log("Same empty state copy; line "+line+"; image "+image);
            if(!before)g.check(line.equals(image)&&line.font().getSize()==14,"Empty-state labels have the same actual dimensions, font, color, insets and centered text");
            g.tab("receipt.narrow",0);
        }
        window(g,1160,780);
        g.edt(()->{
            page.docs.showPopup();
            try{
                g.check(page.docs.getItemCount()>0,"Authorized pending candidates exist");
                var renderer=page.docs.getRenderer();
                var item=(JTextArea)renderer.getListCellRendererComponent(new JList<>(),page.docs.getItemAt(0),0,false,false);
                g.log("  Candidate list before opening: "+item.getText().replace('\n',' '));
            }finally{page.docs.hidePopup();}
            return null;
        });
        if(!before){
            g.combo("receipt.queue","APPROVED");g.combo("receipt.queue","PENDING_REVIEW");
            g.tab("inventory.tabs",1);g.tab("inventory.tabs",0);
            g.check(g.read("receipt.id").isEmpty()&&g.edt(()->page.view==null&&page.number==null&&page.table.getRowCount()==0
                            &&page.slots.isEmpty()&&!page.viewImage.isEnabled()&&!page.correctionSave.isVisible()
                            &&!g.component("receipt.open").isEnabled()&&!g.component("receipt.history").isEnabled()&&!g.component("receipt.lookup").isEnabled()),
                    "Number, both cards and actions stay empty while browsing, including after filter and tab changes");
        }
        g.check(initial.equals(facts(g)),"Opening the candidate list and switching views has no Derby effect: "+initial);
        g.edt(()->{page.docs.setSelectedIndex(0);return null;});g.click("receipt.open");
        g.check(page.view!=null&&page.table.getRowCount()>0&&g.component("receipt.approve").isEnabled(),"Opened the selected pending receipt "+page.number+", form v"+page.view.formVersion());
        g.edt(()->{g.ui.validate();return null;});
        var state=(JLabel)g.component("receipt.state");
        g.log("Pending badge "+state.getFont()+" "+state.getSize()+"; table selection "+page.table.getSelectedRow());
        if(!before)g.check(state.getFont().getSize()==14&&state.getSize().equals(new Dimension(63,27)),"Chinese pending badge retains 63 x 27 at 14 pt");
        g.shot("opened-receipt-wide-zh");
        if(!before){
            for(boolean zh:new boolean[]{false,true}){
                g.click(zh?"language.zh":"language.en");
                for(int width:new int[]{740,1160}){
                    window(g,width,width==740?690:780);
                    checkChoices(g,page.queue);
                    checkChoices(g,page.assignee);
                    showControl(g,page.queue);
                    g.shot("receipt-queue-"+(zh?"zh":"en")+"-"+width);
                }
            }
        }
        g.click("receipt.new");
        g.check(g.read("receipt.state").equals("新到货")&&page.number!=null&&page.view==null&&page.lines.isEmpty()
                &&!page.viewImage.isEnabled(),"Explicitly registered a new, empty delivery workspace");
        if(!before){
            g.click("receipt.refresh");
            g.check(g.read("receipt.state").equals("新到货")&&page.view==null&&g.component("receipt.add").isEnabled(),
                    "Refreshing candidates keeps the new delivery separate from existing receipts");
        }
        g.check(initial.equals(facts(g)),"New form has not created a document or advanced D2: "+facts(g));
        g.shot("new-delivery-no-image");
        try(var picker=new ReceiptChooserActions(g,"receipt.addImage")){
            picker.shot("add-chooser-zh");
            if(!before){picker.checkLocale(true);picker.locations("receipt.file.folders");picker.locations("receipt.file.drives");}
            picker.cancel();
        }
        if(before){
            g.click("logout");
            var f=CorrectionEditFixture.create(g,false);
            g.shot("original-saved-before-edit");
            f.edit();
            g.shot("after-queries-before-saving-B");
            try(var picker=new ReceiptChooserActions(g,"receipt.replaceImage")){picker.shot("replace-chooser-zh");picker.cancel();}
            return;
        }
        var input=g.output.resolve("input-deliveries");
        Path sub=Files.createDirectories(input.resolve("incoming"));
        var jpg=sub.resolve("delivery-first.jpg");var jpeg=sub.resolve("delivery-second.jpeg");
        BufferedImage raster=new BufferedImage(210,90,BufferedImage.TYPE_INT_RGB);
        Graphics2D pen=raster.createGraphics();try{
            pen.setColor(Color.WHITE);pen.fillRect(0,0,210,90);pen.setColor(Color.BLUE);pen.drawString("First delivery",9,40);
        }finally{pen.dispose();}
        ImageIO.write(raster,"jpeg",jpg.toFile());
        pen=raster.createGraphics();
        try{pen.setColor(Color.BLUE);pen.fillRect(140,10,60,60);}finally{pen.dispose();}
        ImageIO.write(raster,"jpeg",jpeg.toFile());
        try(var picker=new ReceiptChooserActions(g,"receipt.addImage")){
            picker.paste(input);picker.doubleClick(sub);picker.doubleClick(jpg);
        }
        g.check(page.slots.size()==1&&Arrays.equals(page.image(0),Files.readAllBytes(jpg)),"Mouse folder and JPG selection produced one unsaved original");
        g.click("language.en");
        try(var picker=new ReceiptChooserActions(g,"receipt.addImage")){
            picker.shot("add-chooser-en");picker.checkLocale(false);picker.paste(jpeg);
        }
        g.check(page.slots.size()==2&&Arrays.equals(page.image(1),Files.readAllBytes(jpeg)),"Full JPEG path produced the second original; both await save");
        var first=g.edt(()->page.viewImage.getBounds());g.shot("unsaved-original-second");
        g.edt(()->{page.images.setSelectedIndex(0);return null;});
        g.check(first.equals(page.viewImage.getBounds())&&page.viewImage.isEnabled()&&page.manifest.getText().contains("awaiting save"),
                "Changing slot keeps the view-original action in place at "+first);
        for(boolean zh:new boolean[]{false,true}){
            g.click(zh?"language.zh":"language.en");
            for(int width:new int[]{740,1160}){
                window(g,width,width==740?690:780);
                if(width==740)g.tab("receipt.narrow",1);
                checkChoices(g,page.images);
                showControl(g,page.viewImage);
                g.edt(()->{
                    Rectangle previous=null;
                    for(JButton button:java.util.List.of(page.imageEdits.get(0),page.imageEdits.get(1),page.imageEdits.get(2),page.viewImage)){
                        Rectangle bounds=SwingUtilities.convertRectangle(button.getParent(),button.getBounds(),g.ui);
                        g.check(button.isShowing() && button.getVisibleRect().contains(new Rectangle(button.getSize()))
                                        && (previous==null || previous.getMaxX()<=bounds.x && previous.getCenterY()==bounds.getCenterY()),
                                button.getText()+" fully visible, ordered and aligned at "+width+"px: "+bounds);
                        previous=bounds;
                    }
                    return null;
                });
                if(!zh && width==1160)clickSelectedOriginal(g,page,jpeg);
            }
        }
        g.check(facts(g).equals(initial),"Two selected JPEG images and a cancelled selection are local only");
    }

    private static void clickSelectedOriginal(GuiDriver g,ReceiptPage page,Path selectedFile)throws Exception{
        BufferedImage expected=ImageIO.read(selectedFile.toFile());
        String digest=ReceiptImage.hash(Files.readAllBytes(selectedFile));
        GraphicsDevice screen=GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
        boolean wasOnTop=g.edt(g.ui::isAlwaysOnTop);
        JFrame viewer;
        try{
            g.edt(()->{
                GraphicsConfiguration config=screen.getDefaultConfiguration();
                Rectangle area=config.getBounds();
                Insets taskbar=Toolkit.getDefaultToolkit().getScreenInsets(config);
                area.x+=taskbar.left;
                area.y+=taskbar.top;
                area.width-=taskbar.left+taskbar.right;
                area.height-=taskbar.top+taskbar.bottom;
                g.ui.setLocation(area.x+Math.max(0,(area.width-g.ui.getWidth())/2),
                        area.y+Math.max(0,(area.height-g.ui.getHeight())/2));
                g.ui.setAlwaysOnTop(true);
                g.ui.toFront();
                g.ui.requestFocus();
                g.log("Mouse review on "+screen.getIDstring()+" work area "+area+", scale "+config.getDefaultTransform());
                return null;
            });
            Robot mouse=new Robot(screen);
            mouse.waitForIdle();
            g.edt(()->{
                page.images.setSelectedIndex(1);
                return null;
            });
            showControl(g,page.viewImage);
            g.shot("upload-buttons-wide-en");
            Point center=g.edt(()->{
                JButton button=page.viewImage;
                Point point=new Point(button.getWidth()/2,button.getHeight()/2);
                SwingUtilities.convertPointToScreen(point,button);
                return point;
            });
            mouse.mouseMove(center.x,center.y);
            mouse.waitForIdle();
            g.edt(()->{
                Point pointer=MouseInfo.getPointerInfo().getLocation();
                Point hovered=page.viewImage.getMousePosition();
                g.check(hovered!=null && page.viewImage.contains(hovered) && page.viewImage.isEnabled(),
                        "Native pointer over enabled "+page.viewImage.getName()+" at "+hovered
                                +", screen target "+center+", pointer "+pointer+", frame "+g.ui.getBounds());
                return null;
            });
            mouse.mousePress(InputEvent.BUTTON1_DOWN_MASK);
            mouse.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
            viewer=g.awaitReceiptOriginal();
        }finally{g.edt(()->{g.ui.setAlwaysOnTop(wasOnTop);return null;});}
        try{
            g.edt(()->{
                viewer.toFront();
                ((JButton)GuiDriver.find(viewer,"receipt.original.actual")).doClick(0);
                viewer.validate();
                return null;
            });
            g.edt(()->{
                var canvas=(ReceiptImageViewer.ImageCanvas)GuiDriver.find(viewer,"receipt.originalView");
                Rectangle bounds=canvas.imageBounds();
                int w=expected.getWidth(),h=expected.getHeight();
                g.check(bounds.getSize().equals(new Dimension(w,h)) && canvas.getVisibleRect().contains(bounds),
                        "Mouse click opened the selected upload at original pixel dimensions "+bounds);
                BufferedImage displayed=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics=displayed.createGraphics();
                try{graphics.translate(-bounds.x,-bounds.y);canvas.paint(graphics);}finally{graphics.dispose();}
                g.check(Arrays.equals(expected.getRGB(0,0,w,h,null,0,w),displayed.getRGB(0,0,w,h,null,0,w)),
                        "Every displayed pixel matches the selected second JPEG, SHA-256 "+digest);
                return null;
            });
            ReceiptChooserActions.dialogShot(g,viewer,"upload-original-opened-by-mouse-en");
        }finally{g.edt(()->{viewer.dispose();return null;});}
        g.check(g.edt(()->page.images.getSelectedIndex()==1&&page.manifest.getText().contains("awaiting save")),
                "Closing the original returns to the selected, still-unsaved upload");
    }

    private static void showControl(GuiDriver g,JComponent control)throws Exception{
        g.edt(()->{g.ui.validate();control.scrollRectToVisible(new Rectangle(control.getSize()));return null;});
    }
    private static void checkChoices(GuiDriver g,JComboBox<String> combo)throws Exception {
        showControl(g,combo);
        g.edt(()->{
            int arrow=Arrays.stream(combo.getComponents()).filter(c->c instanceof JButton&&c.isVisible())
                    .mapToInt(Component::getX).min().orElseThrow();
            Insets padding=UIManager.getInsets("ComboBox.padding");
            int available=arrow-combo.getInsets().left-padding.left-padding.right;
            combo.showPopup();
            try{
                JList<?> list=((ComboPopup)combo.getAccessibleContext().getAccessibleChild(0)).getList();
                int longest=0;
                for(int i=0;i<combo.getItemCount();i++){
                    JLabel label=(JLabel)combo.getRenderer().getListCellRendererComponent(new JList<>(),combo.getItemAt(i),i,false,false);
                    int text=label.getFontMetrics(label.getFont()).stringWidth(label.getText());longest=Math.max(longest,text);
                    int popup=list.getCellBounds(i,i).width-label.getInsets().left-label.getInsets().right;
                    g.log("  "+combo.getName()+" "+g.ui.getWidth()+" "+(g.ui.isChinese()?"zh":"en")+" label ["+label.getText()
                            +"] glyphs="+text+" closed-content="+available+" popup-content="+popup);
                    g.check(text<=popup,"Open selector shows the complete "+label.getText()+" option");
                }
                g.check(longest<=available,"All "+combo.getName()+" labels fit the closed control at "+g.ui.getWidth()
                        +" px, longest="+longest+", available="+available);
            }finally{combo.hidePopup();}
            return null;
        });
    }

    private record LabelStyle(Font font,Color foreground,Color fill,Insets insets,Dimension size,int alignment){}
    private static LabelStyle style(GuiDriver g,String id)throws Exception{
        return g.edt(()->{
            JLabel status=(JLabel)g.component(id);
            var img=new BufferedImage(status.getWidth(),status.getHeight(),BufferedImage.TYPE_INT_RGB);
            Graphics2D pen=img.createGraphics();try{status.paint(pen);}finally{pen.dispose();}
            Font font=status.getFont();
            g.check(font.canDisplayUpTo(status.getText())<0,"System font "+font.getFamily()+" covers "+status.getText());
            g.log("  HarmonyOS Sans installed = "+Arrays.stream(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames())
                    .anyMatch(s->s.toLowerCase(java.util.Locale.ROOT).startsWith("harmonyos sans")));
            return new LabelStyle(font,status.getForeground(),new Color(img.getRGB(status.getWidth()/2,2)),status.getInsets(),status.getSize(),
                    status.getHorizontalAlignment());
        });
    }

    private static void correction(GuiDriver g)throws Exception{
        window(g,1160,780);
        var f=CorrectionEditFixture.create(g,false);
        String forbidden=f.foreign();var before=f.ledger("original returned receipt");
        g.shot("original-saved-before-edit");
        g.row("receipt.lines",0);g.type("receipt.quantity","2");g.click("receipt.edit");g.type("receipt.note",CorrectionEditFixture.NOTE);
        try(var picker=new ReceiptChooserActions(g,"receipt.replaceImage")){
            picker.shot("replace-chooser-zh");picker.cancel();
        }
        f.showForm(2,CorrectionEditFixture.NOTE,f.alpha,false);
        Path invalid=g.output.resolve("invalid-ticket.png");Files.writeString(invalid,"Not an image");
        try(var picker=new ReceiptChooserActions(g,"receipt.replaceImage")){picker.paste(invalid);}
        g.check(g.read("status").contains("图片"),"Invalid image rejected with visible feedback: "+g.read("status"));
        f.showForm(2,CorrectionEditFixture.NOTE,f.alpha,false);
        try(var picker=new ReceiptChooserActions(g,"receipt.replaceImage")){picker.paste(f.betaPath);}
        f.showForm(2,CorrectionEditFixture.NOTE,f.beta,true);g.type("receipt.quantity","0017");
        later(g,"receipt.cancelEdit");
        JDialog discard=dialog(g,"取消编辑");
        ReceiptChooserActions.dialogShot(g,discard,"keep-editing-dialog-zh");
        button(g,discard,"继续编辑");f.showForm(2,CorrectionEditFixture.NOTE,f.beta,true);
        historicalImage(g);
        g.click("receipt.refresh");f.open(CorrectionEditFixture.MISSING);String missing=g.read("status");
        f.open(forbidden);g.check(missing.equals(g.read("status")),"Nonexistent and unauthorized receipt have identical visible responses");
        g.click("receipt.open");
        String zhStatus=g.read("status"),reference=g.read("receipt.id");
        g.check(zhStatus.equals("已核对，仍在办理收货单 "+reference)&&reference.matches("RCV-[0-9]{8}-[0-9]{4,}"),"Chinese correction notice names the current receipt: "+zhStatus);
        g.click("language.en");window(g,740,690);
        g.check(g.read("status").equals("Correction checked. Still editing receipt "+reference)
                        &&g.read("receipt.id").equals(reference),"English correction notice and input show the same receipt number: "+g.read("status"));
        var p=page(g);g.shot("unsaved-narrow-lines-en");g.tab("receipt.narrow",1);
        g.check(g.read("receipt.manifest").equals("Selected · awaiting save")&&p.images.getSelectedIndex()==0,
                "Narrow English ticket shows the same pending original slot");
        g.shot("unsaved-narrow-image-en");f.verifyOriginal(f.beta);
        g.click("language.zh");window(g,1160,780);
        g.check(g.read("status").equals(zhStatus),"Switching back restores the complete Chinese receipt notice");
        f.showForm(2,CorrectionEditFixture.NOTE,f.beta,true);
        g.check(g.read("receipt.quantity").equals("0017"),"Unapplied text 0017, applied line 2, same note and B survived all five operations");
        Rectangle fields=g.edt(()->SwingUtilities.convertRectangle(p.tools.getParent(),p.tools.getBounds(),g.ui));
        Rectangle controls=g.edt(()->SwingUtilities.convertRectangle(p.correctionActions.getParent(),p.correctionActions.getBounds(),g.ui));
        Rectangle card=g.edt(()->SwingUtilities.convertRectangle(p.linePanel.getParent(),p.linePanel.getBounds(),g.ui));
        g.check(fields.x==card.x&&controls.x==card.x,"Receipt chooser, correction controls and delivery card share the left edge: "+fields+", "+controls+", "+card);
        var after=f.ledger("query, language and width transitions before save");
        g.check(before.equals(after)&&after.form().lines().get(0).quantity()==3
                        &&after.form().images().get(0).digest().equals(ReceiptImage.hash(f.alpha)),
                "Independent Derby snapshot remains v3 / 3 / A; no event, stock, money, D2 or image delta");
        g.shot("after-queries-before-saving-B");g.click("receipt.save");
        f.showForm(2,CorrectionEditFixture.NOTE,f.beta,false);
        var saved=f.ledger("explicit save of B");
        g.check(saved.version()==4&&saved.form().images().get(0).digest().equals(ReceiptImage.hash(f.beta))
                &&saved.total("D2")==before.total("D2")+1&&saved.w()==5&&saved.s()==0,"Explicit save commits B once at v4, stock 5/0");
        g.shot("after-saving-B");f.recordCheckpoint(saved);
    }

    private static void historicalImage(GuiDriver g)throws Exception{
        later(g,"receipt.history");
        JDialog choose=dialog(g,"收货历史");
        ReceiptChooserActions.dialogShot(g,choose,"saved-version-list-zh");
        g.edt(()->{SwingUtilities.invokeLater(()->choose.getRootPane().getDefaultButton().doClick());return null;});
        JDialog detail=dialog(g,"历史到货");
        ReceiptChooserActions.dialogShot(g,detail,"saved-version-detail-zh");
        button(g,detail,"票据 1");
        var original=g.awaitReceiptOriginal();
        ReceiptChooserActions.dialogShot(g,original,"saved-original-viewer-zh");
        g.edt(()->{original.dispose();return null;});
    }

    private static void later(GuiDriver g,String id)throws Exception{
        g.edt(()->{JButton b=(JButton)g.component(id);g.check(b.isEnabled(),"Opened enabled "+id);SwingUtilities.invokeLater(b::doClick);return null;});
    }
    private static JDialog dialog(GuiDriver g,String title)throws Exception{
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        do{
            JDialog found=g.edt(()->{
                for(Window w:Window.getWindows())if(w instanceof JDialog d&&d.isShowing()&&d.getTitle().equals(title))return d;
                return null;
            });
            if(found!=null)return found;
            Thread.sleep(25);
        }while(System.nanoTime()<end);
        throw new AssertionError("Missing dialog "+title);
    }
    private static void button(GuiDriver g,JDialog dialog,String text)throws Exception{
        g.edt(()->{
            JButton b=findButton(dialog,text);
            if(b==null)throw new AssertionError("Missing dialog button "+text);
            SwingUtilities.invokeLater(b::doClick);return null;
        });
    }
    private static JButton findButton(Container parent,String text){
        for(Component c:parent.getComponents()){
            if(c instanceof JButton b&&text.equals(b.getText()))return b;
            if(c instanceof Container child){JButton found=findButton(child,text);if(found!=null)return found;}
        }
        return null;
    }
}
