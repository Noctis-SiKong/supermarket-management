package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.sql.SQLException;

/** Submitted evidence and its review are independent of the eventual financial receipt. */
final class AfterSaleReviewSchema {
    private AfterSaleReviewSchema() {}

    static void create(Connection c) throws SQLException {
        try (var st=c.createStatement()) {
            st.executeUpdate("""
                    CREATE TABLE aftersale_application (
                      document_id VARCHAR(64) NOT NULL REFERENCES aftersale,
                      application_version BIGINT NOT NULL,
                      submitted_by VARCHAR(64) NOT NULL REFERENCES account,
                      submitted_at TIMESTAMP NOT NULL, input_snapshot CLOB NOT NULL,
                      quote_snapshot CLOB NOT NULL, decision VARCHAR(12) NOT NULL
                        CHECK (decision IN ('PENDING','APPROVED','DECLINED','WITHDRAWN')),
                      reviewed_by VARCHAR(64) REFERENCES account, reviewed_at TIMESTAMP,
                      review_reason VARCHAR(1024), handoff_key CHAR(36), handoff_at TIMESTAMP,
                      PRIMARY KEY(document_id,application_version))
                    """);
            st.executeUpdate("""
                    CREATE TABLE aftersale_application_image (
                      document_id VARCHAR(64) NOT NULL, application_version BIGINT NOT NULL,
                      slot_no INTEGER NOT NULL, original_name VARCHAR(256) NOT NULL,
                      content_hash CHAR(64) NOT NULL, original_bytes BLOB(5000000) NOT NULL,
                      PRIMARY KEY(document_id,application_version,slot_no),
                      FOREIGN KEY(document_id,application_version)
                        REFERENCES aftersale_application(document_id,application_version))
                    """);
            st.executeUpdate("""
                    CREATE TABLE aftersale_retired_request (
                      request_key CHAR(36) PRIMARY KEY REFERENCES op_intent,
                      document_id VARCHAR(64) NOT NULL, application_version BIGINT NOT NULL,
                      FOREIGN KEY(document_id,application_version)
                        REFERENCES aftersale_application(document_id,application_version))
                    """);
        }
    }
}
