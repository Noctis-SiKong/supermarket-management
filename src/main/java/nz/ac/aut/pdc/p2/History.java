package nz.ac.aut.pdc.p2;

import java.util.*;

/** Management traceability and operator-scoped queries. A document number conveys no authority. */
public final class History {
    public record Detail(Map<String,Object> header,List<Map<String,Object>> lines,List<Map<String,Object>> events,
                         List<Map<String,Object>> stock,List<Map<String,Object>> money) {}
    private final Store store;
    public History(Store store){this.store=store;}

    private static final String HEAD="d.document_id,d.kind,d.status,d.created_by,d.created_at,d.confirmed_by,d.confirmed_at,d.version,d.reason";
    // A correction grant closes on resubmission. Historical receipt detail and originals then require management.
    private static final String OWN="(d.created_by=? OR d.confirmed_by=? OR (d.kind<>'RECEIPT' AND EXISTS "
            +"(SELECT 1 FROM doc_event ev WHERE ev.document_id=d.document_id AND ev.actor_id=?)))";

    public List<Map<String,Object>> list(Store.Session session,String filter) {
        String text=filter==null?"":filter.trim();
        DocumentKind kind=DocumentKind.matching(text);
        java.time.LocalDate date=businessDate(text);
        String term=store.internalNumber(text).toUpperCase(Locale.ROOT);
        return store.read(session,(c,a)->{
            String q="SELECT "+HEAD+" FROM document d WHERE (d.kind<>'RECEIPT' OR d.status<>'DRAFT' OR d.created_by=?) ";
            var args=new ArrayList<Object>();
            args.add(a.id());
            if(kind!=null){
                q+="AND d.kind=? ";args.add(kind.name());
            } else if(date!=null){
                q+="AND COALESCE(d.confirmed_at,d.created_at)>=? AND COALESCE(d.confirmed_at,d.created_at)<? ";
                for(var day:List.of(date,date.plusDays(1)))
                    args.add(java.sql.Timestamp.from(day.atStartOfDay(Startup.BUSINESS_ZONE).toInstant()));
            } else if(!text.isEmpty()){
                q+="AND (LOCATE(?,UPPER(d.document_id))>0 OR LOCATE(?,d.kind)>0 OR LOCATE(?,CHAR(DATE(COALESCE(d.confirmed_at,d.created_at))))>0) ";
                args.addAll(List.of(term,term,term));
            }
            if(a.role().equals("CLERK")) {q+="AND "+OWN;args.addAll(List.of(a.id(),a.id(),a.id()));}
            return Sql.rows(c,q+" ORDER BY d.created_at DESC,d.document_id",args.toArray());
        });
    }
    private static java.time.LocalDate businessDate(String text) {
        if(text.length()!=10)return null;
        try{return java.time.LocalDate.parse(text);}catch(java.time.format.DateTimeParseException e){return null;}
    }
    public Detail detail(Store.Session session,String number) {
        String id=store.internalNumber(number);
        return store.read(session,(c,a)->{
            boolean clerk=a.role().equals("CLERK");
            var header=Sql.one(c,"SELECT "+HEAD+" FROM document d WHERE d.document_id=?"+(clerk?" AND "+OWN:""),
                    clerk?new Object[]{id,a.id(),a.id(),a.id()}:new Object[]{id});
            if(header.isEmpty()) throw new SecurityException("Document unavailable for this account / 当前账号无法查看该单据");
            long lastVisible=Long.MAX_VALUE;
            if("RECEIPT".equals(header.get("KIND"))){
                var receipt=Receipt.load(c,id);
                Receipt.readAccess(a,receipt);
                if(Receipt.awaitingAnotherCorrector(a,receipt))lastVisible=receipt.returnedVersion()+1;
            }
            var lines=Sql.rows(c,"SELECT l.*,s.product_name_snapshot,s.unit_snapshot,s.unit_price_snapshot,s.gross_amount,s.discount_amount,s.paid_amount,"
                    +"s.product_name_en_snapshot,s.product_name_zh_snapshot,s.unit_en_snapshot,s.unit_zh_snapshot,"
                    +"s.promotion_snapshot FROM doc_line l LEFT JOIN sale_line s ON s.line_id=l.line_id WHERE l.document_id=? ORDER BY l.line_id",id);
            for(var l:lines) {
                if(l.get("PAID_AMOUNT")!=null) {
                    var used=Sql.one(c,"SELECT COALESCE(SUM(CASE WHEN r.effect='CONSUME' THEN x.quantity ELSE -x.quantity END),0) AS USED_UNITS,"
                        +" COALESCE(SUM(CASE WHEN r.effect='CONSUME' THEN r.amount ELSE -r.amount END),0) AS USED_AMOUNT FROM redemption r "
                        +"JOIN doc_line x ON x.line_id=r.source_line_id WHERE r.original_sale_line_id=?",l.get("LINE_ID"));
                    l.put("REMAINING_UNITS",((Number)l.get("QUANTITY")).intValue()-((Number)used.get("USED_UNITS")).intValue());
                    l.put("REMAINING_AMOUNT",((java.math.BigDecimal)l.get("PAID_AMOUNT")).subtract((java.math.BigDecimal)used.get("USED_AMOUNT")));
                }
                if("SURRENDER".equals(l.get("LINE_KIND"))) {
                    l.putAll(Sql.one(c,"SELECT r.original_sale_line_id,r.kind AS settlement_kind,r.amount AS applied_amount,s.product_name_snapshot,s.unit_snapshot,"
                            +"s.product_name_en_snapshot,s.product_name_zh_snapshot,s.unit_en_snapshot,s.unit_zh_snapshot "
                            +"FROM redemption r JOIN sale_line s ON s.line_id=r.original_sale_line_id WHERE r.source_line_id=?",l.get("LINE_ID")));
                } else if("REPLACEMENT".equals(l.get("LINE_KIND"))) {
                    l.putAll(Sql.one(c,"SELECT product_name_snapshot,unit_price_snapshot,replacement_amount,product_name_en_snapshot,product_name_zh_snapshot,"
                            +"unit_en_snapshot,unit_zh_snapshot FROM replacement WHERE line_id=?",l.get("LINE_ID")));
                } else if(l.get("PAID_AMOUNT")==null && l.get("BARCODE") instanceof String code) {
                    // Receiving and other stock records reference a barcode, without a sale-time description.
                    var names=Sql.one(c,"SELECT p.name,p.unit,en.name AS en_name,en.unit AS en_unit,zh.name AS zh_name,zh.unit AS zh_unit "
                            +"FROM product p LEFT JOIN product_text en ON en.barcode=p.barcode AND en.locale_code='EN' "
                            +"LEFT JOIN product_text zh ON zh.barcode=p.barcode AND zh.locale_code='ZH' WHERE p.barcode=?",code);
                    for(String locale:List.of("EN","ZH")){
                        boolean chinese=locale.equals("ZH");
                        l.put("CURRENT_NAME_"+locale,Inventory.displayName(code,(String)names.get("NAME"),(String)names.get(locale+"_NAME"),chinese));
                        l.put("CURRENT_UNIT_"+locale,Inventory.displayUnit((String)names.get("UNIT"),(String)names.get(locale+"_UNIT"),chinese));
                    }
                }
                var loss=Sql.one(c,"SELECT loss_id,origin,source_position,disposition AS actual_disposition,disposition_state FROM loss_record WHERE source_line_id=?",l.get("LINE_ID"));
                l.putAll(loss);
            }
            var events=Sql.rows(c,"SELECT event_id,version,action,actor_id,occurred_at,detail_snapshot FROM doc_event "
                    +"WHERE document_id=? AND version<=? ORDER BY version",id,lastVisible);
            if("RECEIPT".equals(header.get("KIND"))){
                for(var event:events)if(List.of("SAVE_DRAFT","SAVE_CORRECTION").contains(event.get("ACTION"))
                        && !a.id().equals(event.get("ACTOR_ID")))event.remove("DETAIL_SNAPSHOT");
            }
            if("AFTERSALE".equals(header.get("KIND"))){
                attachClosingBalances(lines,events);
                header.putAll(Sql.one(c,"select x.application_version,x.decision,x.review_reason,x.reviewed_at,u.username as reviewer "
                        +"from aftersale_application x left join account u on u.account_id=x.reviewed_by "
                        +"where x.document_id=? order by x.application_version desc fetch first row only",id));
            }
            if(clerk && "AFTERSALE".equals(header.get("KIND"))) {
                // A trace is auditable. Looking up the clerk's own document must not redisclose a customer's voucher.
                for(var event:events) event.remove("DETAIL_SNAPSHOT");
            }
            var stock=Sql.rows(c,"SELECT l.barcode,s.* FROM doc_line l JOIN stock_entry s ON s.source_line_id=l.line_id WHERE l.document_id=? ORDER BY s.commit_ordinal,s.event_key",id);
            var money=Sql.rows(c,"SELECT * FROM money_entry WHERE document_id=? ORDER BY money_entry_id",id);
            var reverse=Sql.one(c,"SELECT document_id AS reversed_by FROM reversal WHERE target_document_id=?",id);
            header.putAll(reverse);
            header.putAll(Sql.one(c,"SELECT target_document_id,authorized_by FROM reversal WHERE document_id=?",id));
            return new Detail(header,lines,events,stock,money);
        });
    }

    private static void attachClosingBalances(List<Map<String,Object>> lines,List<Map<String,Object>> events){
        // The confirmation event records the actual allocation order. The last allocation for each
        // original is its balance when this document closed, even after a later return or reversal.
        var lastByOriginal=new HashMap<String,com.fasterxml.jackson.databind.JsonNode>();
        for(var event:events)if("AFTERSALE_CONFIRM".equals(event.get("ACTION"))){
            var saved=nz.ac.aut.pdc.shared.JsonCodec.tree((String)event.get("DETAIL_SNAPSHOT"));
            for(var allocation:saved.required("dispositions"))
                lastByOriginal.put(allocation.required("original").asText(),allocation);
        }
        for(var line:lines){
            var closing=lastByOriginal.get(line.get("ORIGINAL_SALE_LINE_ID"));
            if(closing!=null){
                line.put("CLOSING_UNITS",closing.required("remaining").intValue());
                line.put("CLOSING_AMOUNT",closing.required("remainingAmount").decimalValue());
            }
        }
    }

    public List<Map<String,Object>> movements(Store.Session session,String barcode) {return movements(session,barcode,null);}
    public List<Map<String,Object>> movements(Store.Session session,String barcode,String position) {
        String order=" ORDER BY s.commit_ordinal,s.event_key";
        return position==null
                ? movementRows(session," WHERE l.barcode=?"+order,barcode)
                : movementRows(session," WHERE l.barcode=? AND s.position=?"+order,barcode,position);
    }

    static final int RECENT_MOVEMENT_LIMIT=50;
    public List<Map<String,Object>> recentMovements(Store.Session session) {
        return movementRows(session," ORDER BY s.commit_ordinal DESC,s.event_key FETCH FIRST "+RECENT_MOVEMENT_LIMIT+" ROWS ONLY");
    }

    private List<Map<String,Object>> movementRows(Store.Session session,String filterAndOrder,Object... args) {
        return store.read(session,(c,a)->{
            InventoryDao.role(a,"MANAGER","ADMIN");
            return Sql.rows(c,"""
                    SELECT l.document_id,l.line_id,l.barcode,s.stock_entry_id,s.position,s.quantity_delta,s.commit_ordinal,
                           i.actor_id,r.completed_at,s.reverse_of_id,p.name,en.name AS en_name,zh.name AS zh_name
                    FROM stock_entry s JOIN doc_line l ON l.line_id=s.source_line_id
                    JOIN op_result r ON r.commit_ordinal=s.commit_ordinal JOIN op_intent i ON i.request_key=r.request_key
                    JOIN product p ON p.barcode=l.barcode
                    LEFT JOIN product_text en ON en.barcode=p.barcode AND en.locale_code='EN'
                    LEFT JOIN product_text zh ON zh.barcode=p.barcode AND zh.locale_code='ZH'
                    """+filterAndOrder,args);
        });
    }
}
