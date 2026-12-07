package nz.ac.aut.pdc.p2;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.time.*;
import java.util.*;
import nz.ac.aut.pdc.shared.JsonCodec;
import nz.ac.aut.pdc.supermarket.promotion.Promotion;
import nz.ac.aut.pdc.supermarket.sales.Pricing;
import static nz.ac.aut.pdc.p2.SalesDao.*;

/** Checkout and whole-promotion maintenance application services. */
public final class Sales {
    public record Item(String lineId,String barcode,int quantity) {}
    /** Presentation-only snapshots stay out of payment-intent fingerprints and the original monetary receipt. */
    public record ProductText(String nameEn,String nameZh,String unitEn,String unitZh,String originalUnit) {
        static ProductText from(Inventory.Product p) {
            return new ProductText(p.displayName(false),p.displayName(true),p.displayUnit(false),p.displayUnit(true),p.unit());
        }
        static ProductText from(Map<String,Object> row) {
            return new ProductText(str(row,"PRODUCT_NAME_EN_SNAPSHOT"),str(row,"PRODUCT_NAME_ZH_SNAPSHOT"),
                    str(row,"UNIT_EN_SNAPSHOT"),str(row,"UNIT_ZH_SNAPSHOT"),str(row,"UNIT_SNAPSHOT"));
        }
        String name(boolean chinese,String barcode,String raw) {
            return Inventory.displayName(Objects.toString(barcode,""),Objects.toString(raw,""),chinese?nameZh:nameEn,chinese);
        }
        String unit(boolean chinese) {
            return Inventory.displayUnit(Objects.toString(originalUnit,""),chinese?unitZh:unitEn,chinese);
        }
    }
    public static String presentName(Map<String,Object> row,boolean chinese) {
        return ProductText.from(row).name(chinese,str(row,"BARCODE"),str(row,"PRODUCT_NAME_SNAPSHOT"));
    }
    public static String presentUnit(Map<String,Object> row,boolean chinese) {return ProductText.from(row).unit(chinese);}
    public record SaleLine(String lineId,String barcode,String name,String unit,int quantity,BigDecimal price,
                           BigDecimal gross,BigDecimal discount,BigDecimal paid,boolean eligible,@JsonIgnore ProductText text) {
        public String displayName(boolean chinese){return text==null?name:text.name(chinese,barcode,name);}
        public String displayUnit(boolean chinese){return text==null?unit:text.unit(chinese);}
    }
    public record Candidate(String promotion,BigDecimal paid) {}
    public record Quote(List<SaleLine> lines,BigDecimal gross,BigDecimal discount,BigDecimal paid,String promotion,
                        List<Candidate> candidates,String basis) {}
    public record Offer(Promotion promotion,long version) {}
    public record ConfirmInput(String target,List<Item> items,String basis,boolean cashConfirmed) {}
    private record Calculated(Quote quote,String snapshot) {}
    private final Store store;
    public Sales(Store store) { this.store=store; }

    public List<Offer> promotions(Store.Session s) {
        return store.read(s,(c,a)->{role(a,"ADMIN","MANAGER");return offers(c,"");});
    }
    public Offer promotion(Store.Session s,String id) {
        return store.read(s,(c,a)->{
            role(a,"ADMIN","MANAGER");
            var rows=offers(c,"where promotion_id=?",id);
            require(!rows.isEmpty(),"Unknown promotion / 活动不存在");
            return rows.get(0);
        });
    }
    public String savePromotion(Store.Session s,Promotion p,long expected,String key) {
        id(p.promotionId());
        String snap=promotionSnapshot(p);
        return store.write(s,key,"PROMOTION_SAVE",p.promotionId(),Map.of("version",expected,"offer",snap),tx->{
            role(tx.actor(),"ADMIN","MANAGER");
            var c=tx.c();
            var current=offers(c,"where promotion_id=?",p.promotionId());
            require((current.isEmpty() && expected==0)||(!current.isEmpty() && current.get(0).version()==expected),
                    "Promotion changed. Check discount and scope / 活动资料已更新，请重新核对折扣和适用商品");
            for(String code:p.barcodes()) product(c,code);
            String category=p.dynamicScope()==null?null:p.dynamicScope().categoryId();
            if(category!=null)require(!Sql.one(c,"select category_id from product_category where category_id=?",category).isEmpty(),
                    "Category unavailable / 所选商品大类不可用");
            var start=Date.valueOf(p.startsOn()); var end=Date.valueOf(p.endsOn());
            String percent=p.payPercent()==null?null:p.payPercent().toPlainString();
            if(expected==0) {
                Sql.update(c,"insert into promotion(promotion_id,config_version,kind,starts_on,ends_on,priority,pay_percent,threshold_amount,reduction,scope_kind,category_id) values(?,1,?,?,?,?,?,?,?,?,?)",
                        p.promotionId(),p.kind().name(),start,end,p.priority(),percent,p.threshold(),p.reduction(),p.scopeKind().name(),category);
            } else {
                int changed=Sql.update(c,"update promotion set config_version=config_version+1,kind=?,starts_on=?,ends_on=?,priority=?,pay_percent=?,threshold_amount=?,reduction=?,scope_kind=?,category_id=? where promotion_id=? and config_version=?",
                        p.kind().name(),start,end,p.priority(),percent,p.threshold(),p.reduction(),p.scopeKind().name(),category,p.promotionId(),expected);
                require(changed==1,"Promotion changed / 活动资料已更新");
                Sql.update(c,"delete from promotion_scope where promotion_id=?",p.promotionId());
            }
            for(String code:new TreeSet<>(p.barcodes())) Sql.update(c,"insert into promotion_scope values(?,?)",p.promotionId(),code);
            return detail(Map.of("target",p.promotionId(),"version",expected+1));
        });
    }

    public Quote quote(Store.Session s,List<Item> basket) {
        return store.read(s,(c,a)->{role(a,"CLERK","MANAGER");return calculate(c,basket,store.now()).quote();});
    }
    private Calculated calculate(Connection c,List<Item> basket,Instant now) throws Exception {
        require(!basket.isEmpty(),"Choose a product / 请选择商品");
        Map<String,Item> combined=new LinkedHashMap<>();
        Set<String> ids=new HashSet<>();
        for(var item:basket) {
            id(item.lineId()); quantity(item.quantity());
            require(ids.add(item.lineId()),"Repeated line number / 行号重复");
            combined.merge(item.barcode(),item,(first,second)->new Item(first.lineId(),first.barcode(),Math.addExact(first.quantity(),second.quantity())));
        }
        var pricingLines=new ArrayList<Pricing.Line>();
        var products=new HashMap<String,Inventory.Product>();
        for(var item:combined.values()) {
            quantity(item.quantity());
            var p=Inventory.product(c,item.barcode());
            shelf(c,item.barcode(),item.quantity());
            products.put(item.lineId(),p);
            pricingLines.add(new Pricing.Line(item.lineId(),item.barcode(),p.name(),p.price(),item.quantity()));
        }
        Date day=Date.valueOf(now.atZone(ZoneId.of("Asia/Shanghai")).toLocalDate());
        var active=new ArrayList<Promotion>();
        var dynamic=new HashMap<String,Promotion.DynamicScope>();
        for(var offer:offers(c,"where starts_on<=? and ends_on>=?",day,day)) {
            Promotion p=offer.promotion();
            if(p.dynamicScope()==null) {
                active.add(p);
            } else {
                var matched=new TreeSet<String>();
                for(var item:products.values())
                    if(p.scopeKind()==Promotion.ScopeKind.STORE || p.dynamicScope().categoryId().equals(item.categoryId()))
                        matched.add(item.barcode());
                if(!matched.isEmpty()){
                    active.add(p.matchedProducts(matched));
                    dynamic.put(p.promotionId(),p.dynamicScope());
                }
            }
        }
        var pricing=new Pricing();
        var result=pricing.quote(pricingLines,active,now);
        var candidates=new ArrayList<Candidate>();
        var dynamicBasis=new TreeMap<String,String>();
        for(var p:active) {
            var single=pricing.quote(pricingLines,List.of(p),now);
            if(single.promotion()!=null) {
                candidates.add(new Candidate(p.promotionId(),single.paidTotal()));
                if(dynamic.containsKey(p.promotionId()))
                    dynamicBasis.put(p.promotionId(),promotionSnapshot(p,dynamic.get(p.promotionId())));
            }
        }
        var lines=new ArrayList<SaleLine>();
        for(int i=0;i<pricingLines.size();i++) {
            var l=pricingLines.get(i);var r=result.lines().get(i);
            var p=products.get(l.lineId());
            lines.add(new SaleLine(l.lineId(),l.barcode(),l.productName(),p.unit(),l.quantity(),l.unitPrice(),
                    r.grossAmount(),r.discountAmount(),r.paidAmount(),r.promotionApplicable(),ProductText.from(p)));
        }
        String promo=result.promotion()==null?"NONE":result.promotion().promotionId();
        String snap=promotionSnapshot(result.promotion(),dynamic.get(promo));
        String basis=digest(dynamicBasis.isEmpty()?List.of(lines,candidates,snap):List.of(lines,candidates,snap,dynamicBasis));
        return new Calculated(new Quote(List.copyOf(lines),result.grossTotal(),result.discountTotal(),result.paidTotal(),promo,List.copyOf(candidates),basis),snap);
    }

    public String confirm(Store.Session s,String target,List<Item> basket,Quote reviewed,boolean cashConfirmed,String key) {
        return confirm(s,target,basket,reviewed,cashConfirmed,key,null);
    }
    public String confirm(Store.Session s,String target,List<Item> basket,Quote reviewed,boolean cashConfirmed,String key,String replaces) {
        return post(s,new ConfirmInput(target,List.copyOf(basket),reviewed.basis(),cashConfirmed),key,replaces);
    }
    public String retry(Store.Session s,String canonical,String key) {
        var request=JsonCodec.tree(canonical);
        if(request.has("input") && request.has("version") && request.get("version").asInt()==1 && !request.has("basis")) request=request.required("input");
        return post(s,JsonCodec.read(request.toString(),ConfirmInput.class),key,null);
    }
    private String post(Store.Session s,ConfirmInput input,String key,String replaces) {
        id(input.target());
        require(input.cashConfirmed(),"Verify payment first / 请确认顾客交款");
        return store.write(s,key,"SALE_CONFIRM",input.target(),input,replaces,tx->{
            role(tx.actor(),"CLERK","MANAGER");
            var calc=calculate(tx.c(),input.items(),tx.time().toInstant());
            var q=calc.quote();
            require(q.basis().equals(input.basis()),"Quote changed. Preview again / 报价已变，请重新预览");
            document(tx,"SALE","CONFIRMED",true,null);
            Sql.update(tx.c(),"insert into sale values(?,?,?,?,?,?,1)",tx.target(),q.promotion().equals("NONE")?null:q.promotion(),calc.snapshot(),
                    q.gross(),q.discount(),q.paid());
            for(var l:q.lines()) {
                line(tx,l.lineId(),"SALE",l.barcode(),l.quantity(),null);
                insertSaleLine(tx.c(),l,calc.snapshot());
                issueStock(tx,l.lineId(),l.quantity());
                store.hit("PARTIAL");
            }
            money(tx,q.paid());
            event(tx,"SALE_CONFIRM",Map.of("key",key,"paid",q.paid()));
            var balances=new TreeMap<String,Long>();
            for(var l:q.lines()) balances.put(l.barcode(),Sql.balance(tx.c(),l.barcode(),"S"));
            return detail(Map.of("target",tx.target(),"actor",tx.actor().id(),"amount",q.paid(),"lines",q.lines(),
                    "shelf",balances,"promotion",calc.snapshot(),"ordinal",tx.ordinal()));
        });
    }

    private static void insertSaleLine(Connection c,SaleLine l,String promotion) throws Exception {
        Sql.update(c,"""
                insert into sale_line(line_id,product_name_snapshot,unit_snapshot,unit_price_snapshot,eligible,promotion_snapshot,
                gross_amount,discount_amount,paid_amount,product_name_en_snapshot,product_name_zh_snapshot,unit_en_snapshot,unit_zh_snapshot)
                values(?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,l.lineId(),l.name(),l.unit(),l.price(),l.eligible()?1:0,promotion,l.gross(),l.discount(),l.paid(),
                l.text().nameEn(),l.text().nameZh(),l.text().unitEn(),l.text().unitZh());
    }

    static void seedSale(Connection c) throws Exception {
        var p=Inventory.product(c,"82000003");
        BigDecimal paid=new BigDecimal("16.00");
        var l=new SaleLine("SL-DEMO-01",p.barcode(),p.name(),p.unit(),2,p.price(),paid,ZERO,paid,false,ProductText.from(p));
        Sql.update(c,"insert into sale values('SALE-DEMO-01',NULL,'NONE',16,0,16,1)");
        insertSaleLine(c,l,"NONE");
    }
}
