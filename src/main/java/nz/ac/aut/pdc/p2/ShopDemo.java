package nz.ac.aut.pdc.p2;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import nz.ac.aut.pdc.supermarket.promotion.Promotion;

/** Populates the manual-practice store using the same business services as the desk. */
final class ShopDemo {
    private static final String MANAGER_SALE_KEY=DemoData.seedKey("SHOP-MANAGER-CHECKOUT-1");
    private final Store store;
    private final Store.Session manager, clerk;
    private final Inventory inventory;
    private final Sales sales;
    private final String date;
    private final List<String> codes=new ArrayList<>();

    private ShopDemo(Store store,LocalDate day) {
        this.store=store;
        manager=store.login("manager.demo","DemoManager26");
        clerk=store.login("clerk.a","DemoClerkA26");
        inventory=new Inventory(store);
        sales=new Sales(store);
        date=day.format(DateTimeFormatter.BASIC_ISO_DATE);
    }

    static void populate(Store store,LocalDate day) throws Exception {
        var demo=new ShopDemo(store,day);
        demo.catalog();
        Startup.checkpoint.accept("SHOP_CATALOG");
        demo.receipts();
        demo.salesAndReturns();
        demo.offer("HOUSEHOLD90",90,day.minusDays(1),day.plusDays(30),
                new Promotion.DynamicScope(Promotion.ScopeKind.CATEGORY,"HOME"));
        demo.offer("NEXT-STORE90",90,day.plusDays(31),day.plusDays(45),
                new Promotion.DynamicScope(Promotion.ScopeKind.STORE,null));
        demo.offer("PAST-SNACK80",80,day.minusDays(15),day.minusDays(2),
                new Promotion.DynamicScope(Promotion.ScopeKind.CATEGORY,"SNACKS"));
    }

    /** Called under the startup lock on one serializable transaction, for new and earlier shop stores. */
    static void addManagerPayment(Store store,Connection c) throws Exception {
        if(Sql.count(c,"SELECT COUNT(*) FROM op_result WHERE request_key=?",MANAGER_SALE_KEY)!=0)return;
        var manager=store.login("manager.demo","DemoManager26");
        var inventory=new Inventory(store);
        // A later shelf sale could block reversal of an earlier document for the same product.
        // Use an untouched shelf, then add and sell one unit together to preserve the current balance.
        var product=Sql.one(c,"""
                SELECT p.barcode FROM product p WHERE p.selling_price>0 AND NOT EXISTS
                  (SELECT 1 FROM doc_line l JOIN stock_entry s ON s.source_line_id=l.line_id
                   WHERE l.barcode=p.barcode AND s.position='S')
                ORDER BY CASE WHEN p.barcode='00183021' THEN 0 ELSE 1 END,p.barcode
                FETCH FIRST ROW ONLY
                """);
        String barcode=(String)product.get("BARCODE");
        if(barcode==null) {
            long code=99183021L;
            while(Sql.count(c,"SELECT COUNT(*) FROM product WHERE barcode=?",Long.toString(code))!=0)code++;
            barcode=Long.toString(code);
            inventory.saveProduct(manager,Store.key(),new Inventory.ProductEdit(barcode,"试用气泡水","罐",
                    new BigDecimal("3.00"),null,0,"Practice sparkling water","can","试用气泡水","罐"));
        }
        String opening=store.number("OPEN");
        inventory.opening(manager,Store.key(),opening,new Inventory.StockForm(barcode,"S",1,"Shop checkout sample"));
        Startup.checkpoint.accept("SHOP_MANAGER_OPENING");
        var sales=new Sales(store);
        var basket=List.of(new Sales.Item(store.number("SL"),barcode,1));
        sales.confirm(manager,store.number("SALE"),basket,sales.quote(manager,basket),true,MANAGER_SALE_KEY);
    }

    private static InputStream resource(String name) throws IOException {
        var stream=ShopDemo.class.getResourceAsStream("/store-examples/"+name);
        if(stream==null)throw new FileNotFoundException("Missing practice material: "+name);
        return stream;
    }
    private static ReceiptImage image(String name) throws IOException {
        try(var stream=resource(name)){return new ReceiptImage(name.substring(name.lastIndexOf('/')+1),stream.readAllBytes());}
    }
    private void catalog() throws Exception {
        store.transaction(Connection.TRANSACTION_SERIALIZABLE,c->Sql.update(c,"INSERT INTO account VALUES(?,?,?,?)",
                "clerk.trial","clerk.trial",Passwords.encode("DemoTrial26"),"CLERK"));
        for(var category:List.of(new Inventory.Category("HOME","Household","日用品",0),
                new Inventory.Category("SNACKS","Snacks","零食",0),new Inventory.Category("DRINKS","Drinks","饮料",0)))
            inventory.saveCategory(manager,Store.key(),category);
        // The grading products keep their original history; only the manual copy gets membership.
        for(String code:List.of("82000001","82000002")) {
            var p=inventory.products(manager,code).get(0);
            inventory.saveProduct(manager,Store.key(),new Inventory.ProductEdit(p.barcode(),p.name(),p.unit(),p.price(),
                    p.zeroNote(),p.version(),p.enName(),p.enUnit(),p.zhName(),p.zhUnit()),"HOME");
        }
        try(var rows=new BufferedReader(new InputStreamReader(resource("catalog.tsv"),StandardCharsets.UTF_8))) {
            rows.readLine();
            for(String row;(row=rows.readLine())!=null;) {
                var v=row.split("\\t",-1);
                codes.add(v[0]);
                inventory.saveProduct(manager,Store.key(),new Inventory.ProductEdit(v[0],v[3],v[5],new BigDecimal(v[6]),
                        null,0,v[2],v[4],v[3],v[5]),v[1]);
                opening(v[0],"W",Integer.parseInt(v[7]));
                opening(v[0],"S",Integer.parseInt(v[8]));
            }
        }
    }
    private void opening(String code,String position,int quantity) {
        if(quantity>0)inventory.opening(manager,Store.key(),store.number("OPEN"),
                new Inventory.StockForm(code,position,quantity,"Practice store opening count / 门店期初交接"));
    }
    private void offer(String id,int percent,LocalDate start,LocalDate end,Promotion.DynamicScope scope) {
        sales.savePromotion(manager,new Promotion(id,Promotion.Kind.PERCENT,BigDecimal.valueOf(percent),null,null,
                1,start.toString(),end.toString(),Set.of(),scope),0,Store.key());
    }
    private void receipts() throws IOException {
        var service=new Receipt(store);
        for(int sample=1;sample<=6;sample++) {
            String id="RCV-"+date+"-"+(6100+sample);
            int count=sample==2?24:1;
            var lines=new ArrayList<Receipt.Line>();
            for(int n=0;n<count;n++)lines.add(new Receipt.Line("RL-SHOP-"+sample+"-"+n,codes.get(n),count==1?3:n%6+1));
            String[] files=switch(sample) {
                case 1,6 -> new String[0];
                case 2 -> new String[]{"long-1","long-2","long-3"};
                default -> new String[]{"packing"};
            };
            var slots=new ArrayList<Receipt.Slot>();
            var originals=new LinkedHashMap<String,ReceiptImage>();
            for(String file:files) {
                String slot="PIC-SHOP-"+sample+"-"+file;
                var original=image("receiving/"+file+".png");
                originals.put(slot,original);slots.add(Receipt.Slot.selected(slot,1,original));
            }
            var form=new Receipt.Form(lines,"Delivery count / 到货清点",slots);
            service.save(manager,Store.key(),id,0,null,form,originals);
            if(sample==1)continue;
            service.submit(manager,Store.key(),id,1,null);
            if(sample==3 || sample==4) {
                service.returnForCorrection(manager,Store.key(),id,2,"Recount the pocket tissues / 请复点口袋纸巾","clerk.a");
                if(sample==4) {
                    var prior=service.open(clerk,id);
                    var replacement=image("receiving/recount.png");
                    String slot=slots.get(0).id();
                    var corrected=new Receipt.Form(List.of(new Receipt.Line(lines.get(0).id(),codes.get(0),2)),
                            "Two packs after recount / 已逐件复点，实到两包",List.of(Receipt.Slot.selected(slot,2,replacement)));
                    service.save(clerk,Store.key(),id,prior.version(),prior.round(),corrected,Map.of(slot,replacement));
                    service.submit(clerk,Store.key(),id,prior.version()+1,prior.round());
                }
            }
            if(sample==5)service.approve(manager,Store.key(),id,2,"Matched the delivery / 核票相符");
        }
    }
    private void salesAndReturns() throws IOException {
        var service=new AfterSale(store);
        var evidence=List.of("refund-pending","swap-approved","refund-completed","swap-completed");
        for(int n=1;n<=6;n++) {
            String stable=String.format(Locale.ROOT,"SL-SHOP-%02d",n);
            String receipt="SALE-"+date+"-"+(6200+n);
            var basket=List.of(new Sales.Item(stable,"00183023",2));
            sales.confirm(clerk,receipt,basket,sales.quote(clerk,basket),true,Store.key());
            if(n>4)continue;
            String application=ShopAfterSaleNotes.applicationId(date,n);
            service.readOriginal(clerk,application,stable,List.of(),Store.key());
            long version=service.draft(clerk,application).version();
            boolean exchange=n%2==0;
            var returned=new AfterSale.Surrender(ShopAfterSaleNotes.returnLineId(n),stable,exchange?"EXCHANGE":"REFUND",1,false,false,
                    ShopAfterSaleNotes.RETURN_REASON.stored(),ShopAfterSaleNotes.DISPOSITION.stored());
            var outgoing=exchange?List.of(new AfterSale.Outgoing("OUT-SHOP-"+n,"00183024",1,null)):List.<AfterSale.Outgoing>of();
            var input=new AfterSale.Input(List.of(returned),outgoing);
            var quote=service.preview(clerk,application,version,input);
            service.submit(clerk,application,version,input,quote,List.of(image("after-sales/"+evidence.get(n-1)+".png")),Store.key());
            if(n==1)continue;
            service.review(manager,application,++version,true,ShopAfterSaleNotes.REVIEW.stored(),Store.key());
            if(n==2)continue;
            String payment=Store.key();
            service.beginHandoff(clerk,application,version,payment,Store.key());
            service.confirm(clerk,application,version,input,quote,true,payment);
        }
    }
}
