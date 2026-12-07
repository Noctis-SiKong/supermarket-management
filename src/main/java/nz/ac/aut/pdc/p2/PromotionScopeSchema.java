package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.sql.SQLException;

/** Add category membership without changing any historical explicit barcode selections. */
final class PromotionScopeSchema {
    private PromotionScopeSchema() {}

    static void create(Connection c) throws SQLException {
        try (var ddl = c.createStatement()) {
            ddl.executeUpdate("""
                    CREATE TABLE product_category (
                      category_id VARCHAR(64) PRIMARY KEY, name_en VARCHAR(128) NOT NULL,
                      name_zh VARCHAR(128) NOT NULL, config_version BIGINT NOT NULL CHECK (config_version > 0))
                    """);
            ddl.executeUpdate("""
                    CREATE TABLE product_category_member (
                      barcode VARCHAR(14) PRIMARY KEY REFERENCES product, category_id VARCHAR(64) NOT NULL REFERENCES product_category)
                    """);
            ddl.executeUpdate("CREATE INDEX category_products ON product_category_member(category_id,barcode)");
            ddl.executeUpdate("ALTER TABLE promotion ADD COLUMN scope_kind VARCHAR(12) DEFAULT 'PRODUCTS' NOT NULL");
            ddl.executeUpdate("ALTER TABLE promotion ADD COLUMN category_id VARCHAR(64) REFERENCES product_category");
            ddl.executeUpdate("""
                    ALTER TABLE promotion ADD CONSTRAINT valid_offer_scope CHECK (
                        (scope_kind IN ('PRODUCTS','STORE') AND category_id IS NULL)
                        OR (scope_kind='CATEGORY' AND category_id IS NOT NULL))
                    """);
        }
    }
}
