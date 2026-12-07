package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;

/** Original-sale fields are attached to the view only after the voucher service authorizes disclosure. */
final class AfterSalePage extends DeskForm {
    private final JTextField draft, voucher=field("after.voucher",18);
    private final JTextField qty=field("after.qty",3), reason=field("after.reason",17), disposition=field("after.disposition",18);
    private final JTextField replacement=field("after.replacement",9), outQty=field("after.outQty",3);
    private final JCheckBox opened=new JCheckBox(), quality=new JCheckBox();
    private final JComboBox<String> kind=named(new JComboBox<>(new String[]{"EXCHANGE","REFUND"}),"after.kind");
    private final JTable originals, entered;
    private final JLabel settlement=named(new JLabel(),"after.settlement"), detail=new JLabel(" ");
    private final JTabbedPane tabs=named(new JTabbedPane(),"after.tabs");
    private final JPanel fields=stack(), editActions=strip(), settlementActions=strip();
    private final JButton post, revise, saveDraft, previewDraft, checkSaved;
    private final JLabel photoState=named(new JLabel(),"after.photo.state");
    private List<AfterSaleReview.Attachment> savedPhotos=List.of();
    private String pendingSave;
    private final AfterSaleReviewPanel applications;
    private final List<ReceiptImage> photos=new ArrayList<>();
    private final JComboBox<String> photoList=named(new JComboBox<>(),"after.photos");
    private List<AfterSale.Original> scope=List.of();
    private final List<AfterSale.Surrender> surrenders=new ArrayList<>();
    private final List<AfterSale.Outgoing> outgoing=new ArrayList<>();
    private String id, activeNumber, key, readKey, readVoucher, replaces;
    private long version;
    private AfterSale.Input persisted;
    private AfterSale.Quote quote;
    private boolean completed;

    AfterSalePage(Desktop ui) {
        super(ui,"After-sales","售后");
        JPanel top=strip();
        var drafts=new DocumentPicker(ui,"after.drafts",240);
        drafts.setEditable(true);
        draft=named((JTextField)drafts.getEditor().getEditorComponent(),"after.id");
        drafts.source(()->ui.after.drafts(ui.session()));
        top.add(entry("Find my draft by number","按号查找我的草稿",drafts));
        pageTitle.setName("after.current");
        top.add(action("after.open","Open draft","打开草稿",()->resume(draft.getText().trim(),null)));
        top.add(action("after.new","New after-sales","新售后",()-> {
            if(pendingSave!=null){checkSave();return;}
            if(completed || (surrenders.isEmpty() && photos.isEmpty()) || ui.confirm("Leave this form and open a new case?","离开本表单并办理新售后？"))
                fresh();
        }));
        top.add(action("after.cancel","Cancel draft","取消草稿",this::cancelDraft));
        JPanel page=new JPanel(new BorderLayout(4,6)); page.setOpaque(false);
        page.add(top,BorderLayout.NORTH); page.add(tabs,BorderLayout.CENTER); add(page,BorderLayout.CENTER);

        JPanel reader=card(new BorderLayout(6,6)); JPanel access=strip();
        access.add(entry("Exact sale or sale-line number","精确原单或原行号",voucher));
        access.add(action("after.read","Read original sale","读取原单",()->read(false)));
        access.add(action("after.replay","Check original read","复查原读取",()->read(true)));
        reader.add(access,BorderLayout.NORTH);
        originals=documentTable("after.scope",new String[]{"Sale line","Original sale","Product","Sale date","Sold","Unit price","Discount","Paid","Units left","Value left"},
                new String[]{"原销售行","原单","商品","销售日期","售出","单价","优惠","实付","剩余件数","剩余金额"});
        originals.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        int[] widths={104,110,172,98,62,68,62,66,72,79};
        for(int i=0;i<widths.length;i++) originals.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        right(originals,4,5,6,7,8,9);
        JPanel returned=new JPanel(new BorderLayout()); returned.setOpaque(false);
        returned.add(ui.label("Lines read this time","本次读取范围"),BorderLayout.NORTH);
        returned.add(new JScrollPane(originals),BorderLayout.CENTER); reader.add(returned,BorderLayout.CENTER);
        reader.add(action("after.process","Use selected original line","办理选中原行",()->{
            selectOriginal(); if(quote!=null&&!completed) resetQuote(); tabs.setSelectedIndex(1);
        }),BorderLayout.SOUTH); tabs.addTab("",reader);

        JPanel form=card(new BorderLayout(5,6));
        JPanel first=strip(), second=strip(), third=strip();
        first.add(entry("Action","业务",kind)); qty.setText("1"); first.add(entry("Units returned","交回数量",qty));
        first.add(opened); first.add(quality); opened.setName("after.opened"); quality.setName("after.quality");
        first.add(entry("Reason","原因",reason)); second.add(entry("Actual disposition","交回品实际去向",disposition));
        second.add(entry("Replacement barcode","替代商品条码",replacement));
        outQty.setText("1"); second.add(entry("Units to issue","发出数量",outQty));
        third.add(action("after.add","Add return or exchange","加入退换明细",this::addLine));
        third.add(action("after.more","Add another replacement","追加替代品",this::addReplacement));
        third.add(action("after.remove","Remove selected","移除选中行",this::removeLine));
        fields.add(first); fields.add(second); fields.add(third); form.add(fields,BorderLayout.NORTH);
        entered=documentTable("after.items",new String[]{"Action","Item / line number","Units","Reason","Item goes to","Value","Units / value left"},
                new String[]{"业务","商品／行号","数量","原因","交回品去向","金额","剩余件数／金额"});
        int[] itemWidths={97,240,50,154,164,80,128};
        for(int i=0;i<itemWidths.length;i++) entered.getColumnModel().getColumn(i).setPreferredWidth(itemWidths[i]);
        right(entered,2,5); form.add(new JScrollPane(entered),BorderLayout.CENTER);
        JPanel summary=new JPanel(new BorderLayout(14,4));summary.setOpaque(false);
        saveDraft=action("after.save","Save draft","保存草稿",this::save);
        previewDraft=action("after.preview","Preview settlement","预览结算",this::preview);
        checkSaved=action("after.checkSave","Check original draft save","核对原草稿保存结果",this::checkSave);
        editActions.add(saveDraft);editActions.add(previewDraft);editActions.add(checkSaved);
        JPanel attachments=strip();
        attachments.add(entry("Application photos","申请图片",photoList));
        attachments.add(action("after.photo.add","Add photo","添加照片",this::addPhoto));
        attachments.add(action("after.photo.remove","Remove photo","移除照片",()->{
            int selected=photoList.getSelectedIndex();
            if(selected>=0){photos.remove(selected);refreshPhotos();resetQuote();}
        }));
        attachments.add(action("after.photo.view","Preview photo","预览照片",()->{
            int selected=photoList.getSelectedIndex();
            if(selected>=0){
                var originals=List.copyOf(photos);
                String target=id;long edition=version;var login=ui.session();
                ReceiptImageViewer.showOriginal(this,originals.size(),selected,i->{
                    ui.after.checkDraftAccess(login,target,edition);
                    return originals.get(i).bytes();
                });
            }
        }));
        fields.add(attachments);fields.add(photoState);
        summary.add(editActions,BorderLayout.NORTH);
        settlement.setForeground(GREEN); settlement.setFont(settlement.getFont().deriveFont(Font.BOLD,24f));
        JPanel totals=new JPanel(new GridLayout(0,1,0,3));totals.setOpaque(false);totals.add(settlement);totals.add(detail);
        summary.add(totals,BorderLayout.CENTER);
        revise=action("after.edit","Edit items","修改明细",this::resetQuote);settlementActions.add(revise);
        post=action("after.submit","Submit for manager review","提交店长审核",this::submit); primary(post);settlementActions.add(post);
        summary.add(settlementActions,BorderLayout.SOUTH);
        form.add(summary,BorderLayout.SOUTH);
        tabs.addTab("",form);
        applications=new AfterSaleReviewPanel(ui,target->{
            resume(target,null);tabs.setSelectedIndex(1);
        });
        tabs.addTab("",applications);
        tabs.addChangeListener(e->{
            boolean review=tabs.getSelectedIndex()==2;
            top.setVisible(!review && ui.actor().role().equals("CLERK"));
            showCurrent();
            if(review)applications.refresh();
        });

        ui.language(()->{
            kind.setRenderer(new DefaultListCellRenderer(){
                @Override public Component getListCellRendererComponent(JList<?> l,Object v,int i,boolean s,boolean f){
                    super.getListCellRendererComponent(l,v,i,s,f);
                    setText("EXCHANGE".equals(v)?AfterSalePage.this.ui.t("Exchange","换货")
                            :AfterSalePage.this.ui.t("Return","退货"));return this;
                }
            });
            tabs.setTitleAt(0,ui.t("Process with voucher","凭证办理"));
            tabs.setTitleAt(1,ui.t("Items and settlement","明细与结算"));
            tabs.setTitleAt(2,ui.t("Review and counter","审核与柜台交付"));
            opened.setText(ui.t("Opened","已开封")); quality.setText(ui.t("Quality issue","质量问题"));

            if(originals!=null)showScope();update();showCurrent();
        });
        boolean clerk=ui.actor().role().equals("CLERK");
        top.setVisible(clerk);tabs.setEnabledAt(0,clerk);tabs.setEnabledAt(1,clerk);
        if(clerk)fresh();else tabs.setSelectedIndex(2);
    }
    private AfterSale.Input input() {return new AfterSale.Input(List.copyOf(surrenders),List.copyOf(outgoing));}
    private void fresh(){resetForm(ui.store().number("AS"));}
    private void showCurrent(){
        if(tabs.getSelectedIndex()==2){
            pageTitle.setText(ui.t("Review and counter","审核与柜台交付"));
            return;
        }
        if(id!=null){
            String previous=activeNumber;
            activeNumber=ui.number(id);
            if(draft.getText().equals(previous))draft.setText(activeNumber);
            pageTitle.setText(ui.t("After-sales · ","当前售后单 · ")+activeNumber);
        }
    }
    private void resetForm(String target){
        activeNumber=ui.number(target);id=target;version=0;key=Store.key();replaces=null;readKey=null;readVoucher=null;
        pendingSave=null;savedPhotos=List.of();persisted=null;completed=false;scope=List.of();surrenders.clear();outgoing.clear();
        photos.clear();refreshPhotos();
        opened.setSelected(false);quality.setSelected(false);kind.setSelectedItem("EXCHANGE");qty.setText("1");outQty.setText("1");
        reason.setText("");disposition.setText("");replacement.setText("");voucher.setText("");draft.setText(activeNumber);
        tabs.setSelectedIndex(0); resetQuote(); showScope(); showCurrent();
    }
    void closePostedTarget(String target){ if(!completed && target.equals(id)) fresh(); }
    void resume(String target,String previous){
        if(pendingSave!=null){checkSave();return;}
        AfterSale.Draft saved;
        List<AfterSale.Outgoing> issues;
        String savedRead;
        List<AfterSale.Original> disclosed;
        try{
            saved=ui.after.draft(ui.session(),ui.store().internalNumber(target));
            var keys=ui.after.readKeys(ui.session(),saved.id());
            savedRead=keys.isEmpty()?null:keys.get(keys.size()-1);
            disclosed=savedRead==null?List.of():ui.after.disclose(ui.session(),saved.id(),savedRead);
            issues=restoredIssues(saved);
        }catch(RuntimeException unavailable){
            draft.setText(activeNumber);
            var error=ui.operatorError(unavailable,"Could not open that draft.","未能打开该草稿。");
            ui.numberedMessage(error[0]+" · Current after-sales number: ",error[1]+" · 当前售后单号：",activeNumber);
            return;
        }
        resetForm(saved.id());version=saved.version();persisted=saved.input();replaces=previous;
        photos.addAll(saved.images());savedPhotos=AfterSaleReview.manifest(photos);refreshPhotos();
        surrenders.addAll(persisted.surrenders());outgoing.addAll(issues);readKey=savedRead;scope=disclosed;
        if(!scope.isEmpty())voucher.setText(ui.number(scope.get(0).saleId()));
        showScope();resetQuote();
        ui.numberedMessage("Saved draft opened · ","已打开保存的草稿 · ",ui.number(id));
    }
    private List<AfterSale.Outgoing> restoredIssues(AfterSale.Draft saved){
        var returns=saved.input().surrenders();
        var issues=new ArrayList<>(saved.input().outgoing());
        if(returns.stream().noneMatch(AfterSale.Surrender::quality))return issues;
        // Older drafts could save a separately added issue without its link. Resolve a unique pair
        // in the form only. A changed draft still goes through the normal preview and save steps.
        for(int i=0;i<issues.size();i++){
            var issue=issues.get(i);
            if(issue.qualityLineId()!=null)continue;
            long sameIssues=issues.stream().filter(o->o.qualityLineId()==null && java.util.Objects.equals(o.barcode(),issue.barcode())
                    && o.quantity()==issue.quantity()).count();
            if(sameIssues!=1)continue;
            var matches=ui.after.matchingQualityLines(ui.session(),saved.id(),saved.version(),new AfterSale.Input(returns,issues),issue.barcode(),issue.quantity());
            if(matches.size()==1)issues.set(i,new AfterSale.Outgoing(issue.lineId(),issue.barcode(),issue.quantity(),matches.get(0)));
        }
        return issues;
    }
    private void read(boolean replay){
        if(completed) throw new IllegalStateException("Open a new draft. / 请办理新售后。");
        scope=List.of();showScope();
        String exact=ui.store().internalNumber(voucher.getText().trim());
        if(replay && readKey==null) throw new IllegalStateException("No read to check. / 没有可复查的读取。");
        if(!replay){ readKey=Store.key();readVoucher=exact; }
        try{
            scope=replay && readVoucher==null?ui.after.disclose(ui.session(),id,readKey):
                    ui.after.readOriginal(ui.session(),id,replay?readVoucher:exact,List.of(),readKey);
            AfterSale.Draft saved=ui.after.draft(ui.session(),id);
            if(version>0 && saved.version()!=version){
                scope=List.of();showScope();
                ui.numberedMessage("Draft updated. Open its latest saved version · ","草稿已更新，请重开当前版本 · ",ui.number(id));
                return;
            }
            version=saved.version();persisted=saved.input();showScope();
            ui.message("Receipt checked. Select an item to continue.","已核对凭证，请选择要办理的商品。");
        }catch(RuntimeException failure){
            ui.message("Read incomplete. Check the receipt and try again.","读取未完成，请核对凭证后重试。");
        }
    }
    private static String saleDay(String instant) {
        return java.time.Instant.parse(instant).atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDate().toString();
    }
    private void showScope(){
        List<Object[]> data=new ArrayList<>();
        for(var line:scope) data.add(new Object[]{ui.number(line.lineId()),ui.number(line.saleId()),line.displayName(ui.isChinese()),saleDay(line.soldAt()),
                line.quantity(),money(line.unitPrice()),money(line.discount()),money(line.paid()),line.remaining(),money(line.remainingAmount())});
        int selected=originals.getSelectedRow();rows(originals,data);
        if(!data.isEmpty()){int r=Math.max(0,Math.min(data.size()-1,selected));originals.setRowSelectionInterval(r,r);}
    }
    private AfterSale.Original selectOriginal(){
        int row=originals.getSelectedRow();
        if(row<0 || row>=scope.size()) throw new IllegalStateException("Read and select an original line. / 请读取并选中一条原销售行。");
        return scope.get(row);
    }
    private void addLine(){
        if(completed)return;
        var line=selectOriginal();
        String k=String.valueOf(kind.getSelectedItem()), lineId=ui.store().number("AL");
        int units=quantity(qty.getText());String why=reason.getText(),where=disposition.getText();
        if(where.isBlank() || (!quality.isSelected() && why.isBlank()))
            throw new IllegalArgumentException("Enter the reason and actual disposition. / 请填写具体原因与交回品实际去向。");
        AfterSale.Outgoing issue=null;
        if(k.equals("EXCHANGE") && !replacement.getText().isBlank()){
            String barcode=replacement.getText().trim();int issued=quantity(outQty.getText());

            boolean paired=quality.isSelected()&&barcode.equals(line.barcode())&&issued==units;
            issue=new AfterSale.Outgoing(ui.store().number("OUT"),barcode,issued,paired?lineId:null);
        }
        surrenders.add(new AfterSale.Surrender(lineId,line.lineId(),k,units,opened.isSelected(),
                quality.isSelected(),why,where));if(issue!=null)outgoing.add(issue);resetQuote();
    }
    private void addReplacement(){
        if(completed)return;
        String code=replacement.getText().trim();int units=quantity(outQty.getText());
        List<String> matches=surrenders.isEmpty()?List.of():ui.after.matchingQualityLines(ui.session(),id,version,input(),code,units);
        String pair=null;
        if(matches.size()==1)pair=matches.get(0);
        else if(matches.size()>1){
            int row=entered.getSelectedRow();
            if(row<0 || row>=surrenders.size() || !matches.contains(surrenders.get(row).lineId()))
                throw new IllegalArgumentException("Select the matching returned item in the table, then add the replacement / 请在下表选中对应的质量换货明细，再追加替代品");
            pair=surrenders.get(row).lineId();
        }
        outgoing.add(new AfterSale.Outgoing(ui.store().number("OUT"),code,units,pair));resetQuote();
    }
    private void removeLine(){
        if(completed)return;int row=entered.getSelectedRow();if(row<0)return;
        if(row<surrenders.size()){var removed=surrenders.remove(row);outgoing.removeIf(x->removed.lineId().equals(x.qualityLineId()));}
        else outgoing.remove(row-surrenders.size());resetQuote();
    }
    private void resetQuote(){quote=null;key=Store.key();update();}
    private void save(){
        if(completed)return;
        AfterSale.Input now=input();
        if(pendingSave!=null){checkSave();return;}
        if(version==0 || !now.equals(persisted) || !savedPhotos.equals(AfterSaleReview.manifest(photos))){
            pendingSave=Store.key();
            try{
                ui.after.saveDraft(ui.session(),id,version,now,List.copyOf(photos),pendingSave);
            }catch(RuntimeException uncertain){
                checkSave();return;
            }
            pendingSave=null;version++;persisted=now;savedPhotos=AfterSaleReview.manifest(photos);resetQuote();
        }
        ui.numberedMessage("Draft saved · ","草稿已保存 · ",ui.number(id));
    }
    private void checkSave(){
        if(pendingSave==null)return;
        AfterSale.DraftSaveReceipt receipt;
        try{
            var original=ui.after.draftSaveReceipt(ui.session(),id,pendingSave);
            if(original.isEmpty()){
                pendingSave=null;update();
                ui.numberedMessage("Draft save failed. Reopen to read the last saved version · ",
                        "草稿保存失败，重开可读取上次成功版本 · ",ui.number(id));return;
            }
            receipt=original.get();
        }catch(RuntimeException unavailable){
            update();ui.numberedMessage("Draft save awaiting verification · ","草稿保存结果待核对 · ",ui.number(id));return;
        }
        pendingSave=null;
        String en="Original save found · v"+receipt.savedVersion();
        String zh="已查回原草稿保存结果 · 第 "+receipt.savedVersion()+" 版";
        var current=receipt.currentDraft();
        if(current!=null){
            version=current.version();persisted=current.input();
            surrenders.clear();surrenders.addAll(persisted.surrenders());
            outgoing.clear();outgoing.addAll(persisted.outgoing());
            photos.clear();photos.addAll(current.images());savedPhotos=AfterSaleReview.manifest(photos);
            refreshPhotos();resetQuote();
            if(version!=receipt.savedVersion()){
                en+=". Showing current draft v"+version;
                zh+="。当前显示最新草稿，第 "+version+" 版";
            }
        }else{
            resetForm(id);completed=true;update();
            if("DELETED".equals(receipt.currentStatus())){
                en+=". Draft subsequently deleted";zh+="。草稿后来已删除";
            }else if("CANCELLED".equals(receipt.currentStatus())){
                en+=". Current v"+receipt.currentVersion()+" · Cancelled";
                zh+="。当前第 "+receipt.currentVersion()+" 版，已取消";
            }else{
                var stage=AfterSaleReviewPanel.Stage.valueOf(receipt.currentStatus());
                en+=". Current v"+receipt.currentVersion()+" · "+stage.en;
                zh+="。当前第 "+receipt.currentVersion()+" 版，"+stage.zh;
                try{
                    applications.open(id);tabs.setSelectedIndex(2);
                }catch(RuntimeException unavailable){
                    en+=". Reopen the application to view its current details";
                    zh+="。请重新打开申请查看当前明细";
                }
            }
        }
        ui.numberedMessage(en+" · ",zh+" · ",ui.number(id));
    }
    private void preview(){
        if(completed)return;
        quote=null;update();
        quote=ui.after.preview(ui.session(),id,version,input());update();
    }
    private void addPhoto(){
        var chooser=new ReceiptFileChooser(ui);chooser.setDialogTitle(ui.t("Choose application photo","选择售后申请图片"));
        if(chooser.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION)return;
        try{
            photos.add(ReceiptImage.select(chooser.getSelectedFile().toPath()));refreshPhotos();
            photoList.setSelectedIndex(photos.size()-1);resetQuote();
        }catch(java.io.IOException ex){throw new IllegalArgumentException("Could not read photo / 无法读取选中照片",ex);}
    }
    private void refreshPhotos(){
        photoList.removeAllItems();for(var photo:photos)photoList.addItem(photo.name());
    }
    private void submit(){
        if(completed || quote==null)return;
        ui.after.submit(ui.session(),id,version,input(),quote,List.copyOf(photos),key,replaces);
        completed=true;update();tabs.setSelectedIndex(2);applications.open(id);
        ui.numberedMessage("Submitted for manager review · ","已提交店长审核 · ",ui.number(id));
    }
    private void update(){
        if(post==null)return;
        var data=new ArrayList<Object[]>();
        for(var s:surrenders){
            String amount="", left="", original=ui.number(s.originalLineId());
            if(quote!=null)for(var a:quote.allocations())if(a.line().lineId().equals(s.lineId())){
                original=a.original().displayName(ui.isChinese())+" · "+original;amount=money(a.amount());left=a.remaining()+" / ¥ "+money(a.remainingAmount());
            }
            String condition=(s.opened()?ui.t("Opened","已开封"):ui.t("Unopened","未开封"))+" · "
                    +(s.quality()?ui.t("Quality issue","质量问题"):ui.t("No quality issue","无质量问题"));
            String note=ui.practiceNotes.reason(id,s.lineId(),s.reason(),ui.isChinese());
            String reasonText=note==null || note.isBlank()?condition:condition+" · "+note;
            data.add(new Object[]{s.kind().equals("EXCHANGE")?ui.t("Exchange","换货"):ui.t("Return","退货"),
                    original,s.quantity(),reasonText,ui.practiceNotes.disposition(id,s.lineId(),s.disposition(),ui.isChinese()),amount,left});
        }
        for(var o:outgoing){
            String amount="", product=o.barcode();if(quote!=null)for(var i:quote.issues())if(i.line().lineId().equals(o.lineId())){amount=money(i.amount());product=i.displayName(ui.isChinese())+" · "+product;}
            data.add(new Object[]{ui.t("Replacement","替代品"),product,o.quantity(),"","",amount});
        }
        rows(entered,data);
        String heading=quote==null?ui.t("Preview settlement","预览结算"):
                quote.net().signum()>0?ui.t("Collect  ¥ ","补收  ¥ "):
                        quote.net().signum()<0?ui.t("Refund  ¥ ","退款  ¥ "):ui.t("Zero difference  ¥ ","零差额  ¥ ");
        settlement.setText((completed?ui.t("Completed · ","已完成 · "):"")+heading+(quote==null?"":money(quote.net().abs())));
        detail.setText(quote==null?" ":ui.t("Credit ¥","原物抵扣 ¥")+money(quote.credit())+
                ui.t("    Refund ¥","    退货退款 ¥")+money(quote.refunds())+ui.t("    Replacement ¥","    替代品 ¥")+money(quote.outgoing())+
                (completed?"    "+ui.number(id):""));
        boolean reviewing=quote!=null;
        boolean waiting=pendingSave!=null;
        fields.setVisible(!completed && !reviewing && !waiting);editActions.setVisible(!completed && (!reviewing || waiting));
        checkSaved.setVisible(waiting);saveDraft.setVisible(!waiting);previewDraft.setVisible(!waiting);
        boolean photoChanges=!savedPhotos.equals(AfterSaleReview.manifest(photos));
        photoState.setVisible(!photos.isEmpty() || photoChanges);
        photoState.setText(photoChanges?ui.t("Photo selection changed · not saved","图片已选择或移除，待保存"):
                ui.t("Draft photos saved","草稿图片已保存"));
        if(ui.actor().role().equals("CLERK")){tabs.setEnabledAt(0,!waiting);tabs.setEnabledAt(2,!waiting);}
        settlement.getParent().setVisible(reviewing);settlementActions.setVisible(reviewing && !completed);
        boolean clerk=ui.actor().role().equals("CLERK");post.setVisible(clerk && !completed);post.setEnabled(clerk && !completed && reviewing);
        post.setText(ui.t("Submit for manager review","提交店长审核"));
        if(completed)settlement.setText(ui.t("Application submitted","申请已送审")+" · "+ui.number(id));
    }
    private void cancelDraft(){
        if(pendingSave!=null){checkSave();return;}
        if(completed || !ui.confirm("Cancel this after-sales draft? Saved voucher reads remain available for audit.",
                "确定取消本售后草稿？已保存的凭证读取仍可审计。"))return;
        String old=ui.number(id);
        if(version>0)ui.after.cancelDraft(ui.session(),id,version,Store.key());
        fresh();ui.numberedMessage("Draft cancelled · ","草稿已取消 · ",old);
    }
}
