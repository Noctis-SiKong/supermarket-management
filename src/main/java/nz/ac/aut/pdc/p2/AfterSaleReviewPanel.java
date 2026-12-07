package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.*;

/** A manager can review a submitted version; only its clerk can reach the counter action. */
final class AfterSaleReviewPanel extends DeskForm {
    enum Stage {
        IN_REVIEW("Awaiting review","待审核"), APPROVED("Approved · awaiting counter","已批准待柜台办理"),
        DECLINED("Declined","未获批准"), HANDOFF("Counter handover","柜台接办中"), CONFIRMED("Completed","已完成"),
        VOIDED("Reversed","已冲销");
        final String en,zh;
        Stage(String en,String zh){this.en=en;this.zh=zh;}
    }
    private final JComboBox<Stage> filter=named(new JComboBox<>(Stage.values()),"after.application.filter");
    private final JComboBox<String> choices=named(new JComboBox<>(),"after.application.queue");
    private final JTextField number=field("after.application.number",18), reason=field("after.application.reason",24);
    private final JComboBox<AfterSaleReview.PhotoVersion> photoVersions=named(new JComboBox<>(),"after.application.photoVersion");
    private final JPanel photoHistory;
    private final JTextArea facts=named(new JTextArea(),"after.application.facts");
    private final JButton approve,decline,claim,finish,check,revise,openImage;
    private final JPanel decision=strip(),actions=strip();
    private final Consumer<String> openRevision;
    private final boolean manager;
    private AfterSaleReview.Application shown;
    private AfterSale.Quote counterQuote;
    private String counterKey;
    private boolean claiming;

    AfterSaleReviewPanel(Desktop ui,Consumer<String> openRevision) {
        super(ui,"Applications and handover","申请审核与柜台交付");
        this.openRevision=openRevision;manager=ui.actor().role().equals("MANAGER");
        remove(pageTitle);setBorder(BorderFactory.createEmptyBorder(6,2,6,2));
        var tools=stack();var find=strip();var byNumber=strip();
        filter.setRenderer(new DefaultListCellRenderer(){
            @Override public Component getListCellRendererComponent(JList<?> list,Object item,int i,boolean selected,boolean focus){
                super.getListCellRendererComponent(list,item,i,selected,focus);
                if(item instanceof Stage s)setText(AfterSaleReviewPanel.this.ui.t(s.en,s.zh));
                return this;
            }
        });
        find.add(entry("Status","状态",filter));
        find.add(action("after.application.refresh","Refresh list","刷新列表",this::refresh));
        choices.setPrototypeDisplayValue("AS-20261207-000001");find.add(entry("Applications","申请单",choices));
        find.add(action("after.application.select","Open selection","打开所选申请",()->{
            if(choices.getSelectedItem()!=null)open((String)choices.getSelectedItem());
        }));
        byNumber.add(entry("After-sales number","售后单号",number));
        byNumber.add(action("after.application.open","Open application","打开申请",()->open(number.getText().strip())));
        photoVersions.setRenderer(new DefaultListCellRenderer(){
            @Override public Component getListCellRendererComponent(JList<?> list,Object item,int index,boolean selected,boolean focus){
                super.getListCellRendererComponent(list,item,index,selected,focus);
                if(item instanceof AfterSaleReview.PhotoVersion v)setText(String.valueOf(v.version()));
                return this;
            }
        });
        photoHistory=entry("Submitted photo version","送审图片版本",photoVersions);
        byNumber.add(photoHistory);
        tools.add(find);tools.add(byNumber);add(tools,BorderLayout.NORTH);
        facts.setLineWrap(true);facts.setWrapStyleWord(true);facts.setEditable(false);facts.setMargin(new Insets(10,12,10,12));
        add(new JScrollPane(facts),BorderLayout.CENTER);
        var bottom=stack();
        approve=action("after.application.approve","Approve this version","批准当前申请版",()->decide(true));
        decline=action("after.application.decline","Decline with reason","说明理由并拒绝",()->decide(false));
        decision.add(entry("Review note","审核意见",reason));decision.add(approve);decision.add(decline);bottom.add(decision);
        openImage=action("after.application.images","View submitted photos","查看送审原图",this::images);
        claim=action("after.application.begin","Check amounts and take this case","核价并接办柜台交付",this::begin);
        finish=action("after.confirm","Confirm completed exchange","确认已完成换货",this::finish);
        revise=action("after.application.revise","Revise and resubmit","修订后重新送审",this::revise);
        check=action("after.application.reconcile","Check original handover","核对原柜台交接",this::check);
        actions.add(openImage);actions.add(revise);actions.add(claim);actions.add(finish);actions.add(check);
        primary(finish);bottom.add(actions);add(bottom,BorderLayout.SOUTH);
        if(!manager)filter.setSelectedItem(Stage.APPROVED);
        filter.addActionListener(e->refresh());
        ui.language(()->{filter.repaint();render();});
    }
    void refresh(){
        if(!List.of("MANAGER","CLERK").contains(ui.actor().role()))return;
        var ids=ui.after.applications(ui.session(),((Stage)filter.getSelectedItem()).name());
        choices.removeAllItems();for(var id:ids)choices.addItem(ui.number(id));
    }
    void open(String target){
        String internal=ui.store().internalNumber(target);
        if(claiming && shown!=null && !shown.id().equals(internal))
            throw new IllegalStateException("Wait for this counter request / 请等待本柜台的核价结果");
        if(counterKey!=null && shown!=null && !shown.id().equals(internal))
            throw new IllegalStateException("Finish or check the active handover first / 请先完成或核对当前柜台交接");
        var application=ui.after.application(ui.session(),internal);
        var versions=ui.after.submittedPhotoVersions(ui.session(),internal);
        photoVersions.setModel(new DefaultComboBoxModel<>(versions.toArray(AfterSaleReview.PhotoVersion[]::new)));
        shown=application;number.setText(ui.number(shown.id()));reason.setText("");
        if(!"HANDOFF".equals(shown.state())){counterKey=null;counterQuote=null;}
        ui.message(" "," ");
        render();
    }
    private void decide(boolean yes){
        ui.after.review(ui.session(),shown.id(),shown.version(),yes,reason.getText(),Store.key());
        open(shown.id());refresh();
    }
    private void begin(){
        if(claiming || counterKey!=null)return;
        String key=Store.key();var original=shown;var login=ui.session();
        claiming=true;render();
        new SwingWorker<AfterSale.Quote,Void>(){
            @Override protected AfterSale.Quote doInBackground(){
                String receipt=ui.after.beginHandoff(login,original.id(),original.version(),key,Store.key());
                return nz.ac.aut.pdc.shared.JsonCodec.read(nz.ac.aut.pdc.shared.JsonCodec.tree(receipt).required("quote").toString(),AfterSale.Quote.class);
            }
            @Override protected void done(){
                claiming=false;
                if(!login.equals(ui.session()) || !isDisplayable()){
                    ui.after.leaveCounter(login,original.id(),key);return;
                }
                try{
                    counterQuote=get();counterKey=key;open(original.id());
                    ui.numberedMessage("Ready for physical handover · ","已接办，待实际交接 · ",ui.number(original.id()));
                }
                catch(Exception failure){
                    ui.after.leaveCounter(login,original.id(),key);counterKey=null;counterQuote=null;
                    Throwable cause=failure instanceof java.util.concurrent.ExecutionException?failure.getCause():failure;
                    try{open(original.id());}catch(RuntimeException unavailable){shown=null;render();}
                    ui.error(cause instanceof RuntimeException problem?problem:new IllegalStateException(cause));
                }
            }
        }.execute();
    }
    private void finish(){
        if(counterKey==null || counterQuote==null)return;
        String target=shown.id(),key=counterKey;
        try{
            ui.after.confirm(ui.session(),target,shown.version(),shown.input(),counterQuote,true,key);
            open(target);refresh();ui.numberedMessage("Completed · ","已完成 · ",ui.number(target));
        }catch(RuntimeException uncertain){
            ui.error(uncertain);counterKey=null;counterQuote=null;render();ui.recover("AFTERSALE_CONFIRM",target,key);
        }
    }
    private void check(){
        String target=shown.id(),key=counterKey;
        ui.after.leaveCounter(ui.session(),target,key);counterKey=null;counterQuote=null;render();
        ui.recover("AFTERSALE_CONFIRM",target,key);
    }
    private void images(){
        var app=shown;
        var edition=(AfterSaleReview.PhotoVersion)photoVersions.getSelectedItem();
        if(edition!=null)ReceiptImageViewer.showOriginal(this,edition.count(),0,
                page->ui.after.applicationImage(ui.session(),app.id(),edition.version(),page+1).bytes());
    }
    private void revise(){
        var app=shown;
        if(!ui.confirm("Return this application to a draft? The revised version will need approval.",
                "将本申请改回草稿？修改后须重新送审。"))return;
        ui.after.reviseApplication(ui.session(),app.id(),app.version(),Store.key());
        shown=null;render();refresh();openRevision.accept(app.id());
    }
    private void render(){
        if(finish==null)return;
        var app=shown;String state=app==null?"":app.state();boolean clerk=ui.actor().role().equals("CLERK");
        decision.setVisible(manager && state.equals("IN_REVIEW"));
        openImage.setVisible(app!=null && photoVersions.getItemCount()>0);
        photoHistory.setVisible(app!=null && (photoVersions.getItemCount()>1 || (photoVersions.getItemCount()==1
                && photoVersions.getItemAt(0).version()!=app.version())));
        revise.setVisible(clerk && List.of("IN_REVIEW","APPROVED","DECLINED").contains(state));
        claim.setVisible(clerk && state.equals("APPROVED"));
        claim.setEnabled(!claiming);revise.setEnabled(!claiming);
        finish.setVisible(clerk && state.equals("HANDOFF") && counterKey!=null);
        check.setVisible(clerk && state.equals("HANDOFF"));
        if(app==null){facts.setText(ui.t("Choose a status and open an application.","选择状态并打开申请。"));return;}
        var text=new StringBuilder();Stage status=Stage.valueOf(state);
        text.append(ui.number(app.id())).append(" · ").append(ui.t(status.en,status.zh)).append(" · ")
                .append(ui.t("Version ","申请版本 ")).append(app.version()).append('\n');
        text.append(ui.t("Submitted by ","申请人 ")).append(app.submittedBy()).append(" · ").append(app.submittedAt()).append('\n');
        if(app.reviewedBy()!=null)text.append(ui.t("Reviewed by ","审核人 ")).append(app.reviewedBy()).append(" · ").append(app.reviewedAt())
                .append("  ").append(ui.practiceNotes.review(app.id(),app.version(),app.reason(),ui.isChinese())).append('\n');
        var quote=app.quote();
        for(var row:quote.allocations()){
            var original=row.original();var line=row.line();
            text.append('\n').append(ui.t("Original receipt ","原销售小票 ")).append(ui.number(original.saleId())).append(" · ")
                    .append(ui.number(original.lineId())).append(" · ").append(original.displayName(ui.isChinese()))
                    .append(ui.t(" · Paid ¥"," · 原行实付 ¥")).append(money(original.paid())).append('\n')
                    .append(line.kind().equals("REFUND")?ui.t("Return ","退货 "):ui.t("Exchange ","换货 "))
                    .append(line.quantity()).append(ui.t(" · Value ¥"," · 核销 ¥")).append(money(row.amount())).append(" · ")
                    .append(ui.practiceNotes.reason(app.id(),line.lineId(),line.reason(),ui.isChinese())).append(" · ")
                    .append(ui.practiceNotes.disposition(app.id(),line.lineId(),line.disposition(),ui.isChinese())).append('\n');
        }
        for(var issue:quote.issues())text.append(ui.t("Replacement ","换出 ")).append(issue.displayName(ui.isChinese()))
                .append(" × ").append(issue.line().quantity()).append(" · ¥").append(money(issue.amount())).append('\n');
        text.append('\n').append(quote.net().signum()<0?ui.t("Expected refund ¥","预计退款 ¥"):ui.t("Expected amount due ¥","预计补收 ¥"))
                .append(money(quote.net().abs())).append('\n');
        if(app.postedAmount()!=null){
            text.append(ui.t("Counter operator ","实际交付人 ")).append(app.deliveredBy()).append(" · ").append(app.deliveredAt()).append('\n')
                    .append(app.postedAmount().signum()<0?ui.t("Actually refunded ¥","实退 ¥"):ui.t("Actually received ¥","实收 ¥"))
                    .append(money(app.postedAmount().abs())).append(ui.t(" · Receipt #"," · 回执序号 ")).append(app.receiptOrdinal()).append('\n');
            for(var original:app.currentOriginals())text.append(ui.number(original.lineId())).append(ui.t(" · Remaining "," · 剩余 "))
                    .append(original.remaining()).append(" / ¥").append(money(original.remainingAmount())).append('\n');
        }
        if(counterKey!=null){
            text.append('\n').append(ui.t("This counter may hand over the approved items now. ","本柜台已取得交付资格。"))
                    .append(counterQuote.net().signum()<0?ui.t("Refund ¥","应退 ¥"):ui.t("Collect ¥","应收 ¥"))
                    .append(money(counterQuote.net().abs())).append(ui.t(". Confirm only after the exchange.", "，实际交接完成后再确认。"));
        }else if("APPROVED".equals(state)){
            text.append('\n').append(ui.t("This is an estimate. Take the case before exchanging any money or goods.",
                    "以上为预计金额。请先核价并接办，尚不可收退款或交货。"));
        }
        boolean exchange=!quote.issues().isEmpty();
        finish.setText(exchange?ui.t("Confirm completed exchange","确认已完成换货"):ui.t("Confirm refund paid","确认已退款"));
        facts.setText(text.toString());facts.setCaretPosition(0);
    }
}
