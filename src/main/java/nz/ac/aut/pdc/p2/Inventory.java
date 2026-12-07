package nz.ac.aut.pdc.p2;

import java.math.BigDecimal;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import static nz.ac.aut.pdc.p2.InventoryDao.*;

/** Catalog, opening entries and transfers. The GUI submits a stable target and request key. */
public final class Inventory {
    public record Product(String barcode,String name,String unit,BigDecimal price,String zeroNote,long version,long warehouse,long shelf,
                          String enName,String enUnit,String zhName,String zhUnit,String categoryId) {
        public Product(String barcode,String name,String unit,BigDecimal price,String zeroNote,long version,long warehouse,long shelf,
                       String enName,String enUnit,String zhName,String zhUnit) {
            this(barcode,name,unit,price,zeroNote,version,warehouse,shelf,enName,enUnit,zhName,zhUnit,null);
        }
        public Product(String barcode,String name,String unit,BigDecimal price,String zeroNote,long version,long warehouse,long shelf){
            this(barcode,name,unit,price,zeroNote,version,warehouse,shelf,null,null,null,null);
        }
        public String displayName(boolean chinese){return Inventory.displayName(barcode,name,chinese?zhName:enName,chinese);}
        public String displayUnit(boolean chinese){return Inventory.displayUnit(unit,chinese?zhUnit:enUnit,chinese);}
        public String quantityUnit(long quantity,boolean chinese){
            String shown=displayUnit(chinese);
            if(!chinese&&quantity!=1)shown=switch(shown){case "box"->"boxes";case "pack","piece","unit","carton","can","bag","bottle"->shown+"s";default->shown;};
            return shown;
        }
        public String displayQuantity(int quantity,boolean chinese){return quantity+(chinese?"":" ")+quantityUnit(quantity,chinese);}
    }
    public static String displayName(String barcode,String name,String text,boolean chinese){
        if(text!=null&&!text.isBlank())return text;
        return name==null || name.isBlank()?barcode:name;
    }
    public static String displayUnit(String unit,String text,boolean chinese){
        if(text!=null&&!text.isBlank())return text;
        if(unit==null||unit.isBlank())return "";
        if(matchesLanguage(unit,chinese))return unit;
        return switch(unit.toLowerCase(java.util.Locale.ROOT)){
            case "件","piece","pieces","pc","pcs"->chinese?"件":"piece";
            case "个","unit","units","each"->chinese?"个":"unit";
            case "盒","box","boxes"->chinese?"盒":"box";case "包","pack","packs"->chinese?"包":"pack";
            case "袋","bag","bags"->chinese?"袋":"bag";case "瓶","bottle","bottles"->chinese?"瓶":"bottle";
            case "箱","carton","cartons"->chinese?"箱":"carton";case "罐","can","cans"->chinese?"罐":"can";
            default->unit;};
    }
    private static boolean matchesLanguage(String text,boolean chinese){
        boolean han=text.codePoints().anyMatch(cp->Character.UnicodeScript.of(cp)==Character.UnicodeScript.HAN);
        boolean hasLetters=text.codePoints().anyMatch(Character::isLetter);
        return !hasLetters || chinese==han;
    }
    public record ProductEdit(String barcode,String name,String unit,BigDecimal price,String zeroNote,long version,String enName,String enUnit,String zhName,String zhUnit) {
        public ProductEdit(String barcode,String name,String unit,BigDecimal price,String zeroNote,long version){this(barcode,name,unit,price,zeroNote,version,null,null,null,null);}
        boolean hasTranslations(){return enName!=null||enUnit!=null||zhName!=null||zhUnit!=null;}
        public ProductEdit {if(price!=null && price.stripTrailingZeros().scale()<=2) price=price.setScale(2);}
    }
    /** Retain the original canonical request shape for saved forms with no translation fields. */
    private record OriginalProductEdit(String barcode,String name,String unit,BigDecimal price,String zeroNote,long version){}
    public record StockForm(String barcode,String position,int quantity,String source) {
        public StockForm(String barcode,String position,int quantity){this(barcode,position,quantity,"");}
    }
    public record StockPreview(Product product,long warehouseAfter,long shelfAfter) {}
    public record Category(String id,String en,String zh,long version) {
        String display(boolean chinese) { return chinese ? zh : en; }
    }
    private final Store store;
    public Inventory(Store store) { this.store=store; }

    public List<Category> categories(Store.Session s) {
        return store.read(s,(c,a)->{
            role(a,"MANAGER","ADMIN");
            List<Category> result=new ArrayList<>();
            for(var row:Sql.rows(c,"SELECT * FROM product_category ORDER BY category_id"))
                result.add(new Category(str(row,"CATEGORY_ID"),str(row,"NAME_EN"),str(row,"NAME_ZH"),number(row,"CONFIG_VERSION")));
            return List.copyOf(result);
        });
    }

    public String saveCategory(Store.Session s,String key,Category category) {
        SalesDao.id(category.id());
        text(category.en(),"Enter the English category name","请输入大类英文名");
        text(category.zh(),"Enter the Chinese category name","请输入大类中文名");
        require(category.en().length()<=128 && category.zh().length()<=128,"Use at most 128 characters per name","大类名称不能超过 128 个字符");
        return store.write(s,key,"CATEGORY_SAVE",category.id(),category,tx->{
            role(tx.actor(),"MANAGER","ADMIN");
            String en=category.en().trim(),zh=category.zh().trim();
            if(category.version()==0) {
                require(Sql.one(tx.c(),"SELECT category_id FROM product_category WHERE category_id=?",category.id()).isEmpty(),
                        "Category code already exists","大类编号已存在");
                Sql.update(tx.c(),"INSERT INTO product_category(category_id,name_en,name_zh,config_version) VALUES(?,?,?,1)",
                        category.id(),en,zh);
            } else {
                require(Sql.update(tx.c(),"UPDATE product_category SET name_en=?,name_zh=?,config_version=config_version+1 WHERE category_id=? AND config_version=?",
                        en,zh,category.id(),category.version())==1,"Category changed. Reopen it","大类已更新，请重新打开");
            }
            return Store.json(Map.of("category",category.id(),"version",category.version()+1));
        });
    }

    Map<String,Product> productsByBarcode(Store.Session session,Collection<String> barcodes) {
        return store.read(session,(connection,actor)->InventoryDao.productsByBarcode(connection,barcodes));
    }

    public List<Product> products(Store.Session session,String query) {
        String search=query==null?"":query.trim();
        return store.read(session,(c,a)->findProducts(c,search));
    }
    record CheckoutCatalog(List<Product> products,Map<String,Long> onHold) {
        long available(Product p) {return Math.max(0,p.shelf()-onHold.getOrDefault(p.barcode(),0L));}
    }
    CheckoutCatalog checkoutCatalog(Store.Session session,String text,String selected) {
        String code=text.strip();
        boolean exact=code.matches("[0-9]{8,14}") && (selected==null || selected.equals(code));
        return store.read(session,(connection,actor)->{
            role(actor,"CLERK","MANAGER");
            // Read the catalog and physical holds in the same serializable snapshot.
            var held=new java.util.HashMap<String,Long>();
            String group="SELECT barcode,SUM(CAST(units AS BIGINT)) AS held FROM aftersale_counter_stock ";
            var rows=exact?Sql.rows(connection,group+"WHERE barcode=? GROUP BY barcode",code):
                    Sql.rows(connection,group+"GROUP BY barcode");
            for(var row:rows)held.put(str(row,"BARCODE"),number(row,"HELD"));
            return new CheckoutCatalog(findProducts(connection,exact?code:""),Map.copyOf(held));
        });
    }
    private static List<Product> findProducts(Connection c,String search)throws Exception {
            var rows=search.matches("[0-9]{8,14}")
                    ?Sql.rows(c,"SELECT BARCODE FROM PRODUCT WHERE BARCODE=?",search)
                    :Sql.rows(c,"SELECT P.BARCODE FROM PRODUCT P WHERE LOCATE(?,P.BARCODE)>0 OR LOCATE(LOWER(?),LOWER(P.NAME))>0 OR EXISTS (SELECT 1 FROM PRODUCT_TEXT T WHERE T.BARCODE=P.BARCODE AND LOCATE(LOWER(?),LOWER(T.NAME))>0) OR CAST(? AS VARCHAR(256))='' ORDER BY P.BARCODE",search,search,search,search);
            List<String> codes=rows.stream().map(r->str(r,"BARCODE")).toList();
            var batch=InventoryDao.productsByBarcode(c,codes);
            return codes.stream().map(batch::get).toList();
    }
    static Product product(Connection c,String barcode) throws Exception {
        require(barcode!=null,"Choose a product","请选择商品");
        Product found=InventoryDao.productsByBarcode(c,List.of(barcode)).get(barcode);
        require(found!=null,"Unknown product: "+barcode,"未找到商品 "+barcode);
        return found;
    }
    public String saveProduct(Store.Session session,String key,ProductEdit p) {
        return saveProduct(session,key,p,null);
    }
    /** The old API retains existing membership. An explicit empty selection clears it. */
    public String saveProduct(Store.Session session,String key,ProductEdit p,String categoryId) {
        require(p.barcode()!=null && p.barcode().matches("[0-9]{8,14}"),"Enter an 8–14 digit barcode","条码须为 8 至 14 位数字");
        text(p.name(),"Enter a product name","请输入商品名称");
        text(p.unit(),"Enter a package unit","请输入包装单位");
        require(p.name().length()<=256,"Product name is limited to 256 characters","商品名称限 256 个字符");
        require(p.unit().length()<=64,"Package unit is limited to 64 characters","包装单位限 64 个字符");
        require(p.price()!=null && p.price().signum()>=0 && p.price().compareTo(new BigDecimal("999999.99"))<=0 && p.price().stripTrailingZeros().scale()<=2,
                "Price must be 0–999999.99 with at most two decimal places","价格须为 0 至 999999.99，最多两位小数");
        for(String name:new String[]{p.enName(),p.zhName()})require(name==null||name.length()<=256,"Translated name is limited to 256 characters","商品译名限 256 个字符");
        for(String unit:new String[]{p.enUnit(),p.zhUnit()})require(unit==null||unit.length()<=64,"Translated unit is limited to 64 characters","单位译名限 64 个字符");
        if(p.price().signum()==0) text(p.zeroNote(),"Explain the zero price or gift","请填写赠品或零价说明");
        Object input=p.hasTranslations()?p:new OriginalProductEdit(p.barcode(),p.name(),p.unit(),p.price(),p.zeroNote(),p.version());
        Object confirmed=categoryId==null?input:Map.of("product",input,"category",categoryId);
        return store.write(session,key,"PRODUCT_SAVE",p.barcode(),confirmed,tx->{
            role(tx.actor(),"MANAGER","ADMIN");
            if(p.version()==0) {
                require(Sql.one(tx.c(),"SELECT BARCODE FROM PRODUCT WHERE BARCODE=?",p.barcode()).isEmpty(),"Barcode already exists","条码已存在");
                Sql.update(tx.c(),"INSERT INTO PRODUCT (BARCODE,CONFIG_VERSION,NAME,UNIT,SELLING_PRICE,ZERO_PRICE_NOTE) VALUES (?,1,?,?,?,?)",
                        p.barcode(),p.name(),p.unit(),p.price(),p.zeroNote());
            } else {
                int changed=Sql.update(tx.c(),"UPDATE PRODUCT SET CONFIG_VERSION=CONFIG_VERSION+1,NAME=?,UNIT=?,SELLING_PRICE=?,ZERO_PRICE_NOTE=? WHERE BARCODE=? AND CONFIG_VERSION=?",
                        p.name(),p.unit(),p.price(),p.zeroNote(),p.barcode(),p.version());
                require(changed==1,"Product details have changed. View the current values","商品资料已更新，请查看当前值");
            }
            if(categoryId!=null){
                Sql.update(tx.c(),"DELETE FROM product_category_member WHERE barcode=?",p.barcode());
                if(!categoryId.isEmpty()){
                    require(!Sql.one(tx.c(),"SELECT category_id FROM product_category WHERE category_id=?",categoryId).isEmpty(),
                            "Category unavailable","所选商品大类不可用");
                    Sql.update(tx.c(),"INSERT INTO product_category_member(barcode,category_id) VALUES(?,?)",p.barcode(),categoryId);
                }
            }
            if(p.hasTranslations()){
                Sql.update(tx.c(),"DELETE FROM PRODUCT_TEXT WHERE BARCODE=?",p.barcode());
                translation(tx.c(),p.barcode(),"EN",p.enName(),p.enUnit());
                translation(tx.c(),p.barcode(),"ZH",p.zhName(),p.zhUnit());
            }
            return Store.json(Map.of("barcode",p.barcode(),"version",p.version()+1));
        });
    }
    private static void translation(Connection c,String code,String locale,String name,String unit)throws Exception {
        if((name==null||name.isBlank())&&(unit==null||unit.isBlank()))return;
        Sql.update(c,"INSERT INTO PRODUCT_TEXT(BARCODE,LOCALE_CODE,NAME,UNIT) VALUES (?,?,?,?)",code,locale,name,unit);
    }
    public StockPreview previewOpening(Store.Session session,StockForm form) {
        return store.read(session,(c,a)->{role(a,"MANAGER","ADMIN");return preview(c,form,false);});
    }
    public StockPreview previewTransfer(Store.Session session,StockForm form) {
        return store.read(session,(c,a)->{role(a,"MANAGER","CLERK");return preview(c,form,true);});
    }
    private static StockPreview preview(Connection c,StockForm f,boolean transfer) throws Exception {
        units(f.quantity()); position(f.position());
        Product p=product(c,f.barcode());
        if(transfer) {
            require(f.position().equals("W"),"Transfer starts in W","上架须从在仓转出");
            stock(p.barcode(),"W",f.quantity(),p.warehouse());
            return new StockPreview(p,p.warehouse()-f.quantity(),p.shelf()+f.quantity());
        }
        text(f.source(),"Enter the opening stock source","请输入期初来源");
        return new StockPreview(p,p.warehouse()+("W".equals(f.position())?f.quantity():0),p.shelf()+("S".equals(f.position())?f.quantity():0));
    }
    public String confirmTransfer(Store.Session s,String key,String id,StockForm f) {
        return new Transfers(store).confirm(s,Transfers.single(id,key,f));
    }
    public List<Transfers.Balance> previewTransfer(Store.Session session,Transfers.Form form) {
        return new Transfers(store).preview(session,form);
    }
    public String confirmTransfer(Store.Session session,String key,String id,Transfers.Form form) {
        return new Transfers(store).confirm(session,new Transfers.Operation(id,key,form,null));
    }
    public String opening(Store.Session s,String key,String id,StockForm f) {
        String kind="OPENING";
        return store.write(s,key,kind,id,f,tx->{
            role(tx.actor(),"MANAGER","ADMIN");
            var plan=preview(tx.c(),f,false);
            doc(tx.c(),tx.time(),id,kind,"CONFIRMED",tx.actor().id(),f.source(),null,true);
            String lineId=StockRegistrations.lineId(key);
            line(tx.c(),lineId,id,kind,f.barcode(),f.quantity(),null);
            movement(tx,lineId,f.position(),f.quantity(),lineId+"-OPEN",null,null,null);
            String result=Store.json(Map.of("document",id,"line",lineId,"warehouse",plan.warehouseAfter(),"shelf",plan.shelfAfter()));
            event(tx.c(),tx.time(),id,1,kind,tx.actor().id(),result); return result;
        });
    }
}

