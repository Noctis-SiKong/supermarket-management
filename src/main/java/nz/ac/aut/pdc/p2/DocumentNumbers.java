package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A language-independent document reference. Its spoken type may be entered in either language. */
final class DocumentNumbers {
    private record Kind(String prefix,String english,String chinese) {}
    private static final Map<String,Kind> KINDS=Map.of(
            "RECEIPT",new Kind("RCV","Receiving","收货"),
            "SALE",new Kind("SALE","Sale","销售"),
            "AFTERSALE",new Kind("AS","Aftersales","售后"),
            "OPENING",new Kind("OPEN","Opening","期初"),
            "TRANSFER",new Kind("TR","Shelving","上架"),
            "LOSS",new Kind("LOSS","Loss","报损"),
            "LOSS_CORRECTION",new Kind("CORR","Correction","报损修正"),
            "REVERSAL",new Kind("REV","Reversal","冲销"));
    private static final Pattern REFERENCE=Pattern.compile("([\\p{L}]+)-(\\d{8})-(\\d{4,19})");
    private DocumentNumbers() {}

    static boolean isDocumentPrefix(String prefix) {
        return KINDS.values().stream().anyMatch(k->k.prefix.equals(prefix));
    }
    static String allocate(Connection c,String prefix,LocalDate day) throws SQLException {
        String raw;
        do {
            long sequence=Sql.count(c,"VALUES NEXT VALUE FOR business_number");
            raw=prefix+"-"+day.format(DateTimeFormatter.BASIC_ISO_DATE)+"-"+String.format(Locale.ROOT,"%04d",sequence);
        } while(BusinessNumbers.exists(c,raw)||!Sql.one(c,"SELECT internal_id FROM document_number WHERE reference_id=?",raw).isEmpty());
        return raw;
    }
    private static Kind kind(String word){
        for(Kind k:KINDS.values())
            if(k.prefix.equals(word)||k.english.equalsIgnoreCase(word)||k.chinese.equals(word))return k;
        return null;
    }
    static String localized(String raw,boolean chinese){
        if(raw==null)return null;
        Matcher m=REFERENCE.matcher(raw);
        if(!m.matches())return raw;
        Kind k=kind(m.group(1));
        return k==null?raw:(chinese?k.chinese:k.english)+"-"+m.group(2)+"-"+m.group(3);
    }
    /** A generated reference also works before any intent has been persisted. */
    static String canonical(String typed){
        if(typed==null)return null;
        Matcher m=REFERENCE.matcher(typed);
        if(!m.matches())return null;
        Kind k=kind(m.group(1));
        return k==null?null:k.prefix+"-"+m.group(2)+"-"+m.group(3);
    }
    static void register(Connection c,String id,String kind,Timestamp created) throws SQLException {
        if(!Sql.one(c,"SELECT reference_id FROM document_number WHERE internal_id=?",id).isEmpty())return;
        Kind k=KINDS.get(kind);
        if(k==null)throw new SQLException("Unrecognized document type: "+kind);
        LocalDate day=created.toInstant().atZone(Startup.BUSINESS_ZONE).toLocalDate();
        String reference=canonical(id);
        if(reference==null || !reference.startsWith(k.prefix+"-"+day.format(DateTimeFormatter.BASIC_ISO_DATE)+"-"))
            reference=allocate(c,k.prefix,day);
        Sql.update(c,"INSERT INTO document_number(internal_id,reference_id) VALUES(?,?)",id,reference);
    }
    // A rolled-back operation may have only a durable intent. Its lookup number must
    // still survive closing the store; resolving it never implies a posting.
    static void registerIntent(Connection c,String id,String action,Timestamp accepted) throws SQLException {
        if(canonical(id)!=null)return;
        String kind=switch(action){
            case "SALE_CONFIRM" -> "SALE";
            case "AFTERSALE_SAVE","AFTERSALE_CONFIRM","VOUCHER_READ" -> "AFTERSALE";
            case "RECEIPT_SAVE" -> "RECEIPT";
            case "OPENING","TRANSFER","REVERSAL" -> action;
            case "LOSS_RECORD" -> "LOSS";
            case "LOSS_CORRECT" -> "LOSS_CORRECTION";
            default -> null;
        };
        if(kind!=null)register(c,id,kind,accepted);
    }
    static void upgrade(Connection c) throws SQLException {
        Sql.update(c,"CREATE TABLE document_number (internal_id VARCHAR(64) PRIMARY KEY, reference_id VARCHAR(64) NOT NULL UNIQUE)");
        for(var row:Sql.rows(c,"SELECT document_id,kind,created_at FROM document ORDER BY created_at,document_id"))
            register(c,(String)row.get("DOCUMENT_ID"),(String)row.get("KIND"),(Timestamp)row.get("CREATED_AT"));
        for(var row:Sql.rows(c,"SELECT i.target_id,i.kind,i.created_at FROM op_intent i WHERE NOT EXISTS "
                +"(SELECT 1 FROM document d WHERE d.document_id=i.target_id) ORDER BY i.created_at,i.request_key"))
            registerIntent(c,(String)row.get("TARGET_ID"),(String)row.get("KIND"),(Timestamp)row.get("CREATED_AT"));
        if(Sql.update(c,"UPDATE seed_state SET schema_version=4 WHERE singleton_id=1 AND schema_version=3")!=1)
            throw new SQLException("Unexpected document number schema version");
    }
}
