package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/** Targeted header, event, line and ledger operations on the caller's transaction. */
final class InventoryDao {
    private InventoryDao() {}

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

