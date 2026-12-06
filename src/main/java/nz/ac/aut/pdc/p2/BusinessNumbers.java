package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.*;
import java.util.regex.Pattern;

/** Stable numbers staff can read aloud. UUID request and event keys stay internal. */
final class BusinessNumbers {
    private static final Pattern LEGACY=Pattern.compile("[A-Z]{1,12}-[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");
    private BusinessNumbers() {}
    static boolean legacy(String id){return id!=null && LEGACY.matcher(id).matches();}
    static String next(Connection c,String prefix) throws SQLException {
        if(prefix==null || !prefix.matches("[A-Z]{1,12}"))throw new IllegalArgumentException("Invalid number prefix");
        long number=Sql.count(c,"VALUES NEXT VALUE FOR business_number");
        return String.format(Locale.ROOT,"%s-%06d",prefix,number);
    }
    static String available(Connection c,String prefix) throws SQLException {
        String id;
        do {id=next(c,prefix);} while(exists(c,id));
        return id;
    }
    static void install(Connection c) throws SQLException {
        Sql.update(c,"CREATE SEQUENCE business_number AS BIGINT START WITH 1001 NO CYCLE");
        Sql.update(c,"CREATE TABLE number_alias (internal_id VARCHAR(64) PRIMARY KEY, public_id VARCHAR(64) NOT NULL UNIQUE)");
        // The old primary keys and immutable operation inputs remain valid after the upgrade.
        var ids=new TreeSet<String>();
        for(String q:List.of("SELECT document_id FROM document","SELECT line_id FROM doc_line","SELECT loss_id FROM loss_record",
                "SELECT DISTINCT target_id FROM op_intent","SELECT DISTINCT attachment_id FROM attachment")){
            for(var row:Sql.rows(c,q)) {
                String id=(String)row.values().iterator().next();
                if(legacy(id)) ids.add(id);
            }
        }
        for(String id:ids) register(c,id);
    }
    static void register(Connection c,String id) throws SQLException {
        if(!legacy(id) || !Sql.one(c,"SELECT public_id FROM number_alias WHERE internal_id=?",id).isEmpty())return;
        Sql.update(c,"INSERT INTO number_alias VALUES(?,?)",id,available(c,id.substring(0,id.indexOf('-'))));
    }
    static void registerSourceLines(Connection c,String target) throws SQLException {
        for(var row:Sql.rows(c,"SELECT l.line_id,k.loss_id FROM doc_line l LEFT JOIN loss_record k ON k.source_line_id=l.line_id WHERE l.document_id=?",target)) {
            register(c,(String)row.get("LINE_ID"));
            register(c,(String)row.get("LOSS_ID"));
        }
    }
    static boolean exists(Connection c,String id) throws SQLException {
        return !Sql.one(c,"SELECT document_id FROM document WHERE document_id=?",id).isEmpty()
                || !Sql.one(c,"SELECT line_id FROM doc_line WHERE line_id=?",id).isEmpty()
                || !Sql.one(c,"SELECT target_id FROM op_intent WHERE target_id=? FETCH FIRST ROW ONLY",id).isEmpty();
    }
}
