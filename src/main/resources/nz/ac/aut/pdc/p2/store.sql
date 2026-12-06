CREATE TABLE account (
 account_id VARCHAR(64) PRIMARY KEY, username VARCHAR(256) NOT NULL UNIQUE, password_hash VARCHAR(512) NOT NULL,
 role VARCHAR(40) NOT NULL CHECK(role IN ('CLERK','MANAGER','ADMIN'))
);
CREATE TABLE seed_state (
 singleton_id SMALLINT PRIMARY KEY CHECK(singleton_id=1), schema_version INT NOT NULL, dataset_version INT NOT NULL,
 seed_date DATE NOT NULL, stage VARCHAR(40) NOT NULL
);
CREATE TABLE commit_counter (singleton_id SMALLINT PRIMARY KEY CHECK(singleton_id=1), last_ordinal BIGINT NOT NULL CHECK(last_ordinal>=0));
CREATE TABLE product (
 barcode VARCHAR(14) PRIMARY KEY CHECK(LENGTH(barcode) BETWEEN 8 AND 14),
 config_version BIGINT NOT NULL CHECK(config_version>0), name VARCHAR(256) NOT NULL, unit VARCHAR(64) NOT NULL,
 selling_price DECIMAL(8,2) NOT NULL CHECK(selling_price>=0), zero_price_note CLOB
);
CREATE TABLE document (
 document_id VARCHAR(64) PRIMARY KEY, kind VARCHAR(40) NOT NULL, status VARCHAR(40) NOT NULL,
 created_by VARCHAR(64) NOT NULL REFERENCES account, created_at TIMESTAMP NOT NULL,
 confirmed_by VARCHAR(64) REFERENCES account, confirmed_at TIMESTAMP, reason CLOB,
 version BIGINT NOT NULL CHECK(version>0), draft_input CLOB
);
CREATE INDEX doc_creator ON document(created_by,created_at);
CREATE INDEX doc_status ON document(kind,status);
CREATE TABLE doc_line (
 line_id VARCHAR(64) PRIMARY KEY, document_id VARCHAR(64) NOT NULL REFERENCES document,
 line_kind VARCHAR(40) NOT NULL, barcode VARCHAR(14) NOT NULL REFERENCES product,
 quantity INT NOT NULL CHECK(quantity BETWEEN 1 AND 9999), disposition CLOB
);
CREATE INDEX doc_lines ON doc_line(document_id);
CREATE INDEX product_lines ON doc_line(barcode);
CREATE TABLE doc_event (
 event_id VARCHAR(64) PRIMARY KEY, document_id VARCHAR(64) NOT NULL REFERENCES document, version BIGINT NOT NULL CHECK(version>0),
 action VARCHAR(40) NOT NULL, actor_id VARCHAR(64) NOT NULL REFERENCES account, occurred_at TIMESTAMP NOT NULL,
 detail_snapshot CLOB NOT NULL, UNIQUE(document_id,version)
);
CREATE TABLE op_intent (
 request_key CHAR(36) PRIMARY KEY, kind VARCHAR(40) NOT NULL, actor_id VARCHAR(64) NOT NULL REFERENCES account,
 canonical_input CLOB NOT NULL, content_hash CHAR(64) NOT NULL, target_id VARCHAR(64) NOT NULL,
 draft_id VARCHAR(64) REFERENCES document ON DELETE SET NULL, expected_version BIGINT, created_at TIMESTAMP NOT NULL,
 superseded_by CHAR(36) REFERENCES op_intent
);
CREATE INDEX intent_target ON op_intent(target_id,kind,actor_id);
CREATE TABLE op_result (
 request_key CHAR(36) PRIMARY KEY REFERENCES op_intent, commit_ordinal BIGINT NOT NULL UNIQUE CHECK(commit_ordinal>0),
 completed_at TIMESTAMP NOT NULL, document_id VARCHAR(64) REFERENCES document ON DELETE SET NULL, receipt_snapshot CLOB NOT NULL
);
CREATE TABLE stock_entry (
 stock_entry_id VARCHAR(64) PRIMARY KEY, source_line_id VARCHAR(64) NOT NULL REFERENCES doc_line,
 position CHAR(1) NOT NULL CHECK(position IN ('W','S')), quantity_delta INT NOT NULL CHECK(quantity_delta<>0),
 commit_ordinal BIGINT NOT NULL REFERENCES op_result(commit_ordinal), event_key VARCHAR(200) NOT NULL UNIQUE,
 receipt_review_id VARCHAR(64), reverse_of_id VARCHAR(64) UNIQUE REFERENCES stock_entry, transfer_key VARCHAR(64)
);
CREATE INDEX movement_line ON stock_entry(source_line_id,position);
CREATE TABLE money_entry (
 money_entry_id VARCHAR(64) PRIMARY KEY, document_id VARCHAR(64) NOT NULL REFERENCES document,
 amount_signed DECIMAL(31,2) NOT NULL, request_key CHAR(36) NOT NULL REFERENCES op_intent, leg_key VARCHAR(100) NOT NULL,
 reverse_of_id VARCHAR(64) UNIQUE REFERENCES money_entry, UNIQUE(request_key,leg_key)
)
