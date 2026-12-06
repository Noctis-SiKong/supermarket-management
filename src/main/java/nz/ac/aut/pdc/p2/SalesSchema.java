package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Tables specific to checkout, customer vouchers and after-sales. All facts use the business connection. */
final class SalesSchema {
    private SalesSchema() {}

    static void create(Connection c) throws SQLException {
        String[] statements = {
            """
            CREATE TABLE promotion (promotion_id VARCHAR(64) PRIMARY KEY, config_version BIGINT NOT NULL,
                kind VARCHAR(10) NOT NULL CHECK(kind IN ('PERCENT','REDUCTION')), starts_on DATE NOT NULL, ends_on DATE NOT NULL,
                priority INTEGER, pay_percent CLOB, threshold_amount DECIMAL(31,2), reduction DECIMAL(31,2))
            """,
            """
            CREATE TABLE promotion_scope (promotion_id VARCHAR(64) REFERENCES promotion, barcode VARCHAR(14) REFERENCES product,
                PRIMARY KEY(promotion_id,barcode))
            """,
            """
            CREATE TABLE sale (document_id VARCHAR(64) PRIMARY KEY REFERENCES document, selected_promotion_id VARCHAR(64) REFERENCES promotion,
                promotion_snapshot CLOB NOT NULL,gross_total DECIMAL(31,2) NOT NULL,discount_total DECIMAL(31,2) NOT NULL,
                paid_total DECIMAL(31,2) NOT NULL,paid_confirmed SMALLINT NOT NULL CHECK(paid_confirmed=1))
            """,
            """
            CREATE TABLE sale_line (line_id VARCHAR(64) PRIMARY KEY REFERENCES doc_line,product_name_snapshot VARCHAR(256) NOT NULL,
                unit_snapshot VARCHAR(64) NOT NULL,unit_price_snapshot DECIMAL(8,2) NOT NULL,eligible SMALLINT NOT NULL,
                promotion_snapshot CLOB NOT NULL,gross_amount DECIMAL(12,2) NOT NULL,discount_amount DECIMAL(12,2) NOT NULL,
                paid_amount DECIMAL(12,2) NOT NULL)
            """,
            "CREATE TABLE aftersale(document_id VARCHAR(64) PRIMARY KEY REFERENCES document)",
            """
            CREATE TABLE read_trace(event_id VARCHAR(64) PRIMARY KEY REFERENCES doc_event,draft_id VARCHAR(64) NOT NULL REFERENCES aftersale,
                reader_id VARCHAR(64) NOT NULL REFERENCES account,sale_id VARCHAR(64) NOT NULL REFERENCES sale,
                request_key CHAR(36) NOT NULL UNIQUE REFERENCES op_intent)
            """,
            "CREATE INDEX trace_owner ON read_trace(draft_id,reader_id,sale_id)",
            """
            CREATE TABLE redemption(redemption_id VARCHAR(64) PRIMARY KEY, source_line_id VARCHAR(64) NOT NULL UNIQUE REFERENCES doc_line,
                aftersale_id VARCHAR(64) NOT NULL REFERENCES aftersale,original_sale_line_id VARCHAR(64) NOT NULL REFERENCES sale_line,
                kind VARCHAR(10) NOT NULL CHECK(kind IN ('EXCHANGE','REFUND')),effect VARCHAR(8) NOT NULL CHECK(effect IN ('CONSUME','RELEASE')),
                amount DECIMAL(12,2) NOT NULL CHECK(amount>=0),opened SMALLINT NOT NULL,quality_problem SMALLINT NOT NULL,reason_text CLOB,
                reverse_of_id VARCHAR(64) UNIQUE REFERENCES redemption,request_key CHAR(36) NOT NULL REFERENCES op_intent)
            """,
            "CREATE INDEX redemption_original ON redemption(original_sale_line_id,effect)",
            """
            CREATE TABLE replacement(line_id VARCHAR(64) PRIMARY KEY REFERENCES doc_line,aftersale_id VARCHAR(64) NOT NULL REFERENCES aftersale,
                product_name_snapshot VARCHAR(256) NOT NULL,unit_price_snapshot DECIMAL(8,2) NOT NULL,replacement_amount DECIMAL(12,2) NOT NULL,
                exchange_kind VARCHAR(12) NOT NULL,quality_redemption_id VARCHAR(64) UNIQUE REFERENCES redemption)
            """
        };
        try (Statement st = c.createStatement()) {
            for (String sql : statements) st.executeUpdate(sql);
        }
    }
}
