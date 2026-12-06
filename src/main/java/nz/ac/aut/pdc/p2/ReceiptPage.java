package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.event.*;
import java.io.IOException;
import java.util.*;
import java.util.List;
import javax.swing.*;

/** Draft editing, current-round recounts and review all reopen the same receipt number. */
final class ReceiptPage extends DeskForm {
    final Receipt service;final ReceiptRecovery recovery;
    ReceiptRecovery.Check pending; boolean lookupOnly;
    final JComboBox<String> queue=named(new JComboBox<>(),"receipt.queue"),
            assignee=named(new JComboBox<>(new String[]{"REGISTRAR","clerk.a","clerk.b"}),"receipt.assignee");
    final DocumentPicker docs;
    private final Store.Session pageSession;
    private final JButton recheck,openReceipt,newReceipt,historyButton,lookupButton;
    private final JPanel historyTools;
    private String activeLabel;
    private CorrectionEdits suspended;
    private record CorrectionEdits(Receipt.View original, Receipt.Form form, Map<String,ReceiptImage> originals,
                                   int row, int slot, String barcodeText, String quantityText, Point linePosition) {}
    final JTextField target,barcode=field("receipt.barcode",12),quantity=field("receipt.quantity",5),
            note=field("receipt.note",20),opinion=field("receipt.reviewOpinion",21);
    final StateLabel state=named(new StateLabel(),"receipt.state"),imageState=named(new StateLabel(),"receipt.imageState");
    final ReceiptPictures.Preview picture=named(new ReceiptPictures.Preview(),"receipt.image");
    final JLabel manifest=named(new JLabel(" "),"receipt.manifest");
    final JTextArea returnReason=named(new JTextArea(),"receipt.returnReason");
    final JTable table;
    final JLabel staff=new JLabel();
    final List<Inventory.Product> products=new ArrayList<>();
    final ReceiptStockSummary balances;
    final JPanel receiptMeta=stack();
    JPanel imagePicker,noteField;
    final ReceiptLineNavigator lineNavigator;
    final JComboBox<String> images=named(new JComboBox<>(),"receipt.images");
    final JPanel editor,tools,comparison;
    final ReviewPanel review;
    JPanel correctionActions; final List<JButton> imageEdits; JButton correctionSave,correctionSubmit,correctionCancel,recover,viewImage;
    final JPanel linePanel=card(new BorderLayout(6,6)),imagePanel=card(new BorderLayout(6,6));
    final JTabbedPane narrow=new JTabbedPane(){
        @Override public Dimension getPreferredSize(){
            Dimension size=super.getPreferredSize();
            Component selected=getSelectedComponent();
            if(selected==null)return size;
            int tallest=0;
            for(int i=0;i<getTabCount();i++)tallest=Math.max(tallest,getComponentAt(i).getPreferredSize().height);
            size.height-=tallest-selected.getPreferredSize().height;
            return size;
        }
    };
    final List<Receipt.Line> lines=new ArrayList<>();final List<Receipt.Slot> slots=new ArrayList<>();
    final Map<String,ReceiptImage> newBytes=new HashMap<>();
    final Set<JButton> editControls=new HashSet<>(),reviewControls=new HashSet<>();
    final JButton discard;
    Receipt.View view;
    String number,saveKey,submitKey,approvalKey,saveInput; boolean small,loading,choosing;
    ReceiptPage(Desktop ui){
        super(ui,"Goods receipts","到货与收货审核");pageSession=ui.session();service=new Receipt(ui.store());recovery=new ReceiptRecovery(ui.store());
        setBorder(BorderFactory.createEmptyBorder(6,16,6,16));
        linePanel.setBorder(BorderFactory.createEmptyBorder(15,18,8,18));
        ((BorderLayout)getLayout()).setVgap(4);
        pageTitle.setFont(pageTitle.getFont().deriveFont(19f));
        JPanel headingRow=new JPanel(new BorderLayout(14,0));
        headingRow.setOpaque(false);
        // The notice shares a constant-height title row, including when the receipt is scrolled.
        int headingHeight=Math.max(pageTitle.getPreferredSize().height+4,32);
        headingRow.setPreferredSize(new Dimension(0,headingHeight));
        headingRow.add(pageTitle,BorderLayout.WEST);
        headingRow.add(ui.receiptNoticeSlot(),BorderLayout.CENTER);
        add(headingRow,BorderLayout.NORTH);
        boolean clerk=ui.actor().role().equals("CLERK"),manager=ui.actor().role().equals("MANAGER");
        if(!clerk)queue.addItem("PENDING_REVIEW");if(clerk||manager)queue.addItem("NEEDS_CORRECTION");if(manager)queue.addItem("DRAFT");if(!clerk)queue.addItem("APPROVED");
        // Swing caches the preferred display width of each renderer. Replace it when its labels change.
        ui.language(()->{queue.setRenderer(InventoryPanel.renderer(ui));assignee.setRenderer(InventoryPanel.renderer(ui));});
        JPanel body=new ReceiptBody();
        docs=new DocumentPicker(ui,"receipt.documents",270);
        docs.source(()->service.choices(ui.session(),(String)queue.getSelectedItem()));
        docs.setEditable(true);target=named((JTextField)docs.getEditor().getEditorComponent(),"receipt.id");target.setColumns(13);
        tools=flow();tools.add(queue);tools.add(ui.label("Receipt number","收货单号"));tools.add(docs);openReceipt=action("receipt.open","Open receipt","打开收货单",this::open);tools.add(openReceipt);
        tools.add(action("receipt.refresh","Refresh list","刷新列表",this::refresh));newReceipt=manager?action("receipt.new","Register delivery","登记到货",this::blank):null;if(newReceipt!=null)tools.add(newReceipt);
        ui.language(()->{queue.getAccessibleContext().setAccessibleName(ui.t("Receipt queue","收货队列"));target.getAccessibleContext().setAccessibleName(ui.t("Receipt number","收货单号"));});
        recheck=action("receipt.recheck","Recheck original correction","重新核对原补正单",this::retryCorrection);
        recheck.setVisible(false);tools.add(recheck);
        body.add(tools);body.add(Box.createVerticalStrut(10));
        JPanel meta=new JPanel(new BorderLayout(10,0));meta.setOpaque(false);meta.add(heading("Delivery lines","到货明细"),BorderLayout.WEST);
        JPanel stateSlot=new JPanel(new GridBagLayout());stateSlot.setOpaque(false);stateSlot.add(state);meta.add(stateSlot,BorderLayout.EAST);
        meta.setAlignmentX(Component.LEFT_ALIGNMENT);receiptMeta.add(meta);linePanel.add(receiptMeta,BorderLayout.NORTH);
        table=table("receipt.lines",new String[]{"Product","Barcode","Delivered quantity"},new String[]{"商品","条码","本次到货数量"});
        table.putClientProperty("FlatLaf.style","selectionBackground: #c9e8da; selectionForeground: #113f32; selectionInactiveBackground: #c9e8da; selectionInactiveForeground: #113f32");
        table.getSelectionModel().addListSelectionListener(e->{int row=table.getSelectedRow();if(!e.getValueIsAdjusting()&&row>=0&&row<lines.size()){
            barcode.setText(lines.get(row).barcode());quantity.setText(""+lines.get(row).quantity());refreshBalances(row);}});
        lineNavigator=new ReceiptLineNavigator(ui,table,lines,products);
        JPanel summary=new JPanel(new BorderLayout(8,0));summary.setOpaque(false);
        staff.setForeground(MUTED);summary.add(staff,BorderLayout.CENTER);
        summary.setBorder(BorderFactory.createEmptyBorder(2,0,4,0));summary.setAlignmentX(Component.LEFT_ALIGNMENT);
        receiptMeta.add(summary);linePanel.add(lineNavigator,BorderLayout.CENTER);
        balances=new ReceiptStockSummary(ui);balances.setAlignmentX(Component.LEFT_ALIGNMENT);receiptMeta.add(balances);
        editor=flow();editor.add(entry("Barcode","条码",barcode));editor.add(entry("Delivered units","实到数量",quantity));
        editor.add(edit("receipt.add","Add line","添加行",()->lineEdit(false)));editor.add(edit("receipt.edit","Update selected","修改所选行",()->lineEdit(true)));
        editor.add(edit("receipt.remove","Remove line","移除行",this::removeSelectedLine));
        linePanel.add(editor,BorderLayout.SOUTH);
        JPanel imageTools=new JPanel(new BorderLayout(6,0));imageTools.setOpaque(false);
        JLabel imageTitle=heading("Delivery images","收货票据");imageTools.add(imageTitle,BorderLayout.WEST);
        JPanel imageStatus=new JPanel(new FlowLayout(FlowLayout.TRAILING,5,0));imageStatus.setOpaque(false);
        imageStatus.add(imageState);imagePicker=new JPanel(new BorderLayout());imagePicker.setOpaque(false);
        images.setPrototypeDisplayValue("Image 3");imagePicker.add(images);imageStatus.add(imagePicker);
        imageTools.add(imageStatus,BorderLayout.EAST);
        int imageHeaderHeight=Math.max(images.getPreferredSize().height,imageTitle.getPreferredSize().height);
        imageTools.setPreferredSize(new Dimension(0,imageHeaderHeight));imagePanel.add(imageTools,BorderLayout.NORTH);
        images.addActionListener(e->{
            if(loading)return;
            try{thumbnail();}catch(RuntimeException failure){ui.error(failure);}
        });
        imageEdits=List.of(edit("receipt.addImage","Add image","添加图",()->selectImage(false)),
                edit("receipt.replaceImage","Replace","替换图",()->selectImage(true)),
                edit("receipt.removeImage","Remove","移除图",()->{int i=images.getSelectedIndex();if(i>=0){newBytes.remove(slots.remove(i).id());refreshImages();}}));
        FormRow imageActions=new FormRow();
        imageEdits.forEach(imageActions::add);
        imageActions.addTrailing(viewImage=action("receipt.viewImage","View original","查看原图",this::viewOriginal));
        manifest.setForeground(MUTED);
        JPanel figure=new JPanel();figure.setOpaque(false);
        GroupLayout figureLayout=new GroupLayout(figure);figure.setLayout(figureLayout);
        figureLayout.setHorizontalGroup(figureLayout.createParallelGroup()
                .addComponent(picture,0,GroupLayout.DEFAULT_SIZE,Short.MAX_VALUE)
                .addComponent(imageActions,0,GroupLayout.DEFAULT_SIZE,Short.MAX_VALUE).addComponent(manifest));
        figureLayout.setVerticalGroup(figureLayout.createSequentialGroup()
                .addComponent(picture,0,GroupLayout.DEFAULT_SIZE,GroupLayout.PREFERRED_SIZE)
                .addComponent(imageActions,GroupLayout.PREFERRED_SIZE,GroupLayout.DEFAULT_SIZE,GroupLayout.PREFERRED_SIZE)
                .addComponent(manifest).addGap(0,0,Short.MAX_VALUE));
        imagePanel.add(figure,BorderLayout.CENTER);
        comparison=new JPanel(new BorderLayout()){
            @Override public Dimension getMaximumSize(){return new Dimension(Integer.MAX_VALUE,getPreferredSize().height);}
        };comparison.setOpaque(false);body.add(comparison);
        returnReason.setEditable(false);returnReason.setOpaque(false);returnReason.setLineWrap(true);returnReason.setWrapStyleWord(true);returnReason.setForeground(MUTED);returnReason.setBorder(BorderFactory.createEmptyBorder(8,8,3,8));body.add(returnReason);
        review=new ReviewPanel();review.setVisible(!clerk);
        narrow.setName("receipt.narrow");narrow.addChangeListener(e->{
            if(small&&narrow.isShowing()){comparison.revalidate();SwingUtilities.invokeLater(this::revealNarrowCard);}
        });layoutComparison(false);ui.language(()->{
            if(small&&narrow.getTabCount()==2){narrow.setTitleAt(0,ui.t("Delivery lines","到货明细"));narrow.setTitleAt(1,ui.t("Original images","票据原图"));}
            int selected=table.getSelectedRow();Point position=lineNavigator.position();boolean visible=lineNavigator.selectionInView();
            String code=barcode.getText(),units=quantity.getText();
            if(number!=null&&activeLabel!=null&&target.getText().equals(activeLabel)){
                activeLabel=ui.number(number);target.setText(activeLabel);
            }
            refreshState();refreshLines();refreshImages();
            if(selected>=0&&selected<lines.size())table.setRowSelectionInterval(selected,selected);
            lineNavigator.restorePosition(position,visible);barcode.setText(code);quantity.setText(units);
            review.fitToImageCard();
        });
        imagePanel.addComponentListener(new ComponentAdapter(){public void componentResized(ComponentEvent e){review.fitToImageCard();}});
        addComponentListener(new ComponentAdapter(){public void componentResized(ComponentEvent e){
            layoutComparison(getWidth()<880);lineNavigator.resizeForReceipt(small,getHeight());
            picture.sizeFor(lines.size(),small,getHeight());
        }});
        JPanel correction=flow();correctionActions=correction;noteField=entry("Correction explanation","补正说明",note);correction.add(noteField);correction.add(correctionSave=edit("receipt.save","Save draft / correction","暂存草稿或补正",()->save(false)));
        correction.add(correctionSubmit=edit("receipt.submit","Submit for review","提交审核",this::submit));correction.add(correctionCancel=action("receipt.cancelEdit","Cancel edit","取消编辑",this::cancelEdit));
        discard=action("receipt.discard","Abandon initial draft","放弃初始草稿",()->{if(view!=null&&ui.confirm("Permanently abandon this initial draft?","确认放弃这份未送审草稿？")){service.discardDraft(ui.session(),Store.key(),view.id(),view.version());clearForm(null,true);refresh();}});correction.add(discard);body.add(Box.createVerticalStrut(8));body.add(correction);
        body.add(review);
        historyTools=flow();historyTools.add(historyButton=action("receipt.history","Submitted versions & images","历史版本与原图",this::history));historyTools.add(lookupButton=action("receipt.lookup","Check previous result","查询办理结果",this::lookup));historyTools.add(recover=action("receipt.resume","Resume previous draft","继续上次草稿",this::resume));body.add(historyTools);
        JScrollPane pageScroll=new JScrollPane(body,JScrollPane.VERTICAL_SCROLLBAR_ALWAYS,JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        pageScroll.setBorder(BorderFactory.createEmptyBorder());pageScroll.getVerticalScrollBar().setUnitIncrement(20);
        add(pageScroll,BorderLayout.CENTER);clearForm(null,true);refresh();queue.addActionListener(e->refresh());watch(target,this::actions);actions();
    }
    private static final class StateLabel extends JLabel {
        Color fill=Color.WHITE;
        StateLabel(){setBorder(BorderFactory.createEmptyBorder(4,10,4,10));setFont(getFont().deriveFont(Font.BOLD,14f));setHorizontalAlignment(CENTER);}
        void showState(String text,String status){
            setText(text);
            fill=switch(status){
                case "APPROVED" -> new Color(0xDDF2E7);
                case "NEEDS_CORRECTION" -> new Color(0xFFF0C9);
                default -> new Color(0xE6EFED);
            };
            setForeground(switch(status){
                case "APPROVED" -> GREEN;
                case "NEEDS_CORRECTION" -> new Color(0x755014);
                default -> MUTED;
            });
        }
        @Override protected void paintComponent(Graphics g){
            Graphics2D canvas=(Graphics2D)g.create();try{
                canvas.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                canvas.setColor(fill);canvas.fillRoundRect(0,0,getWidth(),getHeight(),16,16);
            }finally{canvas.dispose();}super.paintComponent(g);
        }
    }
    private JLabel heading(String english,String chinese){
        JLabel caption=ui.label(english,chinese);caption.setFont(caption.getFont().deriveFont(Font.BOLD,19f));caption.setForeground(INK);return caption;
    }
    private static JPanel flow(){return DeskForm.strip();}
    private static final class ReceiptBody extends JPanel implements Scrollable {
        ReceiptBody(){setLayout(new BoxLayout(this,BoxLayout.PAGE_AXIS));setOpaque(false);}
        @Override protected void addImpl(Component child,Object constraints,int index){
            if(child instanceof JComponent section)section.setAlignmentX(LEFT_ALIGNMENT);
            super.addImpl(child,constraints,index);
        }
        public Dimension getPreferredScrollableViewportSize(){return getPreferredSize();}
        public boolean getScrollableTracksViewportWidth(){return true;}
        public boolean getScrollableTracksViewportHeight(){return false;}
        public int getScrollableUnitIncrement(Rectangle r,int axis,int direction){return 20;}
        public int getScrollableBlockIncrement(Rectangle r,int axis,int direction){return Math.max(20,r.height-24);}
    }
    private JButton edit(String id,String en,String zh,Runnable action){var b=action(id,en,zh,action);editControls.add(b);return b;}
    private JButton review(String id,String en,String zh,Runnable action){var b=action(id,en,zh,action);reviewControls.add(b);return b;}
    private final class ReviewPanel extends JPanel {
        private final JLabel opinionLabel=entryLabel("Review opinion","审核意见",opinion);
        private final JLabel assigneeLabel=entryLabel("Correction assigned to","补正经办人",assignee);
        private final JButton sendBack=review("receipt.return","Return for correction","退回补正",ReceiptPage.this::sendBack);
        private final JButton approve=review("receipt.approve","Approve into warehouse","审核通过并入仓",ReceiptPage.this::approve);
        private final GroupLayout layout=new GroupLayout(this);
        private boolean stacked;
        private int trailingGap;

        ReviewPanel(){
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(4,8,4,8));
            primary(approve,1);
            setLayout(layout);
            layout.linkSize(SwingConstants.VERTICAL,opinion,assignee,sendBack,approve);
            arrange(false,0);
        }
        private void fitToImageCard(){
            int gap=0;
            boolean compact=small;
            if(!small && imagePanel.getWidth()>0){
                int width=sendBack.getPreferredSize().width+8+approve.getPreferredSize().width;
                int center=SwingUtilities.convertPoint(imagePanel,imagePanel.getWidth()/2,0,this).x;
                int left=center-width/2;
                gap=getWidth()-getInsets().right-left-width;
                int minimumFields=opinionLabel.getPreferredSize().width+assignee.getPreferredSize().width+16;
                compact=gap<0 || left<getInsets().left+minimumFields;
                if(compact)gap=0;
            }
            if(compact!=stacked || gap!=trailingGap)arrange(compact,gap);
        }
        @Override public void doLayout(){
            fitToImageCard();
            super.doLayout();
        }
        private void arrange(boolean compact,int gap){
            stacked=compact;
            trailingGap=gap;
            var fieldColumns=layout.createSequentialGroup()
                    .addGroup(layout.createParallelGroup().addComponent(opinionLabel).addComponent(opinion,0,GroupLayout.PREFERRED_SIZE,GroupLayout.PREFERRED_SIZE))
                    .addGap(8)
                    .addGroup(layout.createParallelGroup().addComponent(assigneeLabel).addComponent(assignee,GroupLayout.PREFERRED_SIZE,GroupLayout.DEFAULT_SIZE,GroupLayout.PREFERRED_SIZE));
            var actionColumns=layout.createSequentialGroup().addComponent(sendBack).addGap(8).addComponent(approve);
            var labels=layout.createParallelGroup(GroupLayout.Alignment.BASELINE).addComponent(opinionLabel).addComponent(assigneeLabel);
            var fields=layout.createParallelGroup().addComponent(opinion).addComponent(assignee);
            var actions=layout.createParallelGroup().addComponent(sendBack).addComponent(approve);
            var columns=layout.createSequentialGroup();
            var rows=layout.createSequentialGroup().addGroup(labels).addGap(3);
            if(compact){
                columns.addGroup(layout.createParallelGroup().addGroup(fieldColumns).addGroup(actionColumns))
                        .addGap(0,0,Short.MAX_VALUE);
                rows.addGroup(fields).addGap(6).addGroup(actions);
            }else{
                columns.addGroup(fieldColumns).addGap(8,8,Short.MAX_VALUE).addGroup(actionColumns).addGap(gap);
                rows.addGroup(layout.createParallelGroup().addGroup(fields).addGroup(actions));
            }
            layout.setHorizontalGroup(columns);
            layout.setVerticalGroup(rows);
            revalidate();
        }
    }
    private void revealNarrowCard(){
        if(!small||!narrow.isShowing())return;
        JViewport viewport=(JViewport)SwingUtilities.getAncestorOfClass(JViewport.class,narrow);
        if(viewport!=null){
            Component page=viewport.getView();
            int top=SwingUtilities.convertPoint(narrow,0,0,page).y;
            int limit=Math.max(0,page.getHeight()-viewport.getExtentSize().height);
            viewport.setViewPosition(new Point(viewport.getViewPosition().x,Math.min(top,limit)));
        }
        if(narrow.getSelectedComponent()==linePanel)lineNavigator.revealSelection();
    }
    private void layoutComparison(boolean compact){
        if(comparison.getComponentCount()>0 && compact==small)return;
        small=compact;imageState.setVisible(small);comparison.removeAll();narrow.removeAll();
        if(small){
            narrow.addTab(ui.t("Delivery lines","到货明细"),linePanel);
            narrow.addTab(ui.t("Original images","票据原图"),imagePanel);comparison.add(narrow);
        }else{
            JPanel side=new JPanel(new GridBagLayout());side.setOpaque(false);
            GridBagConstraints g=new GridBagConstraints();g.fill=GridBagConstraints.BOTH;g.weighty=1;
            g.weightx=.59;g.insets=new Insets(0,0,0,6);side.add(wideColumn(linePanel),g);
            g.weightx=.41;g.insets=new Insets(0,6,0,0);side.add(wideColumn(imagePanel),g);comparison.add(side);
        }
        review.fitToImageCard();comparison.revalidate();comparison.repaint();
    }
    private JPanel wideColumn(JPanel card){
        JPanel column=new JPanel(new BorderLayout()){
            @Override public Dimension getPreferredSize(){
                int height=super.getPreferredSize().height;
                if(card==imagePanel && lines.size()>=ReceiptLineNavigator.SEARCH_THRESHOLD){
                    // Fit the large preview to a full table viewport at this window height.
                    int fullTable=linePanel.getPreferredSize().height+lineNavigator.unusedRowSpace();
                    height=Math.min(height,fullTable);
                }
                return new Dimension(0,height);
            }
            @Override public Dimension getMinimumSize(){return new Dimension(0,super.getMinimumSize().height);}
        };
        column.setOpaque(false);column.add(card,BorderLayout.CENTER);return column;
    }
    private boolean editingCorrection(){
        return view!=null && Receipt.corrector(ui.actor(),view);
    }

    void refresh(){
        if(suspended!=null){retryCorrection();return;}
        String newDeliveryLabel=view==null && number!=null && !choosing?target.getText():null;
        List<DocumentChoice> candidates;
        try{candidates=service.choices(ui.session(),(String)queue.getSelectedItem());docs.replace(candidates);}
        catch(RuntimeException unavailable){
            docs.replace(List.of());
            if(editingCorrection()){
                requireCurrentCorrection(view);
                target.setText(activeLabel);
                ui.numberedMessage("List unavailable. Still editing receipt ","暂时无法刷新列表，仍在办理收货单 ",activeLabel);
            }else{clearForm(null,true);throw unavailable;}
            return;
        }
        if(editingCorrection()){
            requireCurrentCorrection(view);
            target.setText(activeLabel);
            ui.numberedMessage("List refreshed. Still editing receipt ","列表已刷新，仍在办理收货单 ",activeLabel);
            return;
        }
        boolean same=view!=null && candidates.stream().anyMatch(c->c.id().equals(view.id()));
        if(same){load(number);checkPending(number,false);}
        else {
            if(view!=null)clearForm(null,true);
            docs.setSelectedItem(null);
            target.setText(newDeliveryLabel==null?"":newDeliveryLabel);
            choosing=newDeliveryLabel==null;
            refreshState();actions();
        }
    }

    void open(){
        if(suspended!=null){retryCorrection();return;}
        String entered=target.getText().trim();
        if(editingCorrection() && (entered.equals(activeLabel)||entered.equals(view.id()))){
            requireCurrentCorrection(view);
            target.setText(activeLabel);
            ui.numberedMessage("Correction checked. Still editing receipt ","已核对，仍在办理收货单 ",activeLabel);
            checkPending(number,false);
            return;
        }
        Receipt.View requested;
        try{requested=service.open(ui.session(),ui.store().internalNumber(entered));}
        catch(RuntimeException unavailable){
            if(editingCorrection()){
                requireCurrentCorrection(view);
                target.setText(activeLabel);
                ui.numberedMessage("Could not open that receipt. Still editing receipt ",
                        "未能打开该收货单，仍在办理收货单 ",activeLabel);
            }else{
                String typed=target.getText();clearForm(null,true);target.setText(typed);
                ui.message("Could not open that receipt. This account cannot view it.","未能打开该收货单，当前账号无法查看。");
            }
            return;
        }
        if(editingCorrection() && requested.id().equals(view.id())){
            requireCurrentCorrection(view);
            target.setText(activeLabel);
            ui.numberedMessage("Correction checked. Still editing receipt ","已核对，仍在办理收货单 ",activeLabel);
            checkPending(number,false);return;
        }
        showReceipt(requested);ui.message(" "," ");checkPending(number,false);
    }

    private void requireCurrentCorrection(Receipt.View original){
        Receipt.CorrectionState state;
        try{
            state=pageSession.equals(ui.session())
                    ? service.checkCorrection(pageSession,original.id(),original.round(),original.version())
                    : Receipt.CorrectionState.ENDED;
        }catch(SecurityException denied){state=Receipt.CorrectionState.ENDED;}
        catch(RuntimeException unavailable){
            ui.operatorError(unavailable,"Could not check this correction.","暂时无法核对本次补正。");
            if(suspended==null)suspended=new CorrectionEdits(original,form(),Map.copyOf(newBytes),table.getSelectedRow(),
                    images.getSelectedIndex(),barcode.getText(),quantity.getText(),lineNavigator.position());
            hideCorrection();
            throw verificationUnavailable();
        }
        if(state==Receipt.CorrectionState.CURRENT)return;
        String previousLabel=activeLabel;
        clearForm(null,true);
        reloadAvailableChoices();
        if(state==Receipt.CorrectionState.UPDATED){
            target.setText(previousLabel);
            throw new IllegalStateException("The original receipt was updated. Open it again for the latest version. / 原收货单已更新，请重新打开当前版本。");
        }
        target.setText("");
        throw new SecurityException("This receipt is no longer available for correction. You cannot view the previous round. / 原单已不能继续补正，无权查看原回合。");
    }

    private void reloadAvailableChoices(){
        try{docs.replace(service.choices(ui.session(),(String)queue.getSelectedItem()));}
        catch(RuntimeException unavailable){docs.replace(List.of());}
    }

    private static IllegalStateException verificationUnavailable(){
        return new IllegalStateException("Cannot verify this correction right now. Recheck the original correction. / 暂时无法核对，请重新核对原补正单。");
    }

    private void hideCorrection(){
        docs.replace(List.of());
        resetVisible(null,true);
    }

    private void retryCorrection(){
        var edits=suspended;
        if(edits==null)return;
        requireCurrentCorrection(edits.original());
        try{
            reloadAvailableChoices();
            view=edits.original();number=view.id();choosing=false;target.setText(activeLabel);
            lines.addAll(edits.form().lines());slots.addAll(edits.form().images());newBytes.putAll(edits.originals());
            note.setText(edits.form().note());
            refreshLines();refreshImages(edits.slot());refreshState();
            if(edits.row()>=0)table.setRowSelectionInterval(edits.row(),edits.row());else table.clearSelection();
            barcode.setText(edits.barcodeText());quantity.setText(edits.quantityText());
            lineNavigator.restorePosition(edits.linePosition(),false);
        }catch(RuntimeException unavailable){
            // Keep the isolated copy if a product or an image cannot be read during restoration.
            if(suspended==null)throw unavailable;
            hideCorrection();throw verificationUnavailable();
        }
        suspended=null;actions();
        ui.numberedMessage("Correction checked. Still editing receipt ","已核对，仍在办理收货单 ",activeLabel);
    }

    void load(String id){load(id,false);}
    private void load(String id,boolean keepSameVersion){
        Receipt.View next;
        try{next=service.open(ui.session(),id);}
        catch(RuntimeException unavailable){String typed=target.getText();clearForm(null,true);target.setText(typed);throw unavailable;}
        // A readback of the displayed version leaves the in-progress comparison and scroll position intact.
        if(keepSameVersion && next.equals(view))return;
        showReceipt(next);
    }

    private void showReceipt(Receipt.View next){
        suspended=null;choosing=false;
        if(!next.id().equals(number)){pending=null;lookupOnly=false;lineNavigator.reset();}
        view=next;number=next.id();activeLabel=ui.number(number);
        target.setText(activeLabel);target.setCaretPosition(0);
        lines.clear();lines.addAll(view.form().lines());slots.clear();slots.addAll(view.form().images());
        newBytes.clear();note.setText(view.form().note());opinion.setText("");clearKeys();redraw();
    }
    private void cancelEdit(){
        String[] options={ui.t("Discard changes","放弃修改"),ui.t("Keep editing","继续编辑")};
        int choice=JOptionPane.showOptionDialog(this,ui.t("Discard unsaved changes?","放弃未保存的修改？"),
                ui.t("Cancel edit","取消编辑"),JOptionPane.YES_NO_OPTION,JOptionPane.QUESTION_MESSAGE,null,options,options[1]);
        if(choice==0){if(view!=null)load(view.id());else clearForm(null,true);}
    }
    void blank(){clearForm(ui.store().number("RCV"),false);}
    void endSession(){clearForm(null,true);docs.replace(List.of());}
    private void clearForm(String targetId,boolean browsing){
        suspended=null;activeLabel=null;pending=null;lookupOnly=false;clearKeys();resetVisible(targetId,browsing);
    }
    private void resetVisible(String targetId,boolean browsing){
        choosing=browsing;view=null;number=targetId;if(targetId!=null)activeLabel=ui.number(targetId);target.setText(targetId==null?"":activeLabel);lines.clear();slots.clear();newBytes.clear();
        lineNavigator.reset();for(var x:List.of(barcode,quantity,note,opinion))x.setText("");returnReason.setText("");
        redraw();
    }
    void clearKeys(){saveKey=null;saveInput=null;submitKey=Store.key();approvalKey=Store.key();}
    void redraw(){refreshLines();refreshImages();refreshState();actions();}
    void actions(){
        boolean held=suspended!=null;
        recheck.setVisible(held);historyTools.setVisible(!held);docs.setEnabled(!held);queue.setEnabled(!held);
        boolean hasNumber=!target.getText().isBlank();
        openReceipt.setEnabled(!held&&hasNumber);historyButton.setEnabled(!held&&view!=null&&Objects.equals(target.getText(),activeLabel));
        lookupButton.setEnabled(!held&&hasNumber);if(newReceipt!=null)newReceipt.setEnabled(!held);
        boolean active=!held && number!=null && target.getText().trim().equals(activeLabel);boolean canEdit=active && !choosing && (view==null?ui.actor().role().equals("MANAGER"):view.status().equals("DRAFT")&&view.registrar().equals(ui.actor().id())||Receipt.corrector(ui.actor(),view));
        editControls.forEach(b->b.setEnabled(canEdit&&!lookupOnly));barcode.setEnabled(canEdit);quantity.setEnabled(canEdit);note.setEnabled(canEdit);
        boolean canReview=active&&view!=null&&view.status().equals("PENDING_REVIEW")&&!ui.actor().role().equals("CLERK");reviewControls.forEach(b->b.setEnabled(canReview&&!lookupOnly));
        editor.setVisible(canEdit);imageEdits.forEach(button->button.setVisible(canEdit));correctionSave.setVisible(canEdit);correctionSubmit.setVisible(canEdit);correctionCancel.setVisible(canEdit);note.setEnabled(true);note.setEditable(canEdit);noteField.setVisible(canEdit||!note.getText().isBlank());correctionActions.setVisible(canEdit||!note.getText().isBlank());review.setVisible(canReview);if(recover!=null)recover.setVisible(!held&&pending!=null&&pending.form()!=null&&!lookupOnly);
        if(discard!=null)discard.setEnabled(active&&!lookupOnly);if(discard!=null)discard.setVisible(active&&view!=null&&view.status().equals("DRAFT")&&view.registrar().equals(ui.actor().id()));}
    void refreshState(){
        String status=view==null?"":view.status();String label=view==null?(!choosing&&ui.actor().role().equals("MANAGER")?ui.t("New delivery","新到货"):ui.t("No receipt selected","尚未选择收货单")):InventoryPanel.status(ui,status);
        state.showState(label,status);imageState.showState(label,status);
        returnReason.setVisible(view!=null && view.opinion()!=null);
        if(view==null){staff.setText("");return;}
        staff.setText(ui.t("Receipt no. ","收货单号 ")+ui.number(view.id())+"  ·  "+view.registrationDay()
                +"  ·  "+ui.t("Registered by ","登记人 ")+InventoryPanel.status(ui,view.registrar()));
        if(view.opinion()!=null){
            String submitted=view.formVersion()!=view.version()?ui.t("Last submitted lines and images · ","上次送审明细与票据 · "):"";
            returnReason.setText(submitted+ui.t("Returned to ","退回给 ")+InventoryPanel.status(ui,Objects.toString(view.assigned(),view.registrar()))+"   ·   "+view.opinion());
        }
    }
    void lineEdit(boolean replace){String code=barcode.getText().trim();int q=quantity(quantity.getText());var p=ui.inventory.products(ui.session(),code);
        if(p.stream().noneMatch(i->i.barcode().equals(code)))throw new IllegalArgumentException("Unknown barcode / 条码不存在");
        int index=table.getSelectedRow();if(replace&&index<0)throw new IllegalArgumentException("Select the line to update / 请选择需要修改的明细行");
        var l=new Receipt.Line(replace?lines.get(index).id():ui.store().number("RL"),code,q);if(replace)lines.set(index,l);else lines.add(l);
        refreshLines();lineNavigator.select(replace?index:lines.size()-1);}
    private void removeSelectedLine(){
        int row=table.getSelectedRow();
        if(row<0)return;
        lines.remove(row);refreshLines();
        if(lines.isEmpty()){barcode.setText("");quantity.setText("");}
        else lineNavigator.select(Math.min(row,lines.size()-1));
    }
    void refreshLines(){
        picture.sizeFor(lines.size(),small,getHeight());
        products.clear();List<Object[]> items=new ArrayList<>();
        Map<String,Inventory.Product> byBarcode=lines.isEmpty()?Map.of():ui.inventory.productsByBarcode(ui.session(),lines.stream().map(Receipt.Line::barcode).toList());
        for(var l:lines){
            var product=byBarcode.get(l.barcode());
            products.add(product);
            items.add(new Object[]{product==null?"":product.displayName(ui.isChinese()),l.barcode(),product==null?String.valueOf(l.quantity()):product.displayQuantity(l.quantity(),ui.isChinese())});
        }
        rows(table,items);refreshBalances(table.getSelectedRow());lineNavigator.resizeForReceipt(small,getHeight());
        if(!items.isEmpty()&&view!=null)lineNavigator.select(0);
    }
    private void refreshBalances(int row){
        balances.display(row<0||row>=products.size()?null:products.get(row));
    }
    void selectImage(boolean replace){int i=images.getSelectedIndex();if(replace&&i<0)throw new IllegalArgumentException("Select an image / 请先选择票据");
        if(!replace&&slots.size()>=3)throw new IllegalArgumentException("At most three images / 最多三张票据");
        var choose=new ReceiptFileChooser(ui);
        if(choose.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION)return;
        try{ReceiptImage image=ReceiptImage.select(choose.getSelectedFile().toPath());String id=replace?slots.get(i).id():Store.id("IMG");int version=1;
            if(replace&&view!=null)version=view.form().images().stream().filter(s->s.id().equals(id)).mapToInt(Receipt.Slot::version).findFirst().orElse(0)+1;
            var ref=Receipt.Slot.selected(id,version,image);if(replace)slots.set(i,ref);else slots.add(ref);newBytes.put(id,image);refreshImages();images.setSelectedIndex(replace?i:slots.size()-1);
        }catch(IOException e){throw new IllegalArgumentException("Cannot read image / 无法读取图片 "+choose.getSelectedFile().getName(),e);}}
    void refreshImages(){refreshImages(images.getSelectedIndex());}
    private void refreshImages(int selected){loading=true;images.removeAllItems();int i=0;for(var s:slots)images.addItem(ui.t("Image ","票据 ")+(++i));if(!slots.isEmpty())images.setSelectedIndex(Math.max(0,Math.min(selected,slots.size()-1)));loading=false;thumbnail();}
    byte[] image(int i){
        if(editingCorrection())requireCurrentCorrection(view);
        var slot=slots.get(i);var selected=newBytes.get(slot.id());
        if(selected!=null){
            if(view!=null && !editingCorrection()){
                var current=service.open(ui.session(),view.id());
                if(current.version()!=view.version())throw new IllegalStateException("Receipt changed. Reopen it to continue. / 收货单已更新，请重新打开。");
                Receipt.editAccess(ui.store().resolve(ui.session()),current,view.round());
            }else if(view==null && !ui.store().resolve(ui.session()).role().equals("MANAGER")){
                throw new SecurityException("This account cannot view this receipt / 当前账号无权查看该收货单");
            }
            return selected.bytes();
        }
        if(view==null)throw new IllegalArgumentException("Image unavailable / 图片不可用");int index=view.form().images().indexOf(slot);if(index<0)throw new IllegalArgumentException("Select the matching original / 请重新选择对应的原图");
        return service.readImage(ui.session(),view.id(),view.formVersion(),index+1);}
    void thumbnail(){
        int i=images.getSelectedIndex();boolean available=i>=0&&(newBytes.containsKey(slots.get(i).id())||view!=null&&view.form().images().contains(slots.get(i)));
        imagePicker.setVisible(slots.size()>1);viewImage.setEnabled(available);
        try {picture.display(available?image(i):null);}
        catch(RuntimeException ex){picture.display(null);viewImage.setEnabled(false);throw ex;}
        picture.setText(i<0?ui.t("No supporting images","未附票据"):"");
        manifest.setText(i<0?"":(newBytes.containsKey(slots.get(i).id())?ui.t("Selected · awaiting save","已选择，待暂存"):available?ui.t("Saved original","已保存原图"):ui.t("Reselect the original image","请重新选择原图")));
    }
    void viewOriginal(){
        int first=images.getSelectedIndex();
        if(first<0)return;
        try{
            int last=ReceiptImageViewer.showOriginal(this,slots.size(),first,this::image);
            if(last!=first)images.setSelectedIndex(last);
            if(small && table.getSelectedRow()>=0)narrow.setSelectedComponent(linePanel);
        }catch(RuntimeException ex){picture.display(null);throw ex;}
    }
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
        ui.success(imagesChanged?"Image saved with draft. Receipt awaiting submission.":"Draft saved.",imagesChanged?"票据已暂存、收货单待提交":"草稿已保存");}
    void submit(){save(true);if(pending!=null&&!pending.kind().matches("RECEIPT_(RE)?SUBMIT"))return;String id=number;try{service.submit(ui.session(),submitKey,id,view.version(),view.round());}catch(RuntimeException failure){checkPending(id,true);throw failure;}pending=null;
        if(ui.actor().role().equals("CLERK")){clearForm(null,true);refresh();}else load(id);ui.numberedSuccess("Pending review · ","已提交待审 · ",ui.number(id));}
    void sendBack(){String who=(String)assignee.getSelectedItem();service.returnForCorrection(ui.session(),Store.key(),number,view.version(),opinion.getText(),"REGISTRAR".equals(who)?null:who);load(number);ui.numberedSuccess("Returned for correction · ","已退回补正 · ",ui.number(number));}
    void approve(){String id=number;try{service.approve(ui.session(),approvalKey,id,view.version(),opinion.getText());}catch(RuntimeException failure){checkPending(id,true);throw failure;}pending=null;load(id);ui.numberedSuccess("Received into warehouse · ","已审核入仓 · ",ui.number(id));}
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
            if(pick>0){
                long version=((Number)entry.get("VERSION")).longValue();
                ReceiptImageViewer.showOriginal(this,saved.images().size(),pick-1,index->service.readImage(ui.session(),id,version,index+1));
            }
        }catch(IOException e){throw new IllegalArgumentException("Cannot read receipt history / 无法读取收货历史",e);}}
    void checkPending(String id,boolean notify){
        ReceiptRecovery.Check check;
        try{check=recovery.lookup(ui.session(),id,null);}
        catch(SecurityException denied){clearForm(null,true);throw denied;}
        pending=null;lookupOnly=false;
        switch(check.status()){
            case "UNKNOWN"->{lookupOnly=true;ui.message("Outcome pending. Query the original result again.","结果待核对，请再次查询原操作。");}
            case "UNPOSTED"->{pending=check;if(check.kind().equals("RECEIPT_APPROVE"))approvalKey=check.key();
                if(check.kind().matches("RECEIPT_(RE)?SUBMIT"))submitKey=check.key();
                ui.numberedMessage("The previous step did not take effect · ","上次操作尚未生效 · ",ui.number(id));}
            case "POSTED"->{if(notify)ui.numberedSuccess("Previous result retrieved · ","已查回办理结果 · ",ui.number(id));}
            default->{if(notify)ui.message("No previous action to recover for this receipt.","此收货单没有需要恢复的办理记录。");}
        }
        actions();
    }
    void lookup(){String id=ui.store().internalNumber(target.getText().trim());checkPending(id,true);
        if(!lookupOnly && (pending==null||pending.version()>0)){load(id,true);checkPending(id,true);}
        if(lookupOnly&&discard!=null)discard.setEnabled(false);
        else if(pending!=null&&pending.version()==0){view=null;number=id;redraw();}
    }
    void resume(){if(pending==null || lookupOnly || pending.form()==null)throw new IllegalArgumentException("Query an unposted draft first / 请先核对尚未保存的草稿请求");
        var f=pending.form();number=pending.target();lines.clear();lines.addAll(f.lines());slots.clear();slots.addAll(f.images());note.setText(f.note());newBytes.clear();
        saveKey=pending.key();saveInput=Store.json(f);redraw();ui.message("Reselect prepared originals using Replace, then save.","请用替换图重新选择当时的原图，然后保存。");}
}

