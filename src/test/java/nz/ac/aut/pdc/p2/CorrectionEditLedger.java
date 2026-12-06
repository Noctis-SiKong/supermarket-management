package nz.ac.aut.pdc.p2;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;

/** Independent read of the saved form, entire event/slot history, original bytes and accounts. */
record CorrectionEditLedger(String id, long version, String status, String round, Receipt.Form form,
                            List<Map<String,Object>> lines, List<Map<String,Object>> events,
                            List<Map<String,Object>> reviews, List<Map<String,Object>> slots, List<Map<String,Object>> blobs,
                            List<Map<String,Object>> requests, List<Map<String,Object>> movements,
                            Map<String,Object> totals, long w, long s) {
    static CorrectionEditLedger read(Path path, String id, String barcode) throws Exception {
        try (Connection c=DriverManager.getConnection("jdbc:derby:"+path.toAbsolutePath())) {
            c.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
            c.setReadOnly(true);
            c.setAutoCommit(false);
            try {
                var header=Sql.one(c,"SELECT d.version,d.status,d.draft_input,r.current_return_review_id FROM document d "
                        +"JOIN receipt r ON r.document_id=d.document_id WHERE d.document_id=?",id);
                if(header.isEmpty())throw new AssertionError("Missing original receipt "+id);
                var lines=Sql.rows(c,"SELECT line_id,barcode,quantity FROM doc_line WHERE document_id=? ORDER BY line_id",id);
                var events=Sql.rows(c,"SELECT event_id,version,action,actor_id,detail_snapshot FROM doc_event WHERE document_id=? ORDER BY version",id);
                var reviews=Sql.rows(c,"SELECT review_id,reviewed_version,decision,reviewer_id,opinion,correction_actor_id "
                        +"FROM receipt_review WHERE receipt_id=? ORDER BY reviewed_version",id);
                var slots=Sql.rows(c,"SELECT e.version,s.slot_no,s.attachment_id,s.image_version FROM doc_event e "
                        +"JOIN receipt_image_slot s ON e.event_id=s.event_id WHERE e.document_id=? ORDER BY e.version,s.slot_no",id);
                var blobs=Sql.rows(c,"SELECT attachment_id,image_version,format,size_bytes,content_hash,image_bytes "
                        +"FROM attachment WHERE receipt_id=? ORDER BY attachment_id,image_version",id);
                for(var blob:blobs){
                    var bytes=(byte[])blob.remove("IMAGE_BYTES");
                    String digest=ReceiptImage.hash(bytes);
                    if(bytes.length!=((Number)blob.get("SIZE_BYTES")).intValue()||!digest.equals(blob.get("CONTENT_HASH")))
                        throw new AssertionError("Stored original differs from manifest "+blob);
                    blob.put("READ_SHA256",digest);
                }
                var requests=Sql.rows(c,"SELECT i.request_key,i.kind,i.expected_version,i.actor_id,r.commit_ordinal,r.receipt_snapshot "
                        +"FROM op_intent i LEFT JOIN op_result r ON r.request_key=i.request_key WHERE i.target_id=? ORDER BY i.created_at,i.request_key",id);
                var movements=Sql.rows(c,"SELECT s.stock_entry_id,s.source_line_id,s.position,s.quantity_delta,s.commit_ordinal,s.receipt_review_id "
                        +"FROM stock_entry s JOIN doc_line l ON s.source_line_id=l.line_id WHERE l.document_id=? ORDER BY s.commit_ordinal,s.stock_entry_id",id);
                var totals=Sql.one(c,"SELECT last_ordinal AS d2,(SELECT COUNT(*) FROM doc_event) AS events,"
                        +"(SELECT COUNT(*) FROM attachment) AS attachments,(SELECT COUNT(*) FROM receipt_image_slot) AS slots,"
                        +"(SELECT COUNT(*) FROM op_intent) AS intents,(SELECT COUNT(*) FROM op_result) AS receipts,"
                        +"(SELECT COUNT(*) FROM stock_entry) AS movements,(SELECT COUNT(*) FROM money_entry) AS payments,"
                        +"(SELECT SUM(amount_signed) FROM money_entry) AS money FROM commit_counter");
                var snapshot=new CorrectionEditLedger(id,((Number)header.get("VERSION")).longValue(),(String)header.get("STATUS"),
                        (String)header.get("CURRENT_RETURN_REVIEW_ID"),Store.JSON.readValue((String)header.get("DRAFT_INPUT"),Receipt.Form.class),
                        lines,events,reviews,slots,blobs,requests,movements,totals,Sql.balance(c,barcode,"W"),Sql.balance(c,barcode,"S"));
                c.commit();
                return snapshot;
            } finally { c.rollback(); }
        }
    }

    long total(String key){return ((Number)totals.get(key)).longValue();}
}
