package nz.ac.aut.pdc.p2;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.*;
import java.util.*;

/** Reproducible sources, including receipt and stock legs for the historic cup sale. */
final class DemoData {
    static final String SEED_OPENING="OPEN-DEMO-01";
    private DemoData() {}
    private static final String MANAGER="manager.demo", CLERK_B="clerk.b", CUP_SALE="SALE-DEMO-01";
    private static final String[] STAGES={"SCHEMA","CATALOG","OPENING","SALE","RECEIPT","READY"};

    static void resume(Connection c) throws Exception { resume(c,LocalDate.now(Startup.BUSINESS_ZONE)); }
    static void resume(Connection c,LocalDate firstDay) throws Exception {
        boolean exists;
        try(var rs=c.getMetaData().getTables(null,"APP","SEED_STATE",new String[]{"TABLE"})){exists=rs.next();}
        if(!exists) {
            try(var rs=c.getMetaData().getTables(null,"APP","%",new String[]{"TABLE"})){
                if(rs.next()) throw new IllegalStateException("Unexpected tables in bootstrap");
            }
            Sql.schema(c); InventorySchema.create(c); SalesSchema.create(c); SchemaV2.create(c);
            Sql.update(c,"INSERT INTO commit_counter VALUES(1,0)");
            Sql.update(c,"INSERT INTO seed_state VALUES(1,2,1,?,'SCHEMA')",firstDay);
            c.commit(); Startup.checkpoint.accept("SCHEMA");
        }
        var state=Sql.one(c,"SELECT * FROM seed_state WHERE singleton_id=1");
        int stage=Arrays.asList(STAGES).indexOf(state.get("STAGE"));
        int schema=((Number)state.get("SCHEMA_VERSION")).intValue();
        if(stage<0 || schema<1 || schema>3 || !Integer.valueOf(1).equals(state.get("DATASET_VERSION")))
            throw new IllegalStateException("Unsupported bootstrap version");
        LocalDate date=((java.sql.Date)state.get("SEED_DATE")).toLocalDate();
        // seedSale reads the product's category even when the grading catalog is unclassified.
        Startup.ensurePromotionSchema(c);
        validateProgress(c,stage);
        if(schema==1)SchemaV2.upgrade(c);
        if(schema<3){Startup.upgradeTransferEvidence(c);c.commit();}
        for(int i=stage+1;i<STAGES.length;i++) {
            switch(STAGES[i]) {
                case "CATALOG" -> catalog(c);
                case "OPENING" -> opening(c,time(date.minusDays(2)));
                case "SALE" -> sale(c,time(date.minusDays(1)));
                case "RECEIPT" -> receipt(c,time(date));
                case "READY" -> validateSources(c,true);
                default -> throw new IllegalStateException("Unknown seed stage");
            }
            Sql.update(c,"UPDATE seed_state SET stage=? WHERE singleton_id=1",STAGES[i]);
            c.commit(); Startup.checkpoint.accept(STAGES[i]);
        }
        validateSources(c,true);
    }

    private static void validateProgress(Connection c,int stage) throws Exception {
        long expected=Math.min(3,Math.max(0,stage-1));
        if(Sql.count(c,"SELECT COUNT(*) FROM op_result")!=expected || Sql.count(c,"SELECT last_ordinal FROM commit_counter")!=expected)
            throw new IllegalStateException("Bootstrap stage and committed results disagree");
        if(stage>=1 && (Sql.count(c,"SELECT COUNT(*) FROM account")!=4 || Sql.count(c,"SELECT COUNT(*) FROM product")!=4))
            throw new IllegalStateException("Incomplete grading catalog");
        if(stage>=2 && Sql.count(c,"SELECT COUNT(*) FROM stock_entry WHERE commit_ordinal=1")!=5)
            throw new IllegalStateException("Incomplete opening stock");
        if(stage>=3 && Sql.count(c,"SELECT COUNT(*) FROM money_entry WHERE document_id='SALE-DEMO-01' AND amount_signed=16")!=1)
            throw new IllegalStateException("Incomplete historical sale");
        if(stage>=4) validateSources(c,true);
    }

    private static Timestamp time(LocalDate date) {
        return Timestamp.from(date.atTime(10,0).atZone(Startup.BUSINESS_ZONE).toInstant());
    }
    private static void catalog(Connection c) throws Exception {
        for(String[] a:new String[][]{{MANAGER,"MANAGER","DemoManager26"},{"admin.demo","ADMIN","DemoAdmin26"},
                {"clerk.a","CLERK","DemoClerkA26"},{CLERK_B,"CLERK","DemoClerkB26"}})
            Sql.update(c,"INSERT INTO account VALUES(?,?,?,?)",a[0],a[0],Passwords.encode(a[2]),a[1]);
        String[][] products={{"82000001","青禾纸巾","包","4.00"},{"82000002","青禾棉布","件","6.00"},
                {"82000003","晴湾水杯","件","8.00"},{"82000004","晴湾随行杯","件","10.00"}};
        for(String[] p:products)
            Sql.update(c,"INSERT INTO product VALUES(?,1,?,?,?,NULL)",p[0],p[1],p[2],new BigDecimal(p[3]));
        SchemaV2.seedLabels(c);
    }

    private static void confirmed(Connection c,String id,String kind,String actor,Timestamp time,String reason) throws Exception {
        Sql.update(c,"INSERT INTO document(document_id,kind,status,created_by,created_at,confirmed_by,confirmed_at,reason,version) "
                +"VALUES(?,?,'CONFIRMED',?,?,?,?,?,1)",id,kind,actor,time,actor,time,reason);
    }
    private static void entry(Connection c,String id,String doc,String kind,String barcode,int qty,String pos,int delta,long ordinal) throws Exception {
        Sql.update(c,"INSERT INTO doc_line(line_id,document_id,line_kind,barcode,quantity) VALUES(?,?,?,?,?)",id,doc,kind,barcode,qty);
        Sql.update(c,"INSERT INTO stock_entry(stock_entry_id,source_line_id,position,quantity_delta,commit_ordinal,event_key) VALUES(?,?,?,?,?,?)",
                "ST-"+id,id,pos,delta,ordinal,id+"-"+pos);
    }
    static String seedKey(String id) {
        return UUID.nameUUIDFromBytes(("PDC/P2/seed/1/"+id).getBytes(StandardCharsets.UTF_8)).toString();
    }
    private static String seedResult(Connection c,String id,String kind,String actor,Timestamp time,int ordinal,String snapshot) throws Exception {
        String key=seedKey(id);
        String input=Store.json(Map.of("seed",1,"target",id));
        Sql.update(c,"INSERT INTO op_intent(request_key,kind,actor_id,canonical_input,content_hash,target_id,created_at) VALUES(?,?,?,?,?,?,?)",
                key,kind,actor,input,Store.digest(input),id,time);
        Sql.update(c,"INSERT INTO op_result VALUES(?,?,?,?,?)",key,ordinal,time,id,snapshot);
        Sql.update(c,"UPDATE commit_counter SET last_ordinal=? WHERE singleton_id=1",ordinal);
        return key;
    }
    private static void opening(Connection c,Timestamp time) throws Exception {
        String id=SEED_OPENING;
        confirmed(c,id,"OPENING",MANAGER,time,"Opening handover / 开店交接清单");
        seedResult(c,id,"OPENING",MANAGER,time,1,id);
        String[] barcodes={"82000001","82000001","82000002","82000003","82000004"};
        String[] positions={"W","S","W","S","S"};
        int[] units={10,5,2,4,3};
        for(int i=0;i<units.length;i++)
            entry(c,"OL-DEMO-0"+(i+1),id,"OPENING",barcodes[i],units[i],positions[i],units[i],1);
        Sql.update(c,"INSERT INTO doc_event VALUES('EV-OPEN-DEMO',?,1,'OPENING',?,?,?)",id,MANAGER,time,"Opening handover / 开店交接清单");
    }
    private static void sale(Connection c,Timestamp time) throws Exception {
        confirmed(c,CUP_SALE,"SALE",CLERK_B,time,null);
        String key=seedResult(c,CUP_SALE,"SEED_SALE",CLERK_B,time,2,Store.json(Map.of("target",CUP_SALE,"actor",CLERK_B,"amount","16.00")));
        entry(c,"SL-DEMO-01",CUP_SALE,"SALE","82000003",2,"S",-2,2);
        Sales.seedSale(c);
        Sql.update(c,"INSERT INTO money_entry VALUES('M-DEMO-01',?,16.00,?,'SETTLEMENT',NULL)",CUP_SALE,key);
        Sql.update(c,"INSERT INTO doc_event VALUES('EV-SALE-DEMO',?,1,'SALE_CONFIRM',?,?,?)",CUP_SALE,CLERK_B,time,
                Store.json(Map.of("key",key,"paid","16.00")));
    }
    private static void receipt(Connection c,Timestamp time) throws Exception {
        InventorySchema.seed(c);
        seedResult(c,"RCV-DEMO-01","RECEIPT_SUBMIT",MANAGER,time,3,"RCV-DEMO-01");
    }

    static void validateSources(Connection c,boolean fresh) throws Exception {
        if(Sql.count(c,"SELECT COUNT(*) FROM account WHERE account_id IN ('manager.demo','admin.demo','clerk.a','clerk.b')")!=4
                || Sql.count(c,"SELECT COUNT(*) FROM product WHERE barcode IN ('82000001','82000002','82000003','82000004')")!=4
                || Sql.count(c,"SELECT COUNT(*) FROM stock_entry WHERE commit_ordinal=1")!=5
                || Sql.count(c,"SELECT COUNT(*) FROM sale_line WHERE line_id='SL-DEMO-01' AND paid_amount=16.00")!=1
                || Sql.count(c,"SELECT COUNT(*) FROM doc_line WHERE line_id='SL-DEMO-01' AND document_id='SALE-DEMO-01' AND quantity=2")!=1
                || Sql.count(c,"SELECT COUNT(*) FROM money_entry WHERE money_entry_id='M-DEMO-01' AND amount_signed=16")!=1
                || Sql.count(c,"SELECT COUNT(*) FROM receipt WHERE document_id='RCV-DEMO-01'")!=1)
            throw new IllegalStateException("Seed source missing");
        if(!fresh) return;
        long[][] balances={{10,5},{2,0},{0,2},{0,3}};
        for(int i=0;i<4;i++) {
            String barcode="8200000"+(i+1);
            if(Sql.balance(c,barcode,"W")!=balances[i][0] || Sql.balance(c,barcode,"S")!=balances[i][1])
                throw new IllegalStateException("Incorrect initial stock for "+barcode);
        }
        if(Sql.count(c,"SELECT COUNT(*) FROM redemption")!=0 || Sql.count(c,"SELECT COUNT(*) FROM op_result")!=3
                || Sql.count(c,"SELECT last_ordinal FROM commit_counter")!=3
                || Sql.count(c,"SELECT COUNT(*) FROM doc_line l JOIN document d ON d.document_id=l.document_id "
                    +"WHERE d.document_id='RCV-DEMO-01' AND d.status='PENDING_REVIEW' AND l.quantity=4")!=1)
            throw new IllegalStateException("Incorrect grading records");
    }
}
