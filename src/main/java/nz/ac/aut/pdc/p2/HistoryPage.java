package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.swing.*;

final class HistoryPage extends DeskForm {
    private final JTextField query=field("history.query",22), product=field("history.barcode",13);
    private final JTable documents,movements;
    private final JLabel emptyMovements;
    private final JTextArea facts=named(new JTextArea(),"history.detail");
    private final JPanel detail=card(new BorderLayout(6,6)), lists=card(new BorderLayout(6,6));
    private final CardLayout mode=new CardLayout();
    private final JPanel body=new JPanel(mode);
    private final JTabbedPane tabs=named(new JTabbedPane(),"history.tabs");
    private History.Detail selected;
    private List<Map<String,Object>> docs=List.of(),moves=List.of();

    HistoryPage(Desktop ui){
        super(ui,"History","历史");
        documents=documentTable("history.list",new String[]{"Document number","Type","Status","Operator","Date"},
                new String[]{"单号","业务类型","状态","经办人","业务日期"});
        documents.getColumnModel().getColumn(0).setPreferredWidth(260);
        JPanel queryBar=strip();
        queryBar.add(entry("Document number, type or date","单号、类型或日期",query));
        queryBar.add(action("history.find","Search","查询",this::refresh));
        queryBar.add(action("history.open","Open document","查看单据",()->{
            int row=documents.getSelectedRow();
            open(row>=0?value(docs.get(documents.convertRowIndexToModel(row)),"DOCUMENT_ID"):query.getText().trim());
        }));
        JPanel records=card(new BorderLayout(6,6));records.add(queryBar,BorderLayout.NORTH);records.add(new JScrollPane(documents),BorderLayout.CENTER);
        tabs.addTab("",records);
        movements=documentTable("history.movements",new String[]{"Source document","Product","Barcode","Handled by","Location","Change","Time"},
                new String[]{"来源单号","商品","条码","经办人","库存位置","变动","时间"});
        movements.getColumnModel().getColumn(0).setPreferredWidth(170);
        movements.getColumnModel().getColumn(1).setPreferredWidth(160);
        movements.getColumnModel().getColumn(2).setPreferredWidth(122);
        movements.getColumnModel().getColumn(6).setPreferredWidth(145);
        emptyMovements=ui.label("No matching stock movements.","未查到库存流水。");
        if(!ui.actor().role().equals("CLERK")){
            JPanel movementList=card(new BorderLayout());JPanel search=strip();
            int limit=History.RECENT_MOVEMENT_LIMIT;
            search.add(entry("Product barcode (blank: latest "+limit+")","商品条码（留空查看最近 "+limit+" 条）",product));
            search.add(action("history.trace","Trace movements","查询流水",this::trace));
            JButton source=action("history.source","Open source","查看来源",()->{
                int row=movements.getSelectedRow();
                if(row>=0)open(value(moves.get(movements.convertRowIndexToModel(row)),"DOCUMENT_ID"));
            });
            source.setEnabled(false);
            movements.getSelectionModel().addListSelectionListener(e->source.setEnabled(movements.getSelectedRow()>=0));
            search.add(source);
            product.addActionListener(e->trace());
            movementList.add(search,BorderLayout.NORTH);movementList.add(new JScrollPane(movements),BorderLayout.CENTER);
            movementList.add(emptyMovements,BorderLayout.SOUTH);
            tabs.addTab("",movementList);
            tabs.addChangeListener(e->{if(tabs.getSelectedIndex()==1)trace();});
        }
        lists.add(tabs,BorderLayout.CENTER);body.add(lists,"list");
        JPanel bar=strip();bar.add(action("history.back","Back to list","返回列表",()->mode.show(body,"list")));
        if(!ui.actor().role().equals("CLERK")){
            bar.add(action("history.reverse","Reverse whole document","整单冲销",()->ui.documentAction(value(selected.header(),"DOCUMENT_ID"),false)));
            if(ui.actor().role().equals("ADMIN"))
                bar.add(action("history.correct","Correct registration","修正登记",()->ui.documentAction(value(selected.header(),"DOCUMENT_ID"),true)));
        }
        detail.add(bar,BorderLayout.NORTH);facts.setEditable(false);facts.setLineWrap(true);facts.setWrapStyleWord(true);
        facts.setMargin(new Insets(12,14,12,14));detail.add(new JScrollPane(facts),BorderLayout.CENTER);
        body.add(detail,"detail");add(body,BorderLayout.CENTER);
        query.addActionListener(e->refresh());
        watch(query,documents::clearSelection);
        documents.addMouseListener(new java.awt.event.MouseAdapter(){@Override public void mouseClicked(java.awt.event.MouseEvent e){
            if(e.getClickCount()==2&&documents.getSelectedRow()>=0)open(value(docs.get(documents.convertRowIndexToModel(documents.getSelectedRow())),"DOCUMENT_ID"));
        }});
        ui.language(()->{
            tabs.setTitleAt(0,ui.actor().role().equals("CLERK")?ui.t("My documents","本人单据"):ui.t("All store documents","全店单据"));
            if(tabs.getTabCount()>1)tabs.setTitleAt(1,ui.t("Product movements","商品流水"));
            renderDocs();renderMoves();if(selected!=null)renderDetail();
        });
    }
    static String value(Map<String,Object> row,String... keys){
        for(String k:keys)if(row.get(k)!=null)return row.get(k).toString();return "";
    }
    void refresh(){
        docs=ui.history.list(ui.session(),query.getText());
        renderDocs();mode.show(body,"list");
        if(tabs.getSelectedIndex()==1)trace();
    }
    private void renderDocs(){
        var data=new ArrayList<Object[]>();
        for(var d:docs)data.add(new Object[]{number(value(d,"DOCUMENT_ID")),term(value(d,"KIND")),status(d),
                value(d,"CONFIRMED_BY","CREATED_BY"),time(d,"CONFIRMED_AT","CREATED_AT")});
        rows(documents,data);
    }
    void movements(String barcode){
        product.setText(barcode);
        if(tabs.getSelectedIndex()==1)trace();else tabs.setSelectedIndex(1);
    }
    private void trace(){
        String barcode=product.getText().trim();
        try{
            moves=barcode.isEmpty()?ui.history.recentMovements(ui.session()):ui.history.movements(ui.session(),barcode);
        }catch(RuntimeException error){
            moves=List.of();ui.error(error);
        }
        renderMoves();
    }
    private void renderMoves(){
        var data=new ArrayList<Object[]>();
        for(var m:moves)data.add(new Object[]{number(value(m,"DOCUMENT_ID")),
                Inventory.displayName(value(m,"BARCODE"),value(m,"NAME"),value(m,ui.isChinese()?"ZH_NAME":"EN_NAME"),ui.isChinese()),value(m,"BARCODE"),
                value(m,"ACTOR_ID","CONFIRMED_BY","CREATED_BY"),place(value(m,"POSITION")),value(m,"QUANTITY_DELTA"),time(m,"COMPLETED_AT")});
        rows(movements,data);
        emptyMovements.setVisible(data.isEmpty());
    }
    private void open(String id){
        selected=null;facts.setText("");
        selected=ui.history.detail(ui.session(),ui.store().internalNumber(id));renderDetail();mode.show(body,"detail");
    }

    private String term(String name){
        var kind=DocumentKind.matching(name);
        if(kind!=null)return ui.t(kind.english,kind.chinese);
        return switch(name){
            case "SALE_CONFIRM" -> term("SALE");
            case "AFTERSALE_CONFIRM" -> ui.t("Counter settlement posted","柜台交付已结算");
            case "APPLICATION_SUBMIT" -> ui.t("Application submitted","申请已送审");
            case "APPLICATION_REVIEW" -> ui.t("Manager decision recorded","店长已记录审核决定");
            case "APPLICATION_REVISE" -> ui.t("Returned to draft for revision","返回草稿修订");
            case "COUNTER_HANDOFF" -> ui.t("Counter took the approved version","柜台接办批准版");
            case "HANDOFF_RELEASED" -> ui.t("Clerk verified no handover occurred","经办人已核实尚未交接");
            case "COUNTER_RECONCILED" -> ui.t("Existing handover verified","已核实原钱货交接");
            case "RECEIPT_APPROVE" -> term("RECEIPT");
            case "RECEIPT_SUBMIT" -> ui.t("Sent for review","提交审核");
            case "RECEIPT_SAVE","AFTERSALE_DRAFT" -> ui.t("Draft saved","草稿已保存");
            case "RECEIPT_RETURN","NEEDS_CORRECTION" -> ui.t("Returned for correction","退回补正");
            case "LOSS_REGISTER" -> term("LOSS");
            case "CORRECTION" -> term("LOSS_CORRECTION");
            case "CORRECTION_REVERSED" -> ui.t("Loss correction reversed","已冲销报损修正");
            case "REVERSE" -> term("REVERSAL");
            case "CONFIRMED","APPROVED" -> ui.t("Completed","已完成");
            case "CANCELLED" -> ui.t("Cancelled","已取消");
            case "VOIDED","REVERSED" -> ui.t("Reversed","已冲销");
            case "PENDING_REVIEW" -> ui.t("Pending review","待审核");
            case "DRAFT" -> ui.t("Draft","草稿");
            case "READ_FOR_AFTERSALE" -> ui.t("Original receipt read","已读取顾客凭证");
            case "SURRENDER" -> ui.t("Returned goods","交回商品");
            case "REPLACEMENT" -> ui.t("Replacement goods","换出商品");
            case "REFUND" -> ui.t("Refund","退款");
            case "EXCHANGE" -> ui.t("Exchange credit","换货抵扣");
            default -> ui.t("Store transaction","门店业务");
        };
    }
    private String number(String id){return id.isEmpty()?"":ui.number(id);}
    private String status(Map<String,Object> header){
        String state=value(header,"STATUS");
        if("AFTERSALE".equals(header.get("KIND")))return switch(state){
            case "IN_REVIEW"->ui.t("Awaiting manager review","待店长审核");
            case "APPROVED"->ui.t("Approved · awaiting counter","已批准待柜台办理");
            case "DECLINED"->ui.t("Declined","未获批准");
            case "HANDOFF"->ui.t("Counter handover","柜台接办中");
            default->term(state);
        };
        return term(state);
    }
    private String time(Map<String,Object> row,String... keys){
        for(String key:keys)if(row.get(key) instanceof java.sql.Timestamp ts)
            return java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(java.time.ZoneId.of("Asia/Shanghai")).format(ts.toInstant());
        return "";
    }
    private String place(String p){return p.equals("W")?ui.t("Warehouse","仓库"):ui.t("Shelf","货架");}
    private void renderDetail(){
        var h=selected.header();var b=new StringBuilder();
        b.append(term(value(h,"KIND"))).append("   ·   ").append(status(h)).append('\n');
        String internal=value(h,"DOCUMENT_ID");
        line(b,ui.t("Document number","单号"),number(internal));
        if(h.get("REVIEWER")!=null){
            line(b,ui.t("Manager review","店长审核"),value(h,"REVIEWER")+" · "+time(h,"REVIEWED_AT")+" · "+
                    ui.t("Version ","版本 ")+value(h,"APPLICATION_VERSION")+" · "+
                    ("APPROVED".equals(h.get("DECISION"))?ui.t("Approved","批准"):ui.t("Declined","未获批准")));
            if(h.get("REVIEW_REASON")!=null)line(b,ui.t("Review note","审核意见"),
                    ui.practiceNotes.review(internal,((Number)h.get("APPLICATION_VERSION")).longValue(),value(h,"REVIEW_REASON"),ui.isChinese()));
        }
        String original=ui.store().originalNumber(internal);
        line(b,ui.t("Original reference","原单号"),original);
        if(!original.equals(internal))line(b,ui.t("First issued number","最初发出的单号"),internal);
        line(b,ui.t("Handled by","经办人"),value(h,"CONFIRMED_BY","CREATED_BY")+"    "+time(h,"CONFIRMED_AT","CREATED_AT"));
        line(b,ui.t("Original document","相关原单"),number(value(h,"TARGET_DOCUMENT_ID")));
        line(b,ui.t("Reversed under","冲销单号"),number(value(h,"REVERSED_BY")));
        line(b,ui.t("Authorized by","授权人"),value(h,"AUTHORIZED_BY"));
        line(b,ui.t("Reason","原因"),value(h,"REASON"));
        for(var entry:selected.money())if(entry.get("AMOUNT_SIGNED") instanceof java.math.BigDecimal amount){
            line(b,amount.signum()>0?ui.t("Received","实收"):amount.signum()<0?ui.t("Refunded","已退款"):ui.t("No payment difference","零差额"),
                    "¥ "+money(amount.abs()));
        }
        for(var item:selected.lines())appendItem(b,item);
        if(!selected.stock().isEmpty())b.append('\n').append(ui.t("Stock changes","库存变动")).append('\n');
        for(var entry:selected.stock()){
            int quantity=((Number)entry.get("QUANTITY_DELTA")).intValue();
            b.append(value(entry,"BARCODE")).append("   ·   ").append(place(value(entry,"POSITION"))).append("   ")
                    .append(quantity>0?"+":"").append(quantity).append('\n');
        }
        if(!selected.events().isEmpty())b.append('\n').append(ui.t("Activity","办理经过")).append('\n');
        for(var ev:selected.events()){
            b.append(time(ev,"OCCURRED_AT")).append("    ").append(value(ev,"ACTOR_ID")).append("    ").append(term(value(ev,"ACTION"))).append('\n');
            if(List.of("CORRECTION","CORRECTION_REVERSED").contains(ev.get("ACTION")) && ev.get("DETAIL_SNAPSHOT")!=null) {
                try {
                    var links=Store.JSON.readTree(value(ev,"DETAIL_SNAPSHOT"));
                    line(b,ui.t("Correction number","修正单号"),number(links.path("correction").asText("")));
                    line(b,ui.t("Reversal number","冲销单号"),number(links.path("reversal").asText("")));
                } catch(java.io.IOException invalid){ /* The recorded operator and event above remain readable. */ }
            }
            if("READ_FOR_AFTERSALE".equals(ev.get("ACTION"))&&ev.get("DETAIL_SNAPSHOT")!=null)try{
                var audit=Store.JSON.readTree(value(ev,"DETAIL_SNAPSHOT"));
                line(b,ui.t("Original receipt","顾客凭证"),number(audit.path("sale").asText("")));
                var scope=new ArrayList<String>();
                for(var id:audit.path("returned_sale_line_ids"))scope.add(number(id.asText()));
                line(b,ui.t("Receipt lines read","本次读取的原行"),String.join(", ",scope));
            }catch(java.io.IOException invalid){line(b,ui.t("Voucher read","凭证读取"),ui.t("Saved","已留存"));}
        }
        facts.setText(b.toString());facts.setCaretPosition(0);
    }
    private void appendItem(StringBuilder b,Map<String,Object> item){
        String name=Sales.presentName(item,ui.isChinese()),unit=Sales.presentUnit(item,ui.isChinese()),code=value(item,"BARCODE");
        if(value(item,"PRODUCT_NAME_SNAPSHOT").isBlank()){
            String current=value(item,ui.isChinese()?"CURRENT_NAME_ZH":"CURRENT_NAME_EN");
            if(!current.isBlank())name=current+ui.t(" (current name)","（现用商品名）");
            unit=value(item,ui.isChinese()?"CURRENT_UNIT_ZH":"CURRENT_UNIT_EN");
        }
        b.append('\n').append(name.isBlank()?code:name+"  ("+code+")").append("    × ").append(value(item,"QUANTITY"));
        if(!unit.isBlank())b.append(" ").append(unit);
        b.append('\n');
        if("SALE".equals(item.get("LINE_KIND")))line(b,ui.t("Receipt line","小票行号"),number(value(item,"LINE_ID")));
        line(b,ui.t("Original receipt line","原销售行号"),number(value(item,"ORIGINAL_SALE_LINE_ID")));
        amount(b,ui.t("Unit price","单价"),item.get("UNIT_PRICE_SNAPSHOT"));
        amount(b,ui.t("Discount","优惠"),item.get("DISCOUNT_AMOUNT"));
        amount(b,ui.t("Paid for this line","本行实付"),item.get("PAID_AMOUNT"));
        line(b,ui.t("Offer at checkout","成交时优惠"),offer(value(item,"PROMOTION_SNAPSHOT")));
        amount(b,term(value(item,"SETTLEMENT_KIND")),item.get("APPLIED_AMOUNT"));
        amount(b,ui.t("Replacement value","换出商品金额"),item.get("REPLACEMENT_AMOUNT"));
        if(item.get("REMAINING_UNITS")!=null)line(b,ui.t("Still available to return","仍可退换"),
                value(item,"REMAINING_UNITS")+" "+unit+"   /   ¥ "+value(item,"REMAINING_AMOUNT"));
        if(item.get("CLOSING_AMOUNT") instanceof java.math.BigDecimal amount)
            line(b,ui.t("Remaining when this case closed","该单办结时剩余"),
                    value(item,"CLOSING_UNITS")+" "+unit+"   /   ¥ "+money(amount));
        line(b,ui.t("Where returned goods went","交回品去向"),ui.practiceNotes.disposition(
                value(selected.header(),"DOCUMENT_ID"),value(item,"LINE_ID"),value(item,"ACTUAL_DISPOSITION","DISPOSITION"),ui.isChinese()));
    }
    private String offer(String snapshot){
        if(snapshot.isBlank())return "";
        if(snapshot.equals("NONE"))return ui.t("No promotion","无促销");
        try{
            var p=Store.JSON.readTree(snapshot);
            String terms=p.path("kind").asText().equals("PERCENT")?ui.t("Pay ","支付原价的 ")+p.path("payPercent").decimalValue().toPlainString()+"%":
                    ui.t("Spend ¥","满 ¥")+p.path("threshold").asText()+ui.t(", save ¥","，减 ¥")+p.path("reduction").asText();
            return terms+"   ("+p.path("id").asText()+")";
        }catch(java.io.IOException ex){return ui.t("Offer applied","已享受优惠");}
    }
    private void amount(StringBuilder b,String label,Object n){if(n instanceof java.math.BigDecimal v)line(b,label,"¥ "+money(v));}
    private static void line(StringBuilder b,String label,String val){if(val!=null&&!val.isBlank())b.append(label).append("    ").append(val).append('\n');}
}
