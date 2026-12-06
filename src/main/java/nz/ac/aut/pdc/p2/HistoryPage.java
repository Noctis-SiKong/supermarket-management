package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.swing.*;

final class HistoryPage extends DeskForm {
    private final JTextField query=field("history.query",22), product=field("history.barcode",13);
    private final JTable documents,movements;
    private final JTextArea facts=named(new JTextArea(),"history.detail");
    private final JPanel detail=card(new BorderLayout(6,6)), lists=card(new BorderLayout(6,6));
    private final CardLayout mode=new CardLayout();
    private final JPanel body=new JPanel(mode);
    private final JTabbedPane tabs=new JTabbedPane();
    private History.Detail selected;
    private List<Map<String,Object>> docs=List.of(),moves=List.of();

    HistoryPage(Desktop ui){
        super(ui,"History","历史");
        documents=table("history.list",new String[]{"Document number","Type","Status","Operator","Date"},
                new String[]{"单号","业务类型","状态","经办人","业务日期"});
        documents.getColumnModel().getColumn(0).setPreferredWidth(260);
        JPanel queryBar=strip();
        queryBar.add(entry("Document number, type or date","单号、类型或日期",query));
        queryBar.add(action("history.find","Search","查询",this::refresh));
        queryBar.add(action("history.open","Open document","查看单据",()->{
            int row=documents.getSelectedRow();open(row>=0?value(docs.get(row),"DOCUMENT_ID"):query.getText().trim());
        }));
        JPanel records=card(new BorderLayout(6,6));records.add(queryBar,BorderLayout.NORTH);records.add(new JScrollPane(documents),BorderLayout.CENTER);
        tabs.addTab("",records);
        moves=List.of();movements=table("history.movements",new String[]{"Document number","Line","Operator","Position","Change","Commit order"},
                new String[]{"来源单号","来源行","经办人","位置","变动","提交序"});
        if(!ui.actor().role().equals("CLERK")){
            JPanel movementList=card(new BorderLayout());JPanel search=strip();
            search.add(entry("Product barcode","商品条码",product));
            search.add(action("history.trace","Trace movements","查询流水",this::trace));
            search.add(action("history.source","Open source","查看来源",()->{
                int row=movements.getSelectedRow();if(row>=0)open(value(moves.get(row),"DOCUMENT_ID"));
            }));movementList.add(search,BorderLayout.NORTH);movementList.add(new JScrollPane(movements),BorderLayout.CENTER);
            tabs.addTab("",movementList);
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
        documents.addMouseListener(new java.awt.event.MouseAdapter(){@Override public void mouseClicked(java.awt.event.MouseEvent e){
            if(e.getClickCount()==2&&documents.getSelectedRow()>=0)open(value(docs.get(documents.getSelectedRow()),"DOCUMENT_ID"));
        }});
        ui.language(()->{
            tabs.setTitleAt(0,ui.actor().role().equals("CLERK")?ui.t("My documents","本人单据"):ui.t("All store documents","全店单据"));
            if(tabs.getTabCount()>1)tabs.setTitleAt(1,ui.t("Product movements","商品流水"));
            renderDocs();if(selected!=null)renderDetail();
        });
    }
    static String value(Map<String,Object> row,String... keys){
        for(String k:keys)if(row.get(k)!=null)return row.get(k).toString();return "";
    }
    void refresh(){
        docs=ui.history.list(ui.session(),query.getText().trim());
        renderDocs();mode.show(body,"list");
    }
    private void renderDocs(){
        var data=new ArrayList<Object[]>();
        for(var d:docs)data.add(new Object[]{value(d,"DOCUMENT_ID"),term(value(d,"KIND")),term(value(d,"STATUS")),
                value(d,"CONFIRMED_BY","CREATED_BY"),value(d,"CONFIRMED_AT","CREATED_AT")});
        rows(documents,data);
    }
    void movements(String barcode){product.setText(barcode);tabs.setSelectedIndex(1);trace();}
    private void trace(){
        moves=ui.history.movements(ui.session(),product.getText().trim());
        var data=new ArrayList<Object[]>();
        for(var m:moves)data.add(new Object[]{value(m,"DOCUMENT_ID"),value(m,"SOURCE_LINE_ID","LINE_ID"),
                value(m,"ACTOR_ID","CONFIRMED_BY","CREATED_BY"),value(m,"POSITION"),value(m,"QUANTITY_DELTA"),value(m,"COMMIT_ORDINAL")});
        rows(movements,data);
    }
    private void open(String id){
        selected=null;facts.setText("");
        selected=ui.history.detail(ui.session(),id);renderDetail();mode.show(body,"detail");
    }
    private String term(String code){
        return switch(code){
            case "SALE"->ui.t("Sale","销售");case "AFTERSALE"->ui.t("After-sales","售后");case "TRANSFER"->ui.t("Replenishment","上架");
            case "OPENING"->ui.t("Opening stock","期初");case "RECEIPT"->ui.t("Goods receipt","收货");case "LOSS"->ui.t("Loss","报损");
            case "REVERSAL"->ui.t("Reversal","冲销");case "CONFIRMED"->ui.t("Completed","已完成");case "CANCELLED"->ui.t("Cancelled","已取消");
            case "PENDING_REVIEW"->ui.t("Pending review","待审核");case "DRAFT"->ui.t("Draft","草稿");case "RETURNED"->ui.t("Returned","已退回");
            case "SALE_CONFIRM"->ui.t("Confirm sale","确认销售");case "AFTERSALE_CONFIRM"->ui.t("Confirm after-sales","确认售后");case "READ_FOR_AFTERSALE"->ui.t("Voucher read","凭证读取");case "SURRENDER"->ui.t("Surrendered item","交回品");case "REPLACEMENT"->ui.t("Replacement","替代品");case "PENDING"->ui.t("Pending","待处理");
            default->code;
        };
    }
    private void renderDetail(){
        var b=new StringBuilder();
        Map<String,Object> h=selected.header();
        b.append(term(value(h,"KIND"))).append("   ·   ").append(term(value(h,"STATUS"))).append('\n')
                .append(value(h,"DOCUMENT_ID")).append('\n').append(ui.t("Operator   ","经办人   "))
                .append(value(h,"CONFIRMED_BY","CREATED_BY")).append("      ").append(value(h,"CONFIRMED_AT","CREATED_AT")).append('\n');
        for(String key:List.of("TARGET_DOCUMENT_ID","REVERSED_BY","AUTHORIZED_BY","REASON"))
            if(h.get(key)!=null)b.append(caption(key)).append("   ").append(h.get(key)).append('\n');
        append(b,"Document lines","单据明细",selected.lines());append(b,"Money","款项",selected.money());
        append(b,"Stock movements","库存流水",selected.stock());append(b,"Document events","业务记录",selected.events());
        facts.setText(b.toString());facts.setCaretPosition(0);
    }
    private void append(StringBuilder b,String en,String zh,List<Map<String,Object>> records){
        if(records.isEmpty())return;b.append('\n').append(ui.t(en,zh)).append('\n');
        for(var row:records){
            var parts=new ArrayList<String>();
            row.forEach((k,v)->{
                if(v!=null && !k.equals("DOCUMENT_ID") && !k.equals("DRAFT_INPUT") && !k.equals("REQUEST_KEY")){
                    parts.add(caption(k)+"  "+display(k,v));
                }
            });
            b.append(String.join("    ·    ",parts)).append('\n');
        }
    }
    private String display(String key,Object value){
        if(key.equals("PROMOTION_SNAPSHOT")){
            if(value.equals("NONE"))return ui.t("No promotion","无促销");
            try{
                var p=Store.JSON.readTree(value.toString());
                String terms=p.path("kind").asText().equals("PERCENT")
                        ?ui.t("Pay ","按原价支付 ")+p.path("payPercent").decimalValue().toPlainString()+"%"
                        :ui.t("Spend ¥","满 ¥")+p.path("threshold").asText()+ui.t(", reduce ¥","，减 ¥")+p.path("reduction").asText();
                return p.path("id").asText()+"   "+terms+"   "+p.path("startsOn").asText()+" — "+p.path("endsOn").asText();
            }catch(Exception ignored){return value.toString();}
        }
        if(key.equals("AMOUNT_SIGNED") && value instanceof java.math.BigDecimal n)
            return (n.signum()>0?"+":"")+money(n);
        if(key.equals("LINE_KIND")||key.equals("ACTION")||key.equals("DISPOSITION_STATE"))return term(value.toString());
        return value.toString();
    }
    private String caption(String name){
        return switch(name){
            case "LINE_ID","SOURCE_LINE_ID"->ui.t("Line","行号");case "LINE_KIND","KIND"->ui.t("Type","类型");
            case "BARCODE"->ui.t("Barcode","条码");case "QUANTITY"->ui.t("Quantity","数量");case "DISPOSITION"->ui.t("Disposition","实际去向");
            case "AMOUNT","AMOUNT_SIGNED"->ui.t("Amount","金额");case "QUANTITY_DELTA"->ui.t("Change","变动");
            case "POSITION"->ui.t("Position","位置");case "COMMIT_ORDINAL"->ui.t("Commit order","提交序");
            case "ACTOR_ID","OPERATOR_ID"->ui.t("Operator","经办人");case "DETAIL_SNAPSHOT"->ui.t("Details","详情");
            case "OCCURRED_AT"->ui.t("Time","时间");case "ACTION"->ui.t("Action","操作");case "UNIT_PRICE"->ui.t("Unit price","单价");
            case "PROMOTION_SNAPSHOT"->ui.t("Offer at sale","成交促销");
            case "PRODUCT_NAME_SNAPSHOT"->ui.t("Product at sale","成交商品名");case "UNIT_SNAPSHOT"->ui.t("Unit","包装单位");
            case "UNIT_PRICE_SNAPSHOT"->ui.t("Price at sale","成交时单价");case "GROSS_AMOUNT"->ui.t("Gross","原价合计");
            case "ACTUAL_DISPOSITION"->ui.t("Actual disposition","实际去向");case "DISPOSITION_STATE"->ui.t("Disposition status","处置状态");
            case "SOURCE_POSITION"->ui.t("Source position","来源位置");case "ORIGIN"->ui.t("Origin","来源");case "LOSS_ID"->ui.t("Loss record","报损记录");
            case "EVENT_ID"->ui.t("Event number","事件号");case "VERSION"->ui.t("Version","版本");case "ORIGINAL_SALE_LINE_ID"->ui.t("Original sale line","原销售行");
            case "REVERSED_BY","REVERSE_OF_ID"->ui.t("Reversal link","冲销关联");case "TARGET_DOCUMENT_ID"->ui.t("Original document","原单");
            case "AUTHORIZED_BY"->ui.t("Authorized by","授权人");case "REASON"->ui.t("Reason","原因");
            case "REMAINING_UNITS"->ui.t("Units remaining","剩余件数");case "REMAINING_AMOUNT"->ui.t("Value remaining","剩余金额");
            case "SETTLEMENT_KIND"->ui.t("Settlement type","结算类型");case "APPLIED_AMOUNT"->ui.t("Refund or credit","退款或抵扣");
            case "REPLACEMENT_AMOUNT"->ui.t("Replacement value","替代品货值");case "USED_UNITS"->ui.t("Units used","已核销数量");case "USED_AMOUNT"->ui.t("Value used","已核销金额");
            case "MONEY_ENTRY_ID"->ui.t("Payment entry","款项流水号");case "LEG_KEY","EVENT_KEY"->ui.t("Entry reference","流水标识");
            case "STOCK_ENTRY_ID"->ui.t("Stock movement","库存流水号");case "TRANSFER_KEY"->ui.t("Transfer reference","上架调拨号");
            case "ACTUAL_PAID","PAID","PAID_AMOUNT"->ui.t("Paid","实付");case "DISCOUNT_AMOUNT"->ui.t("Discount","优惠");
            default -> name.toLowerCase(java.util.Locale.ROOT).replace('_',' ');
        };
    }
}
