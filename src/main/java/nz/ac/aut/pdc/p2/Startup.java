package nz.ac.aut.pdc.p2;

import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.function.Consumer;
import static java.nio.file.StandardOpenOption.*;

/** Resumes only a recognized, versioned bootstrap. Publishes a closed, verified database. */
final class Startup {
    static final ZoneId BUSINESS_ZONE=ZoneId.of("Asia/Shanghai");
    static volatile Consumer<String> checkpoint=stage->{};
    private Startup() {}

    static Path open(Path location) throws Exception { return open(location,null); }
    static Path open(Path location,String requestedProfile) throws Exception {
        boolean shop="SHOP".equals(requestedProfile);
        Path absolute=location.toAbsolutePath().normalize();
        if(absolute.getParent()==null || absolute.toString().contains(";")) throw new IllegalArgumentException("Invalid database path");
        Files.createDirectories(absolute.getParent());
        Path path=absolute.getParent().toRealPath().resolve(absolute.getFileName());
        Path bootstrap=path.resolveSibling(path.getFileName()+".bootstrap");
        Path owner=path.resolveSibling(path.getFileName()+".bootstrap-owner");
        Path lockPath=path.resolveSibling(path.getFileName()+".startup-lock");
        if(System.getProperty("derby.stream.error.file")==null)
            System.setProperty("derby.stream.error.file",path.getParent().resolve("derby.log").toString());
        Class.forName("org.apache.derby.iapi.jdbc.AutoloadedDriver");
        try(var channel=FileChannel.open(lockPath,CREATE,WRITE); var ignored=channel.lock()) {
            if(Files.exists(path,LinkOption.NOFOLLOW_LINKS)) {
                try(var c=connect(path,false)) {
                    if(requestedProfile!=null) {
                        String actual=hasTable(c,"STORE_PROFILE")?profile(c):"GRADING";
                        if(!requestedProfile.equals(actual))
                            throw new IllegalStateException("The selected database belongs to a different store profile");
                    }
                    openPublishedStore(c,path);
                }
                return path.toRealPath();
            }
            String signature=(shop?"PDC-P2/shop-bootstrap/1":"PDC-P2/bootstrap/1")+"\n"+path;
            LocalDate firstDay=LocalDate.now(BUSINESS_ZONE);
            if(Files.exists(owner)) {
                String stored=Files.readString(owner);
                if(shop && stored.startsWith(signature+"\n"))
                    firstDay=LocalDate.parse(stored.substring(signature.length()+1));
                else if(shop || !stored.equals(signature)) throw new IllegalStateException("Unknown bootstrap marker "+owner);
            } else {
                if(Files.exists(bootstrap)) throw new IllegalStateException("Unrecognized bootstrap "+bootstrap);
                Files.writeString(owner,signature+(shop?"\n"+firstDay:""),CREATE_NEW);
            }
            Path preparing=path.resolveSibling(path.getFileName()+".shop-preparing");
            boolean ready=false;
            if(shop && Files.exists(preparing) && Files.exists(bootstrap)) {
                try(var c=connect(bootstrap,false)) {
                    ready=hasTable(c,"STORE_PROFILE") && "SHOP".equals(profile(c));
                } finally { shutdown(bootstrap); }
                if(!ready) {
                    // Only a private, never-published seed may be restarted. Preserve partial work for diagnosis.
                    Path preserved=bootstrap.resolveSibling(bootstrap.getFileName()+".interrupted-"+UUID.randomUUID());
                    publish(bootstrap,preserved);
                    System.err.println("Interrupted private seed preserved at "+preserved);
                }
            }
            if(!ready) {
                try(Connection c=connect(bootstrap,!Files.exists(bootstrap))) {
                    c.setAutoCommit(false);
                    try {DemoData.resume(c,firstDay); c.commit();}
                    catch(Exception | Error e) {c.rollback();throw e;}
                } catch(Exception e) {throw new IllegalStateException("Bootstrap preserved at "+bootstrap+" ("+e.getMessage()+")",e);}
                shutdown(bootstrap);
                if(shop) {
                    if(!Files.exists(preparing)) Files.createFile(preparing);
                    try(Store privateStore=Store.privateSeedStore(bootstrap,firstDay)) {
                        ShopDemo.populate(privateStore,firstDay);
                        privateStore.transaction(Connection.TRANSACTION_SERIALIZABLE,c->
                                Sql.update(c,"UPDATE store_profile SET purpose='SHOP' WHERE singleton_id=1"));
                    } catch(Exception failure) {
                        throw new IllegalStateException("Private shop initialization preserved at "+bootstrap,failure);
                    }
                }
            }
            checkpoint.accept("BEFORE_PUBLISH");
            publish(bootstrap,path);
            Files.delete(owner);
            if(shop)Files.deleteIfExists(preparing);
            try(var c=connect(path,false)) {openPublishedStore(c,path);}
            return path.toRealPath();
        }
    }

    private static void publish(Path bootstrap,Path target) throws Exception {
        // Windows may retain a Derby file handle briefly after the engine reports normal shutdown.
        // The startup lock still protects the vacant destination throughout these bounded attempts.
        for(int attempt=0;;attempt++) {
            try {
                Files.move(bootstrap,target,StandardCopyOption.ATOMIC_MOVE);
                return;
            } catch(AccessDeniedException busy) {
                if(attempt==12 || Files.exists(target) || !Files.isDirectory(bootstrap)) throw busy;
                Thread.sleep(Math.min(500L,50L*(attempt+1)));
            }
        }
    }

    static Connection connect(Path p,boolean create) throws SQLException {
        return DriverManager.getConnection("jdbc:derby:"+p+(create?";create=true":""));
    }

    static void shutdown(Path p) {
        try(Connection c=DriverManager.getConnection("jdbc:derby:"+p+";shutdown=true")) {
            throw new IllegalStateException("Database shutdown was not confirmed: "+p);
        } catch(SQLException e) {
            if(!"08006".equals(e.getSQLState())) throw new IllegalStateException("Shutdown failed: "+p,e);
        }
    }

    static void validatePublished(Connection c) throws Exception {
        c.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE); c.setAutoCommit(false);
        try {
            var stage=Sql.one(c,"SELECT * FROM seed_state WHERE singleton_id=1");
            int schema=stage.get("SCHEMA_VERSION") instanceof Number n?n.intValue():0;
            if((schema<1 || schema>6) || !Integer.valueOf(1).equals(stage.get("DATASET_VERSION"))
                    || !"READY".equals(stage.get("STAGE"))) throw new IllegalStateException("Incompatible or incomplete database");
            Set<String> tables=new HashSet<>();
            try(var rs=c.getMetaData().getTables(null,"APP","%",new String[]{"TABLE"})) {
                while(rs.next()) tables.add(rs.getString("TABLE_NAME"));
            }
            for(String required:List.of("ACCOUNT","COMMIT_COUNTER","SEED_STATE","PRODUCT","DOCUMENT","DOC_LINE","DOC_EVENT",
                    "OP_INTENT","OP_RESULT","STOCK_ENTRY","MONEY_ENTRY","RECEIPT","RECEIPT_REVIEW","RECEIPT_IMAGE_SLOT",
                    "ATTACHMENT","LOSS_RECORD","LOSS_CORRECTION","REVERSAL","SALE","SALE_LINE","PROMOTION","PROMOTION_SCOPE",
                    "AFTERSALE","REDEMPTION","REPLACEMENT","READ_TRACE")) {
                if(!tables.contains(required)) throw new IllegalStateException("Missing table "+required);
            }
            DemoData.validateSources(c,false);
            long count=Sql.count(c,"SELECT COUNT(*) FROM op_result");
            long highest=Sql.count(c,"SELECT COALESCE(MAX(commit_ordinal),0) FROM op_result");
            if(count!=highest || highest!=Sql.count(c,"SELECT last_ordinal FROM commit_counter WHERE singleton_id=1"))
                throw new IllegalStateException("Inconsistent commit ordinals");
            if(schema==1) SchemaV2.upgrade(c);
            SchemaV2.validate(c);
            if(schema<3)upgradeTransferEvidence(c);
            Sql.rows(c,"SELECT transfer_rolled_back_at FROM op_intent WHERE 1=0");
            if(schema<4)DocumentNumbers.upgrade(c);
            if(schema<5) {
                ensurePromotionSchema(c);
                AfterSaleReviewSchema.create(c);
                Sql.update(c,"CREATE TABLE store_profile(singleton_id INT PRIMARY KEY CHECK(singleton_id=1), purpose VARCHAR(12) NOT NULL)");
                Sql.update(c,"INSERT INTO store_profile VALUES(1,'GRADING')");
                Sql.update(c,"UPDATE seed_state SET schema_version=5 WHERE singleton_id=1 AND schema_version=4");
            }
            if(schema<6) {
                CounterProtection.upgrade(c);
                AfterSaleDraftImages.create(c);
                if(Sql.update(c,"UPDATE seed_state SET schema_version=6 WHERE singleton_id=1 AND schema_version=5")!=1)
                    throw new IllegalStateException("Unexpected counter and draft schema version");
            }
            if(Sql.count(c,"SELECT COUNT(*) FROM document d WHERE NOT EXISTS (SELECT 1 FROM document_number n WHERE n.internal_id=d.document_id)")!=0)
                throw new IllegalStateException("Published document number is missing");
            c.commit();
        } catch(Exception e) {c.rollback();throw e;}
    }
    private static void openPublishedStore(Connection c,Path path) throws Exception {
        validatePublished(c);
        try {
            if("SHOP".equals(profile(c))) Store.addShopPaymentSample(path,c);
            c.commit();
        } catch(Exception | Error failure) {
            c.rollback();
            throw failure;
        }
    }

    private static String profile(Connection c) throws SQLException {
        return (String)Sql.one(c,"SELECT purpose FROM store_profile WHERE singleton_id=1").get("PURPOSE");
    }
    private static boolean hasTable(Connection c,String table) throws SQLException {
        try(var tables=c.getMetaData().getTables(null,"APP",table,new String[]{"TABLE"})){return tables.next();}
    }
    static void ensurePromotionSchema(Connection c) throws SQLException {
        if(!hasTable(c,"PRODUCT_CATEGORY")) PromotionScopeSchema.create(c);
    }
    static void upgradeTransferEvidence(Connection c) throws Exception {
        Sql.update(c,"ALTER TABLE op_intent ADD COLUMN transfer_rolled_back_at TIMESTAMP");
        if(Sql.update(c,"UPDATE seed_state SET schema_version=3 WHERE singleton_id=1 AND schema_version=2")!=1)
            throw new IllegalStateException("Unexpected transfer schema version");
    }
}
