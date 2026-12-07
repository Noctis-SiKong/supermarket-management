package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.sql.SQLException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Targeted header, event, line and ledger operations on the caller's transaction. */
final class InventoryDao {
    private InventoryDao() {}

    /** Fetch only the receipt's distinct products and their two balances on the same read connection. */
    static Map<String,Inventory.Product> productsByBarcode(Connection connection,Collection<String> barcodes) throws SQLException {
        var codes=new ArrayList<>(new LinkedHashSet<>(barcodes));
        var result=new HashMap<String,Inventory.Product>();
        // Bound each IN list while allowing receipts of any length.
        for(int start=0;start<codes.size();start+=128){
            var batch=codes.subList(start,Math.min(start+128,codes.size()));
            String parameters=String.join(",",Collections.nCopies(batch.size(),"?"));
            String sql="""
                    SELECT p.*, en.name AS en_name, en.unit AS en_unit, zh.name AS zh_name, zh.unit AS zh_unit, cm.category_id,
                           COALESCE(stock.warehouse,0) AS warehouse, COALESCE(stock.shelf,0) AS shelf
                    FROM product p
                    LEFT JOIN product_category_member cm ON cm.barcode=p.barcode
                    LEFT JOIN product_text en ON en.barcode=p.barcode AND en.locale_code='EN'
                    LEFT JOIN product_text zh ON zh.barcode=p.barcode AND zh.locale_code='ZH'
                    LEFT JOIN (
                        SELECT l.barcode,
                               SUM(CASE WHEN s.position='W' THEN CAST(s.quantity_delta AS BIGINT) ELSE 0 END) AS warehouse,
                               SUM(CASE WHEN s.position='S' THEN CAST(s.quantity_delta AS BIGINT) ELSE 0 END) AS shelf
                        FROM doc_line l JOIN stock_entry s ON s.source_line_id=l.line_id
                        WHERE l.barcode IN (%s) GROUP BY l.barcode
                    ) stock ON stock.barcode=p.barcode
                    WHERE p.barcode IN (%s)
                    """.formatted(parameters,parameters);
            var args=new ArrayList<>(batch);
            args.addAll(batch);
            for(var row:Sql.rows(connection,sql,args.toArray())){
                var code=str(row,"BARCODE");
                result.put(code,new Inventory.Product(code,str(row,"NAME"),str(row,"UNIT"),
                        (BigDecimal)row.get("SELLING_PRICE"),str(row,"ZERO_PRICE_NOTE"),number(row,"CONFIG_VERSION"),
                        number(row,"WAREHOUSE"),number(row,"SHELF"),str(row,"EN_NAME"),str(row,"EN_UNIT"),
                        str(row,"ZH_NAME"),str(row,"ZH_UNIT"),str(row,"CATEGORY_ID")));
            }
        }
        return result;
    }

    /** The document date comes only from a registered document. A prepared intent can identify
     * its own operator’s selected item, but its preparation date cannot stand in for a business date. */
    static List<DocumentChoice> recentEntries(Connection c,Store.Actor actor,String operation,DocumentKind kind) throws Exception {
        String sql="SELECT i.target_id,i.canonical_input,i.content_hash,d.created_at AS registered_at "
                +"FROM op_intent i LEFT JOIN document d ON d.document_id=i.target_id AND d.created_by=i.actor_id AND d.kind=? "
                +"WHERE i.actor_id=? AND i.kind=? AND i.target_id<>? ORDER BY i.created_at DESC,i.request_key";
        if(kind==DocumentKind.TRANSFER)sql+=" FETCH FIRST 50 ROWS ONLY";
        var rows=Sql.rows(c,sql,kind.name(),actor.id(),operation,DemoData.SEED_OPENING);
        var items=new HashMap<String,Map.Entry<String,Integer>>();
        for(var row:rows){
            String target=str(row,"TARGET_ID"),raw=str(row,"CANONICAL_INPUT");
            if(raw==null||!Store.digest(raw).equals(str(row,"CONTENT_HASH")))continue;
            var request=Store.JSON.readTree(raw);
            if(!target.equals(request.path("target").textValue()))continue;
            var input=request.path("input");
            var first=input.has("lines")?input.path("lines").path(0):input;
            String code=first.path("barcode").textValue();
            if(code!=null && first.path("quantity").isIntegralNumber())items.put(target,Map.entry(code,first.get("quantity").intValue()));
        }
        var products=productsByBarcode(c,items.values().stream().map(Map.Entry::getKey).toList());
        var choices=new ArrayList<DocumentChoice>();
        for(var row:rows){
            String target=str(row,"TARGET_ID");
            var item=items.get(target);
            var p=item==null?null:products.get(item.getKey());
            choices.add(new DocumentChoice(target,kind,DocumentChoice.businessDate(row.get("REGISTERED_AT")),"",
                    p==null?"Item details unavailable":p.displayName(false)+" · "+p.displayQuantity(item.getValue(),false),
                    p==null?"商品明细待核实":p.displayName(true)+" · "+p.displayQuantity(item.getValue(),true)));
        }
        return List.copyOf(choices);
    }

    static void require(boolean allowed, String english, String chinese) {
        if (!allowed) throw new IllegalArgumentException(english + " / " + chinese);
    }

    static void role(Store.Actor actor, String... allowed) {
        if (!List.of(allowed).contains(actor.role()))
            throw new SecurityException("This account cannot perform this action / 当前账号无权办理此操作");
    }

    static long number(Map<String,Object> row, String key) { return ((Number)row.get(key)).longValue(); }
    static String str(Map<String,Object> row, String key) { return (String)row.get(key); }
    static void text(String s, String english, String chinese) { require(s != null && !s.isBlank(), english, chinese); }
    static void units(int q) { require(q >= 1 && q <= 9999,"Enter 1–9999 whole units","数量须为 1 至 9999 的整数"); }
    static void position(String p) { require("W".equals(p) || "S".equals(p),"Choose W or S","请选择 W 或 S"); }
    static void stock(String barcode,String position,long requested,long available) {
        require(available >= requested, barcode+" ("+position+"): "+requested+" requested, "+available+" available",
                barcode+" ("+position+") 申请 "+requested+" 件，可用 "+available+" 件");
    }
    static Map<String,Object> header(Connection c,String id) throws Exception {
        var h = Sql.one(c,"SELECT * FROM DOCUMENT WHERE DOCUMENT_ID=?",id);
        require(!h.isEmpty(),"Document not found","未找到单据"); return h;
    }
    static void expected(Map<String,Object> h,long version) {
        require(number(h,"VERSION")==version,"This document changed. Reopen current details","单据已更新，请重新读取当前详情");
    }
    static void doc(Connection c,java.sql.Timestamp time,String id,String kind,String state,String actor,String reason,String input,boolean posted) throws Exception {
        String cols="DOCUMENT_ID,KIND,STATUS,CREATED_BY,CREATED_AT,REASON,VERSION,DRAFT_INPUT";
        if (posted) Sql.update(c,"INSERT INTO DOCUMENT ("+cols+",CONFIRMED_BY,CONFIRMED_AT) VALUES (?,?,?,?,?,?,1,?,?,?)",
                id,kind,state,actor,time,reason,input,actor,time);
        else Sql.update(c,"INSERT INTO DOCUMENT ("+cols+") VALUES (?,?,?,?,?,?,1,?)",
                id,kind,state,actor,time,reason,input);
    }
    static void line(Connection c,String id,String doc,String kind,String code,int q,String disposition) throws Exception {
        Sql.update(c,"INSERT INTO DOC_LINE (LINE_ID,DOCUMENT_ID,LINE_KIND,BARCODE,QUANTITY,DISPOSITION) VALUES (?,?,?,?,?,?)",
                id,doc,kind,code,q,disposition);
    }
    static String event(Connection c,java.sql.Timestamp time,String doc,long version,String action,String actor,String snapshot) throws Exception {
        String event=Store.id("EV");
        Sql.update(c,"INSERT INTO DOC_EVENT (EVENT_ID,DOCUMENT_ID,VERSION,ACTION,ACTOR_ID,OCCURRED_AT,DETAIL_SNAPSHOT) VALUES (?,?,?,?,?,?,?)",
                event,doc,version,action,actor,time,snapshot);
        return event;
    }
    static long nextEvent(Connection c,String doc) throws Exception {
        return number(Sql.one(c,"SELECT COALESCE(MAX(VERSION),0)+1 AS NEXT_VALUE FROM DOC_EVENT WHERE DOCUMENT_ID=?",doc),"NEXT_VALUE");
    }
    static String movement(Store.Tx tx,String line,String pos,int delta,String event,String review,String transfer,String reverseOf) throws Exception {
        String id=Store.id("ST");
        Sql.update(tx.c(),"INSERT INTO STOCK_ENTRY (STOCK_ENTRY_ID,SOURCE_LINE_ID,POSITION,QUANTITY_DELTA,COMMIT_ORDINAL,EVENT_KEY,RECEIPT_REVIEW_ID,TRANSFER_KEY,REVERSE_OF_ID) VALUES (?,?,?,?,?,?,?,?,?)",
                id,line,pos,delta,tx.ordinal(),event,review,transfer,reverseOf);
        return id;
    }
}

