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

    static Path open(Path location) throws Exception {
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
                try(var c=connect(path,false)) {validatePublished(c);}
                return path.toRealPath();
            }
            String signature="PDC-P2/bootstrap/1\n"+path;
            if(Files.exists(owner)) {
                if(!Files.readString(owner).equals(signature)) throw new IllegalStateException("Unknown bootstrap marker "+owner);
            } else {
                if(Files.exists(bootstrap)) throw new IllegalStateException("Unrecognized bootstrap "+bootstrap);
                Files.writeString(owner,signature,CREATE_NEW);
            }
            try(Connection c=connect(bootstrap,!Files.exists(bootstrap))) {
                c.setAutoCommit(false);
                try {DemoData.resume(c); c.commit();}
                catch(Exception | Error e) {c.rollback();throw e;}
            } catch(Exception e) {throw new IllegalStateException("Bootstrap preserved at "+bootstrap+" ("+e.getMessage()+")",e);}
            shutdown(bootstrap);
            checkpoint.accept("BEFORE_PUBLISH");
            publish(bootstrap,path);
            Files.delete(owner);
            try(var c=connect(path,false)) {validatePublished(c);}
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
            if((schema<1 || schema>4) || !Integer.valueOf(1).equals(stage.get("DATASET_VERSION"))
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
            if(Sql.count(c,"SELECT COUNT(*) FROM document d WHERE NOT EXISTS (SELECT 1 FROM document_number n WHERE n.internal_id=d.document_id)")!=0)
                throw new IllegalStateException("Published document number is missing");
            c.commit();
        } catch(Exception e) {c.rollback();throw e;}
    }
    static void upgradeTransferEvidence(Connection c) throws Exception {
        Sql.update(c,"ALTER TABLE op_intent ADD COLUMN transfer_rolled_back_at TIMESTAMP");
        if(Sql.update(c,"UPDATE seed_state SET schema_version=3 WHERE singleton_id=1 AND schema_version=2")!=1)
            throw new IllegalStateException("Unexpected transfer schema version");
    }
}
