package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;

/** Draft editing, current-round recounts and review all reopen the same receipt number. */
final class ReceiptPage extends DeskForm {
    final Receipt service;final ReceiptRecovery recovery;
    ReceiptRecovery.Check pending; boolean lookupOnly;
    final JComboBox<String> queue=named(new JComboBox<>(),"receipt.queue"),docs=named(new JComboBox<>(),"receipt.documents"),
            assignee=named(new JComboBox<>(new String[]{"REGISTRAR","clerk.a","clerk.b"}),"receipt.assignee");
    final JTextField target=field("receipt.id",21),barcode=field("receipt.barcode",12),quantity=field("receipt.quantity",5),
            note=field("receipt.note",20),opinion=field("receipt.reviewOpinion",21);
    final JLabel state=named(new JLabel(" "),"receipt.state"),picture=named(new JLabel(" ",SwingConstants.CENTER),"receipt.image");
    final JLabel manifest=named(new JLabel(" "),"receipt.manifest");
    final JTable table;
    final JComboBox<String> images=named(new JComboBox<>(),"receipt.images");
    final JPanel editor,tools,review,comparison;
    JPanel correctionActions,imageEdits; JButton correctionSave,correctionSubmit,correctionCancel,recover,viewImage;
    final JPanel linePanel=card(new BorderLayout(6,6)),imagePanel=card(new BorderLayout(6,6));
    final JTabbedPane narrow=new JTabbedPane();
    final List<Receipt.Line> lines=new ArrayList<>();final List<Receipt.Slot> slots=new ArrayList<>();
    final Map<String,ReceiptImage> newBytes=new HashMap<>();
    final Set<JButton> editControls=new HashSet<>(),reviewControls=new HashSet<>();
    final JButton discard;
    Receipt.View view;
    String number,saveKey,submitKey,approvalKey,saveInput; boolean small,loading;
    ReceiptPage(Desktop ui){
        super(ui,"Goods receipts","到货与收货审核");service=new Receipt(ui.store());recovery=new ReceiptRecovery(ui.store());
        boolean clerk=ui.actor().role().equals("CLERK"),manager=ui.actor().role().equals("MANAGER");
        if(!clerk)queue.addItem("PENDING_REVIEW");if(clerk||manager)queue.addItem("NEEDS_CORRECTION");if(manager)queue.addItem("DRAFT");if(!clerk)queue.addItem("APPROVED");
        queue.setRenderer(InventoryPanel.renderer(ui));assignee.setRenderer(InventoryPanel.renderer(ui));ui.language(()->{queue.repaint();assignee.repaint();});
        JPanel body=new ReceiptBody();tools=flow();tools.add(queue);tools.add(action("receipt.refresh","Refresh list","刷新列表",this::refresh));tools.add(docs);
        docs.setPreferredSize(new Dimension(174,28));docs.addActionListener(e->{if(docs.getSelectedItem()!=null)target.setText((String)docs.getSelectedItem());});
        tools.add(action("receipt.open","Open receipt","打开收货单",this::open));if(manager)tools.add(action("receipt.new","Register delivery","登记到货",this::blank));
        body.add(tools);JPanel lookup=flow();lookup.add(entry("Receipt number","收货单号",target));lookup.add(state);body.add(lookup);state.setFont(state.getFont().deriveFont(Font.BOLD,16f));state.setForeground(GREEN);
        table=table("receipt.lines",new String[]{"Product","Barcode","Delivered","Warehouse W","Shelf S"},new String[]{"商品","条码","本次到货数量","在仓余额 W","在架可售 S"});
        int[] widths={220,98,92,102,82};for(int i=0;i<widths.length;i++)table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        right(table,2,3,4);table.getSelectionModel().addListSelectionListener(e->{int row=table.getSelectedRow();if(!e.getValueIsAdjusting()&&row>=0&&row<lines.size()){
            barcode.setText(lines.get(row).barcode());quantity.setText(""+lines.get(row).quantity());}});
        var lineScroll=new JScrollPane(table);lineScroll.setPreferredSize(new Dimension(390,144));linePanel.add(lineScroll);
        editor=flow();editor.add(entry("Barcode","条码",barcode));editor.add(entry("Delivered units","实到数量",quantity));
        editor.add(edit("receipt.add","Add line","添加行",()->lineEdit(false)));editor.add(edit("receipt.edit","Update selected","修改所选行",()->lineEdit(true)));
        editor.add(edit("receipt.remove","Remove line","移除行",()->{int row=table.getSelectedRow();if(row>=0){lines.remove(row);refreshLines();}}));
        linePanel.add(editor,BorderLayout.SOUTH);
        JPanel imageTools=stack(),choice=flow();choice.add(images);choice.add(viewImage=action("receipt.viewImage","View original","查看原图",this::viewOriginal));
        images.addActionListener(e->{if(!loading)thumbnail();});imageTools.add(choice);
        JPanel imageEdit=flow();imageEdits=imageEdit;imageEdit.add(edit("receipt.addImage","Add","添加图",()->selectImage(false)));imageEdit.add(edit("receipt.replaceImage","Replace","替换图",()->selectImage(true)));
        imageEdit.add(edit("receipt.removeImage","Remove","移除图",()->{int i=images.getSelectedIndex();if(i>=0){newBytes.remove(slots.remove(i).id());refreshImages();}}));imageTools.add(imageEdit);imageTools.add(manifest);
        imagePanel.add(imageTools,BorderLayout.NORTH);picture.setPreferredSize(new Dimension(175,86));imagePanel.add(picture);
        comparison=new JPanel(new BorderLayout());comparison.setOpaque(false);body.add(comparison);
        narrow.setName("receipt.narrow");layoutComparison(false);ui.language(()->{if(small&&narrow.getTabCount()==2){narrow.setTitleAt(0,ui.t("Delivery lines","到货明细"));narrow.setTitleAt(1,ui.t("Original images","票据原图"));}refreshState();int selected=table.getSelectedRow();String code=barcode.getText(),units=quantity.getText();refreshLines();refreshImages();if(selected>=0&&selected<lines.size())table.setRowSelectionInterval(selected,selected);barcode.setText(code);quantity.setText(units);});
        addComponentListener(new ComponentAdapter(){public void componentResized(ComponentEvent e){layoutComparison(getWidth()<880);}});
        JPanel correction=flow();correctionActions=correction;correction.add(entry("Correction explanation","补正说明",note));correction.add(correctionSave=edit("receipt.save","Save draft / correction","暂存草稿或补正",()->save(false)));
        correction.add(correctionSubmit=edit("receipt.submit","Submit for review","提交审核",this::submit));correction.add(correctionCancel=action("receipt.cancelEdit","Cancel edit","取消编辑",()->{
            if(ui.confirm("Discard unsaved changes?","放弃未保存的修改？")){if(view!=null)load(view.id());else blank();}}));
        discard=action("receipt.discard","Abandon initial draft","放弃初始草稿",()->{if(view!=null&&ui.confirm("Permanently abandon this initial draft?","确认放弃这份未送审草稿？")){service.discardDraft(ui.session(),Store.key(),view.id(),view.version());blank();refresh();}});correction.add(discard);body.add(correction);
        review=flow();review.add(entry("Review opinion","审核意见",opinion));review.add(entry("Correction assigned to","补正经办人",assignee));
        review.add(review("receipt.return","Return for correction","退回补正",this::sendBack));review.add(review("receipt.approve","Approve into warehouse","审核通过并入仓",this::approve));review.setVisible(!clerk);body.add(review);
        JPanel history=flow();history.add(action("receipt.history","Submitted versions & images","历史版本与原图",this::history));history.add(action("receipt.lookup","Check previous result","查询办理结果",this::lookup));history.add(recover=action("receipt.resume","Resume previous draft","继续上次草稿",this::resume));body.add(history);
        scrollContent(this,body);blank();refresh();queue.addActionListener(e->refresh());watch(target,this::actions);actions();
    }
    private static JPanel flow(){
        JPanel panel=new JPanel(new FlowLayout(FlowLayout.LEADING,8,4)){
            @Override public Dimension getPreferredSize(){
                Dimension natural=super.getPreferredSize();int width=getWidth();
                if(width<=0||width>=natural.width)return natural;
                Insets pad=getInsets();int row=0,rowWidth=0,height=pad.top+pad.bottom+8;
                for(Component child:getComponents())if(child.isVisible()){
                    Dimension size=child.getPreferredSize();
                    if(rowWidth>0&&rowWidth+size.width+16>width){height+=row+4;row=0;rowWidth=0;}
                    rowWidth+=size.width+8;row=Math.max(row,size.height);
                }
                return new Dimension(width,height+row);
            }
        };panel.setOpaque(false);return panel;
    }
    private static final class ReceiptBody extends JPanel implements Scrollable {
        ReceiptBody(){setLayout(new BoxLayout(this,BoxLayout.PAGE_AXIS));setOpaque(false);}
        public Dimension getPreferredScrollableViewportSize(){return getPreferredSize();}
        public boolean getScrollableTracksViewportWidth(){return true;}
        public boolean getScrollableTracksViewportHeight(){return false;}
        public int getScrollableUnitIncrement(Rectangle r,int axis,int direction){return 20;}
        public int getScrollableBlockIncrement(Rectangle r,int axis,int direction){return Math.max(20,r.height-24);}
    }
    private JButton edit(String id,String en,String zh,Runnable action){var b=action(id,en,zh,action);editControls.add(b);return b;}
    private JButton review(String id,String en,String zh,Runnable action){var b=action(id,en,zh,action);reviewControls.add(b);return b;}
    private void layoutComparison(boolean compact){
        if(comparison.getComponentCount()>0 && compact==small)return;
        small=compact;comparison.removeAll();narrow.removeAll();
        if(small){narrow.addTab(ui.t("Delivery lines","到货明细"),linePanel);narrow.addTab(ui.t("Original images","票据原图"),imagePanel);comparison.add(narrow);}
        else {JPanel side=new JPanel(new GridBagLayout());GridBagConstraints g=new GridBagConstraints();g.fill=GridBagConstraints.BOTH;g.weighty=1;g.weightx=.64;side.add(linePanel,g);g.weightx=.36;side.add(imagePanel,g);comparison.add(side);}
        comparison.revalidate();comparison.repaint();
    }
    void refresh(){var selected=target.getText();var items=service.list(ui.session(),(String)queue.getSelectedItem()).stream().map(ui.store()::publicNumber).toList();docs.removeAllItems();items.forEach(docs::addItem);
        if(selected!=null && items.contains(selected))docs.setSelectedItem(selected);if(docs.getSelectedItem()!=null){String id=ui.store().internalNumber(docs.getSelectedItem().toString());load(id);checkPending(id,false);}else if(view!=null)blank();}
    void open(){String id=ui.store().internalNumber(target.getText().trim());load(id);ui.message(" "," ");checkPending(id,false);}
    void load(String id){var next=service.open(ui.session(),id);if(!id.equals(number)){pending=null;lookupOnly=false;}view=next;number=id;target.setText(ui.store().publicNumber(id));target.setCaretPosition(0);lines.clear();lines.addAll(view.form().lines());slots.clear();slots.addAll(view.form().images());newBytes.clear();note.setText(view.form().note());opinion.setText("");clearKeys();redraw();}
    void blank(){pending=null;lookupOnly=false;view=null;number=ui.store().number("RCV");target.setText(number);lines.clear();slots.clear();newBytes.clear();for(var x:List.of(barcode,quantity,note,opinion))x.setText("");clearKeys();redraw();}
    void clearKeys(){saveKey=null;saveInput=null;submitKey=Store.key();approvalKey=Store.key();}
    void redraw(){refreshLines();refreshImages();refreshState();actions();}
    void actions(){boolean active=number!=null && target.getText().trim().equals(ui.store().publicNumber(number));boolean canEdit=active && (view==null?ui.actor().role().equals("MANAGER"):view.status().equals("DRAFT")&&view.registrar().equals(ui.actor().id())||Receipt.corrector(ui.actor(),view));
        editControls.forEach(b->b.setEnabled(canEdit&&!lookupOnly));barcode.setEnabled(canEdit);quantity.setEnabled(canEdit);note.setEnabled(canEdit);
        boolean canReview=active&&view!=null&&view.status().equals("PENDING_REVIEW")&&!ui.actor().role().equals("CLERK");reviewControls.forEach(b->b.setEnabled(canReview&&!lookupOnly));
        editor.setVisible(canEdit);imageEdits.setVisible(canEdit);correctionSave.setVisible(canEdit);correctionSubmit.setVisible(canEdit);correctionCancel.setVisible(canEdit);note.setEnabled(true);note.setEditable(canEdit);review.setVisible(canReview);if(recover!=null)recover.setVisible(pending!=null&&pending.form()!=null&&!lookupOnly);
        if(discard!=null)discard.setEnabled(active&&!lookupOnly);if(discard!=null)discard.setVisible(active&&view!=null&&view.status().equals("DRAFT")&&view.registrar().equals(ui.actor().id()));}
    void refreshState(){if(state==null)return;if(view==null){state.setText(ui.actor().role().equals("MANAGER")?ui.t("New delivery","新到货"):ui.t("No receipt selected","尚未选择收货单"));return;}
        state.setText(InventoryPanel.status(ui,view.status())+" · "+InventoryPanel.status(ui,view.registrar())+(view.opinion()==null?"":" · "+view.opinion()+" → "+InventoryPanel.status(ui,Objects.toString(view.assigned(),view.registrar()))));}
    void lineEdit(boolean replace){String code=barcode.getText().trim();int q=quantity(quantity.getText());var p=ui.inventory.products(ui.session(),code);
        if(p.stream().noneMatch(i->i.barcode().equals(code)))throw new IllegalArgumentException("Unknown barcode / 条码不存在");
        int index=table.getSelectedRow();if(replace&&index<0)throw new IllegalArgumentException("Select the line to update / 请选择需要修改的明细行");
        var l=new Receipt.Line(replace?lines.get(index).id():ui.store().number("RL"),code,q);if(replace)lines.set(index,l);else lines.add(l);
        refreshLines();int row=replace?index:lines.size()-1;table.setRowSelectionInterval(row,row);}
    void refreshLines(){List<Object[]> items=new ArrayList<>();for(var l:lines){
        var p=ui.inventory.products(ui.session(),l.barcode()).stream().filter(x->x.barcode().equals(l.barcode())).findFirst().orElse(null);
        items.add(new Object[]{p==null?"":p.displayName(ui.isChinese()),l.barcode(),p==null?String.valueOf(l.quantity()):p.displayQuantity(l.quantity(),ui.isChinese()),p==null?"":p.warehouse(),p==null?"":p.shelf()});}rows(table,items);}
    void selectImage(boolean replace){int i=images.getSelectedIndex();if(replace&&i<0)throw new IllegalArgumentException("Select an image / 请先选择票据");
        if(!replace&&slots.size()>=3)throw new IllegalArgumentException("At most three images / 最多三张票据");
        var choose=new JFileChooser();choose.setFileFilter(new FileNameExtensionFilter("JPG / PNG","jpg","png","jpeg"));
        if(choose.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION)return;
        try{ReceiptImage image=ReceiptImage.select(choose.getSelectedFile().toPath());String id=replace?slots.get(i).id():Store.id("IMG");int version=1;
            if(replace&&view!=null)version=view.form().images().stream().filter(s->s.id().equals(id)).mapToInt(Receipt.Slot::version).findFirst().orElse(0)+1;
            var ref=Receipt.Slot.selected(id,version,image);if(replace)slots.set(i,ref);else slots.add(ref);newBytes.put(id,image);refreshImages();images.setSelectedIndex(replace?i:slots.size()-1);
        }catch(IOException e){throw new IllegalArgumentException("Cannot read image / 无法读取图片 "+choose.getSelectedFile().getName(),e);}}
    void refreshImages(){int selected=images.getSelectedIndex();loading=true;images.removeAllItems();int i=0;for(var s:slots)images.addItem(ui.t("Image ","票据 ")+(++i));if(!slots.isEmpty())images.setSelectedIndex(Math.max(0,Math.min(selected,slots.size()-1)));loading=false;thumbnail();}
    byte[] image(int i){var slot=slots.get(i);var selected=newBytes.get(slot.id());if(selected!=null)return selected.bytes();
        if(view==null)throw new IllegalArgumentException("Image unavailable / 图片不可用");int index=view.form().images().indexOf(slot);if(index<0)throw new IllegalArgumentException("Select the matching original / 请重新选择对应的原图");
        return service.readImage(ui.session(),view.id(),view.version(),index+1);}
    static ImageIcon icon(byte[] data,int w,int h){try{BufferedImage img=ImageIO.read(new ByteArrayInputStream(data));if(img==null)return null;
        double f=Math.min(1,Math.min((double)w/img.getWidth(),(double)h/img.getHeight()));return new ImageIcon(img.getScaledInstance(Math.max(1,(int)(img.getWidth()*f)),Math.max(1,(int)(img.getHeight()*f)),Image.SCALE_SMOOTH));
        }catch(IOException e){throw new IllegalArgumentException("Cannot display image / 无法显示图片",e);}}
    void thumbnail(){int i=images.getSelectedIndex();boolean available=i>=0&&(newBytes.containsKey(slots.get(i).id())||view!=null&&view.form().images().contains(slots.get(i)));viewImage.setEnabled(available);picture.setIcon(available?icon(image(i),185,100):null);manifest.setText(i<0?ui.t("No supporting images","未附票据"):(newBytes.containsKey(slots.get(i).id())?ui.t("Selected · awaiting save","已选择，待暂存"):available?ui.t("Saved original","已保存原图"):ui.t("Reselect the original image","请重新选择原图")));}
    void viewOriginal(){int i=images.getSelectedIndex();if(i>=0)showImage(image(i));}
    void showImage(byte[] bytes){JOptionPane.showMessageDialog(this,new JScrollPane(new JLabel(icon(bytes,820,610))),ui.t("Original evidence image","原始票据"),JOptionPane.PLAIN_MESSAGE);}
    Receipt.Form form(){return new Receipt.Form(lines,note.getText(),slots);}
    void save(boolean beforeSubmit){Receipt.Form input=form();String previousSubmit=submitKey;
        if(beforeSubmit&&view!=null&&view.form().equals(input))return;
        String fingerprint=Store.json(input);
        if(saveKey==null||!fingerprint.equals(saveInput)){saveKey=Store.key();saveInput=fingerprint;}
        boolean imagesChanged=!newBytes.isEmpty();String replaces=null;
        if(pending!=null&&pending.status().equals("UNPOSTED")&&pending.kind().equals("RECEIPT_SAVE")){
            if(pending.form().equals(input))saveKey=pending.key();
            else {
                if(!ui.confirm("Save the changed delivery in place of the previous unposted draft?", "改为保存当前到货资料，取代上次尚未暂存的内容？"))return;
                replaces=pending.key();if(saveKey.equals(replaces))saveKey=Store.key();
            }
        }
        try{service.save(ui.session(),saveKey,number,view==null?0:view.version(),view==null?null:view.round(),input,Map.copyOf(newBytes),replaces);}
        catch(RuntimeException failure){checkPending(number,true);throw failure;}pending=null;lookupOnly=false;
        load(number);if(beforeSubmit)submitKey=previousSubmit;
        ui.message(imagesChanged?"Image saved with draft. Receipt awaiting submission.":"Draft saved.",imagesChanged?"票据已暂存、收货单待提交":"草稿已保存");}
    void submit(){save(true);if(pending!=null&&!pending.kind().matches("RECEIPT_(RE)?SUBMIT"))return;String id=number;try{service.submit(ui.session(),submitKey,id,view.version(),view.round());}catch(RuntimeException failure){checkPending(id,true);throw failure;}pending=null;
        if(ui.actor().role().equals("CLERK")){blank();refresh();}else load(id);String display=ui.store().publicNumber(id);ui.message("Pending review · "+display,"已提交待审 · "+display);}
    void sendBack(){String who=(String)assignee.getSelectedItem();service.returnForCorrection(ui.session(),Store.key(),number,view.version(),opinion.getText(),"REGISTRAR".equals(who)?null:who);load(number);String display=ui.store().publicNumber(number);ui.message("Returned for correction · "+display,"已退回补正 · "+display);}
    void approve(){String id=number;try{service.approve(ui.session(),approvalKey,id,view.version(),opinion.getText());}catch(RuntimeException failure){checkPending(id,true);throw failure;}pending=null;load(id);String display=ui.store().publicNumber(id);ui.message("Received into warehouse · "+display,"已审核入仓 · "+display);}
    String actionLabel(String action){return switch(action){
        case "DRAFT","SAVE_DRAFT"->ui.t("Draft saved","草稿已保存");case "SUBMIT"->ui.t("Sent for review","首次提交");case "RETURN"->ui.t("Returned for correction","退回补正");
        case "SAVE_CORRECTION"->ui.t("Recount saved","补正已暂存");case "RESUBMIT"->ui.t("Resubmitted","同号重提");case "APPROVE"->ui.t("Approved","审核入仓");
        case "VOIDED"->ui.t("Reversed","已冲销");default->ui.t("Receipt updated","收货单已更新");};}
    static String businessTime(Object time){return ((java.sql.Timestamp)time).toInstant().atZone(Startup.BUSINESS_ZONE).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));}
    void history(){String id=ui.store().internalNumber(target.getText().trim());var entries=service.history(ui.session(),id);
        var choices=entries.stream().map(r->ui.t("Revision ","第 ")+r.get("VERSION")+ui.t(" · "," 版 · ")+actionLabel((String)r.get("ACTION"))+" · "+InventoryPanel.status(ui,(String)r.get("ACTOR_ID"))+" · "+businessTime(r.get("OCCURRED_AT"))).toArray(String[]::new);
        Object selection=JOptionPane.showInputDialog(this,ui.t("Select a saved version","请选择保存版本"),ui.t("Receipt history","收货历史"),JOptionPane.PLAIN_MESSAGE,null,choices,choices.length==0?null:choices[0]);
        if(selection==null)return;var entry=entries.get(Arrays.asList(choices).indexOf(selection));try{
            var saved=Store.JSON.readValue((String)entry.get("DETAIL_SNAPSHOT"),Receipt.Form.class);StringBuilder detail=new StringBuilder(selection+"\n");
            for(var l:saved.lines())detail.append(l.barcode()).append("    × ").append(l.quantity()).append('\n');detail.append(saved.note()).append("\n").append(Objects.toString(entry.get("OPINION"),""));
            var opts=new ArrayList<>(List.of(ui.t("Back","返回")));for(int i=1;i<=saved.images().size();i++)opts.add(ui.t("Image ","票据 ")+i);
            int pick=JOptionPane.showOptionDialog(this,detail.toString(),ui.t("Saved delivery","历史到货"),JOptionPane.DEFAULT_OPTION,JOptionPane.PLAIN_MESSAGE,null,opts.toArray(),opts.get(0));
            if(pick>0)showImage(service.readImage(ui.session(),id,((Number)entry.get("VERSION")).longValue(),pick));
        }catch(IOException e){throw new IllegalArgumentException("Cannot read receipt history / 无法读取收货历史",e);}}
    void checkPending(String id,boolean notify){
        var check=recovery.lookup(ui.session(),id,null);pending=null;lookupOnly=false;
        switch(check.status()){
            case "UNKNOWN"->{lookupOnly=true;ui.message("Outcome pending. Query the original result again.","结果待核对，请再次查询原操作。");}
            case "UNPOSTED"->{pending=check;if(check.kind().equals("RECEIPT_APPROVE"))approvalKey=check.key();
                if(check.kind().matches("RECEIPT_(RE)?SUBMIT"))submitKey=check.key();
                ui.message("The previous step did not take effect · "+ui.store().publicNumber(id),"上次操作尚未生效 · "+ui.store().publicNumber(id));}
            case "POSTED"->{if(notify)ui.message("Previous result retrieved · "+ui.store().publicNumber(id),"已查回办理结果 · "+ui.store().publicNumber(id));}
            default->{if(notify)ui.message("No previous action to recover for this receipt.","此收货单没有需要恢复的办理记录。");}
        }
        redraw();
    }
    void lookup(){String id=ui.store().internalNumber(target.getText().trim());checkPending(id,true);
        if(!lookupOnly && (pending==null||pending.version()>0)){load(id);checkPending(id,true);}
        if(lookupOnly&&discard!=null)discard.setEnabled(false);
        else if(pending!=null&&pending.version()==0){view=null;number=id;redraw();}
    }
    void resume(){if(pending==null || lookupOnly || pending.form()==null)throw new IllegalArgumentException("Query an unposted draft first / 请先核对尚未保存的草稿请求");
        var f=pending.form();number=pending.target();lines.clear();lines.addAll(f.lines());slots.clear();slots.addAll(f.images());note.setText(f.note());newBytes.clear();
        saveKey=pending.key();saveInput=Store.json(f);redraw();ui.message("Reselect prepared originals using Replace, then save.","请用替换图重新选择当时的原图，然后保存。");}
}

