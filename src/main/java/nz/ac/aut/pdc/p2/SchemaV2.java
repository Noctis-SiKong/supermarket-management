package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.util.*;

/** Extends a validated version-one store in one Derby transaction. */
final class SchemaV2 {
    private SchemaV2(){}
    private record Label(String code,String original,String unit,String english,String englishUnit){}
    private static final List<Label> LABELS=List.of(
            new Label("82000001","青禾纸巾","包","Qinghe tissues","pack"),
            new Label("82000002","青禾棉布","件","Qinghe cotton cloth","piece"),
            new Label("82000003","晴湾水杯","件","Qingwan drinking cup","piece"),
            new Label("82000004","晴湾随行杯","件","Qingwan travel cup","piece"));

    static void create(Connection c) throws Exception {
        InventorySchema.productText(c);
        for(String table:List.of("sale_line","replacement")) {
            for(String locale:List.of("en","zh")) {
                Sql.update(c,"ALTER TABLE "+table+" ADD COLUMN product_name_"+locale+"_snapshot VARCHAR(256)");
                Sql.update(c,"ALTER TABLE "+table+" ADD COLUMN unit_"+locale+"_snapshot VARCHAR(64)");
            }
        }
        BusinessNumbers.install(c);
    }
    static void seedLabels(Connection c) throws Exception {
        for(Label label:LABELS) {
            var product=Sql.one(c,"SELECT name,unit FROM product WHERE barcode=?",label.code());
            if(product.isEmpty())continue;
            boolean name=label.original().equals(product.get("NAME")),unit=label.unit().equals(product.get("UNIT"));
            if(!name && !unit)continue;
            for(String language:List.of("EN","ZH")){
                boolean en=language.equals("EN");
                Sql.update(c,"INSERT INTO product_text(barcode,locale_code,name,unit) VALUES(?,?,?,?)",
                    label.code(),language,name?(en?label.english():label.original()):null,unit?(en?label.englishUnit():label.unit()):null);
            }
        }
    }
    static void upgrade(Connection c) throws Exception {
        create(c);seedLabels(c);
        // Translate only recognized historical text. Catalog edits made after a sale cannot rename it.
        for(Label l:LABELS){
            Sql.update(c,"UPDATE sale_line SET product_name_en_snapshot=?,product_name_zh_snapshot=? WHERE product_name_snapshot=? "
                    +"AND line_id IN(SELECT line_id FROM doc_line WHERE barcode=?)",l.english(),l.original(),l.original(),l.code());
            Sql.update(c,"UPDATE sale_line SET unit_en_snapshot=?,unit_zh_snapshot=? WHERE unit_snapshot=? "
                    +"AND line_id IN(SELECT line_id FROM doc_line WHERE barcode=?)",l.englishUnit(),l.unit(),l.unit(),l.code());
            Sql.update(c,"UPDATE replacement SET product_name_en_snapshot=?,product_name_zh_snapshot=? WHERE product_name_snapshot=? "
                    +"AND line_id IN(SELECT line_id FROM doc_line WHERE barcode=?)",l.english(),l.original(),l.original(),l.code());
        }
        if(Sql.update(c,"UPDATE seed_state SET schema_version=2 WHERE singleton_id=1 AND schema_version=1")!=1)
            throw new IllegalStateException("Unexpected store version");
    }

    static void validate(Connection c) throws Exception {
        // Check column bindings and the number generator without allocating a receipt number on open.
        for(String table:List.of("sale_line","replacement"))
            Sql.rows(c,"SELECT product_name_en_snapshot,product_name_zh_snapshot,unit_en_snapshot,unit_zh_snapshot FROM "+table+" WHERE 1=0");
        Sql.rows(c,"SELECT barcode,locale_code,name,unit FROM product_text WHERE 1=0");
        Sql.rows(c,"SELECT internal_id,public_id FROM number_alias WHERE 1=0");
        if(Sql.count(c,"SELECT COUNT(*) FROM sys.syssequences s JOIN sys.sysschemas n ON s.schemaid=n.schemaid "
                +"WHERE n.schemaname='APP' AND s.sequencename='BUSINESS_NUMBER'")!=1)
            throw new IllegalStateException("Missing receipt number sequence");
    }
}
