package nz.ac.aut.pdc.p2;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Timestamp;
import java.util.*;
import nz.ac.aut.pdc.shared.JsonCodec;
import nz.ac.aut.pdc.supermarket.promotion.Promotion;

/** Targeted JDBC access shared by checkout and voucher processing. No transaction ownership. */
final class SalesDao {
    static final BigDecimal ZERO = new BigDecimal("0.00");
    private SalesDao() {}

    static void require(boolean condition, String reason) {
        if (!condition) throw new IllegalArgumentException(reason);
    }
    static void id(String value) {
        require(value != null && value.matches("[A-Za-z0-9_.:-]{1,64}"), "Invalid stable ID / 单号或行号无效");
    }
    static void quantity(int value) {
        require(value >= 1 && value <= 9999, "Quantity must be 1–9999 / 数量须为1至9999");
    }
    static void role(Store.Actor actor, String... allowed) {
        require(Arrays.asList(allowed).contains(actor.role()), "Not authorized / 当前角色无权办理");
    }
    static String str(Map<String,Object> row, String key) { return (String) row.get(key); }
    static BigDecimal money(Map<String,Object> row,String key) { return (BigDecimal) row.get(key); }
    static int num(Map<String,Object> row,String key) { return ((Number)row.get(key)).intValue(); }
    static long version(Map<String,Object> row) { return ((Number)row.get("VERSION")).longValue(); }
    static String digest(Object data) {
        return JsonCodec.hash(JsonCodec.write(data).getBytes(StandardCharsets.UTF_8));
    }
    static String detail(Object data) { return JsonCodec.write(data); }
    static Map<String,Object> product(Connection c,String barcode) throws Exception {
        var row=Sql.one(c,"select barcode,name,unit,selling_price from product where barcode=?",barcode);
        require(!row.isEmpty(),"Unknown product / 未找到商品 " + barcode);
        return row;
    }
    static void shelf(Connection c,String barcode,int requested) throws Exception {
        long available=CounterProtection.availableShelf(c,barcode);
        require(requested<=available,barcode+" · Shelf shortage: "+requested+" requested, "+available+
                " available for handover / "+barcode+" 在架可交付数量不足，需 "+requested+" 件，当前可交付 "+available+" 件");
    }
    static List<Sales.Offer> offers(Connection c,String where,Object... args) throws Exception {
        var result=new ArrayList<Sales.Offer>();
        for(var row:Sql.rows(c,"select * from promotion "+where+" order by promotion_id",args)) {
            String id=str(row,"PROMOTION_ID");
            Set<String> scope=new TreeSet<>();
            for(var item:Sql.rows(c,"select barcode from promotion_scope where promotion_id=? order by barcode",id))
                scope.add(str(item,"BARCODE"));
            String percent=str(row,"PAY_PERCENT");
            var kind=Promotion.ScopeKind.valueOf(str(row,"SCOPE_KIND"));
            var dynamic=kind==Promotion.ScopeKind.PRODUCTS?null:new Promotion.DynamicScope(kind,str(row,"CATEGORY_ID"));
            var promotion=new Promotion(id,Promotion.Kind.valueOf(str(row,"KIND")),percent==null?null:new BigDecimal(percent),
                    money(row,"THRESHOLD_AMOUNT"),money(row,"REDUCTION"),(Integer)row.get("PRIORITY"),
                    row.get("STARTS_ON").toString(),row.get("ENDS_ON").toString(),scope,dynamic);
            result.add(new Sales.Offer(promotion,((Number)row.get("CONFIG_VERSION")).longValue()));
        }
        return result;
    }
    static String promotionSnapshot(Promotion p) {
        return promotionSnapshot(p,p==null?null:p.dynamicScope());
    }
    static String promotionSnapshot(Promotion p,Promotion.DynamicScope origin) {
        if(p==null) return "NONE";
        var fields=new TreeMap<String,Object>();
        fields.put("id",p.promotionId()); fields.put("kind",p.kind().name());
        fields.put("priority",p.priority()); fields.put("payPercent",p.payPercent());
        fields.put("threshold",p.threshold()); fields.put("reduction",p.reduction());
        fields.put("startsOn",p.startsOn()); fields.put("endsOn",p.endsOn());
        fields.put("barcodes",new TreeSet<>(p.barcodes()));
        if(origin!=null)fields.put("scope",origin);
        return detail(fields);
    }
    static void document(Store.Tx tx,String kind,String status,boolean posted,String input) throws Exception {
        Sql.update(tx.c(),"insert into document(document_id,kind,status,created_by,created_at,confirmed_by,confirmed_at,version,draft_input) values(?,?,?,?,?,?,?,1,?)",
                tx.target(),kind,status,tx.actor().id(),tx.time(),posted?tx.actor().id():null,posted?tx.time():null,input);
    }
    static String event(Store.Tx tx,String action,Object details) throws Exception {
        String event=Store.id("EV");
        Number ordinal=(Number)Sql.one(tx.c(),"select coalesce(max(version),0)+1 as n from doc_event where document_id=?",tx.target()).get("N");
        Sql.update(tx.c(),"insert into doc_event(event_id,document_id,version,action,actor_id,occurred_at,detail_snapshot) values(?,?,?,?,?,?,?)",
                event,tx.target(),ordinal.longValue(),action,tx.actor().id(),tx.time(),detail(details));
        return event;
    }
    static void line(Store.Tx tx,String id,String kind,String barcode,int quantity,String disposition) throws Exception {
        Sql.update(tx.c(),"insert into doc_line(line_id,document_id,line_kind,barcode,quantity,disposition) values(?,?,?,?,?,?)",
                id,tx.target(),kind,barcode,quantity,disposition);
    }
    static void issueStock(Store.Tx tx,String line,int quantity) throws Exception {
        Sql.update(tx.c(),"insert into stock_entry(stock_entry_id,source_line_id,position,quantity_delta,commit_ordinal,event_key) values(?,?,'S',?,?,?)",
                Store.id("ST"),line,-quantity,tx.ordinal(),tx.key()+"/S/"+line);
    }
    static void money(Store.Tx tx,BigDecimal net) throws Exception {
        Sql.update(tx.c(),"insert into money_entry(money_entry_id,document_id,amount_signed,request_key,leg_key) values(?,?,?,?,?)",
                Store.id("M"),tx.target(),net,tx.key(),"SETTLEMENT");
    }
    static Map<String,Object> draft(Connection c,Store.Actor a,String target) throws Exception {
        var row=Sql.one(c,"select d.* from document d join aftersale s on s.document_id=d.document_id where d.document_id=?",target);
        require("DRAFT".equals(str(row,"STATUS")) && a.id().equals(str(row,"CREATED_BY")),"Draft unavailable for this account / 当前账号无法办理该草稿");
        return row;
    }
    static void match(long actual,long expected) {
        require(actual==expected,"Draft has changed. Reopen it / 草稿已更新，请重新读取");
    }
    static AfterSale.Original original(Connection c,String line) throws Exception {
        var row=Sql.one(c,"""
                select l.line_id,l.document_id,l.barcode,l.quantity,d.confirmed_at,s.* from doc_line l
                join sale_line s on s.line_id=l.line_id join document d on d.document_id=l.document_id
                where l.line_id=? and d.status='CONFIRMED' and d.kind='SALE'
                """,line);
        require(!row.isEmpty(),"Voucher unavailable / 凭证不可用");
        int remaining=num(row,"QUANTITY");
        BigDecimal available=money(row,"PAID_AMOUNT");
        for(var r:Sql.rows(c,"select r.amount,r.effect,l.quantity from redemption r join doc_line l on l.line_id=r.source_line_id where r.original_sale_line_id=?",line)) {
            int sign="CONSUME".equals(r.get("EFFECT"))?1:-1;
            remaining-=sign*num(r,"QUANTITY");
            available=available.subtract(money(r,"AMOUNT").multiply(BigDecimal.valueOf(sign)));
        }
        return new AfterSale.Original(str(row,"DOCUMENT_ID"),line,str(row,"BARCODE"),str(row,"PRODUCT_NAME_SNAPSHOT"),
                ((Timestamp)row.get("CONFIRMED_AT")).toInstant().toString(),num(row,"QUANTITY"),money(row,"UNIT_PRICE_SNAPSHOT"),
                money(row,"DISCOUNT_AMOUNT"),money(row,"PAID_AMOUNT"),remaining,available,str(row,"PROMOTION_SNAPSHOT"),Sales.ProductText.from(row));
    }
    static List<String> traceSet(Map<String,Object> row) {
        var values=JsonCodec.tree(str(row,"DETAIL_SNAPSHOT")).required("returned_sale_line_ids");
        var result=new ArrayList<String>();
        values.forEach(v->result.add(v.textValue()));
        return result;
    }
    static List<Map<String,Object>> traces(Connection c,String draft,String reader) throws Exception {
        return Sql.rows(c,"""
                select t.sale_id,t.request_key,e.detail_snapshot from read_trace t join doc_event e on e.event_id=t.event_id
                where t.draft_id=? and t.reader_id=? order by e.version
                """,draft,reader);
    }
}
