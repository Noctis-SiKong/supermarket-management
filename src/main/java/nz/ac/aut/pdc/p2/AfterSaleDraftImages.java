package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** The editable image set belongs to the draft; each submission keeps its own immutable copy. */
final class AfterSaleDraftImages {
    private AfterSaleDraftImages() {}

    static void create(Connection c) throws SQLException {
        Sql.update(c,"""
                CREATE TABLE aftersale_draft_image (
                    document_id VARCHAR(64) NOT NULL REFERENCES aftersale ON DELETE CASCADE,
                    slot_no INTEGER NOT NULL, original_name VARCHAR(256) NOT NULL,
                    content_hash CHAR(64) NOT NULL, original_bytes BLOB(5000000) NOT NULL,
                    PRIMARY KEY(document_id,slot_no))
                """);
    }
    static void replace(Store.Tx tx,List<ReceiptImage> images,Store store) throws SQLException {
        Sql.update(tx.c(),"delete from aftersale_draft_image where document_id=?",tx.target());
        for(int index=0; index<images.size(); index++){
            var image=images.get(index);
            Sql.update(tx.c(),"insert into aftersale_draft_image values(?,?,?,?,?)",tx.target(),index+1,
                    image.name(),image.digest(),image.bytes());
            if(index==0)store.hit("AFTERSALE_DRAFT_IMAGE_FIRST");
        }
    }
    static void fromSubmission(Connection c,String id,long version) throws SQLException {
        Sql.update(c,"delete from aftersale_draft_image where document_id=?",id);
        Sql.update(c,"""
                insert into aftersale_draft_image(document_id,slot_no,original_name,content_hash,original_bytes)
                select document_id,slot_no,original_name,content_hash,original_bytes from aftersale_application_image
                where document_id=? and application_version=?
                """,id,version);
    }
    static List<ReceiptImage> read(Connection c,String id) throws SQLException {
        var result=new ArrayList<ReceiptImage>();
        for(var row:Sql.rows(c,"select original_name,content_hash,original_bytes from aftersale_draft_image where document_id=? order by slot_no",id)){
            var image=new ReceiptImage((String)row.get("ORIGINAL_NAME"),(byte[])row.get("ORIGINAL_BYTES"));
            if(!image.digest().equals(row.get("CONTENT_HASH")))throw new IllegalStateException("Draft image could not be verified / 草稿原图核对失败");
            result.add(image);
        }
        return List.copyOf(result);
    }
}
