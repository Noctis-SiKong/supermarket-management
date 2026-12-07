# Detailed Functional Specification

This document describes the six desktop workspaces, role authorization matrix, and cross-cutting system guarantees implemented in the P2 Supermarket Management System. For repository setup and launch commands, see [README.md](README.md). For step-by-step verification procedures and seeded test data, see [test-cases/README.md](test-cases/README.md).

---

## 1. Workspace Modules

### 1.1 Checkout (`Checkout` / 收银台)

- **Real-Time Product Search:** Typing in the search field updates matching shelf-eligible candidates immediately. Search matches English names, Chinese names, exact barcodes (including leading-zero codes such as `00183001`), full pinyin (`zhijin`), and pinyin initials (`zj`).
- **IME & Basket Stability:** Changing the search query clears any provisional quantity while preserving the existing basket and its stable line IDs (`SL-*`). Both keyboard selection and mouse clicks are supported in English and Chinese.
- **Dynamic Promotion Evaluation & Best-Offer Selection:** On every preview, the service evaluates all active promotions against the entire basket using current category and store membership, applies P1 precedence and cent-level allocation rules, and automatically selects the best eligible offer.
- **Quote Verification & Settlement:** Confirming payment re-verifies the reviewed quote basis and unreserved shelf stock on the business transaction before posting the sale document (`SALE-*`), negative shelf movement (`S`), signed payment (`+amount`), and immutable sale-time snapshots (used later for after-sales entitlement).

### 1.2 After-sales (`After-sales` / 售后)

After-sales returns and exchanges follow a strict three-stage lifecycle separating proposal, approval, and physical settlement:

1. **Voucher Lookup & Submission (`Process with voucher` / `Items and settlement` — Clerk only):**
   - Starts from a traced exact voucher (`SL-*` stable sale line or `SALE-*` receipt within the 30-day eligibility window in `Asia/Shanghai`).
   - Supports **Return** (`REFUND`) and **Exchange** (`EXCHANGE`), recording quantity, opened/quality-issue flags, return reason, actual disposition, and optional outgoing replacement item(s).
   - Supports uploading, previewing, and replacing an ordered set of original photos (stored as versioned BLOBs with SHA-256 digests in Derby).
   - Submitting creates a versioned application (`AS-*`) without mutating stock or money.
2. **Manager Review (`Review and counter` — Manager / Admin view, Manager approval):**
   - Manager inspects the submitted version, attached original photos, and estimated settlement, then **Approves** that exact version or **Declines** it with a recorded reason.
   - Approval records a review audit event only; original-line remaining entitlement and shelf stock remain unchanged until counter handover.
3. **Counter Handover & Settlement (`Review and counter` — Original Clerk only):**
   - Only the original submitting clerk can take an approved case for counter handover.
   - Taking the case creates a durable counter reservation in one transaction, locking the original-line units/monetary entitlement and outgoing replacement shelf units against competing sales or counters (persisted even if the window is closed).
   - Explicit handover confirmation posts the signed settlement (`-refund`, `+difference`, or `0.00` for same-item quality exchange), completion receipt, original-line redemption, actual disposition, and outgoing shelf movement together, releasing the reservation.
   - Reopening the original sale line shows the exact remaining unit and monetary entitlement.

### 1.3 Inventory & Products (`Inventory` / 库存与商品)

The Inventory workspace exposes up to five sub-tabs depending on the signed-in role:

- **Goods Receipts (`Goods receipts` / 收货):**
  - Supports single-line and multi-line deliveries (such as 24-line shipments) with multiple original delivery-slip images and a dedicated **View original** image viewer.
  - Lifecycle: **Draft** (Manager creates/edits) → **Pending review** (submitted) → **Needs correction** (returned to an assigned clerk, who edits lines and replaces slip images under **My corrections** and resubmits) → **Received into warehouse** (`APPROVED`, posting positive warehouse `W` stock movements).
- **Shelf & Opening Stock (`Shelf & opening stock` / 上架与期初):**
  - **Transfer to shelf (`TRANSFER`):** Moves stock from warehouse (`W`, negative delta) to shelf (`S`, positive delta) in one atomic commit (Clerk and Manager).
  - **Opening stock (`OPENING`):** Registers initial or opening balances directly into `W` or `S` (Manager and Administrator).
- **Products (`Products` / 商品 — Manager & Admin):**
  - Maintains product barcodes, bilingual names and units (English/Chinese), selling prices, zero-price notes, category definitions (e.g., `HOME`, `SNACKS`, `DRINKS`), and product-category membership.
- **Loss & Disposition (`Loss & disposition` / 报损与处置 — Manager & Admin):**
  - Records warehouse or shelf stock losses (`W` or `S`) with reason and physical disposition. Managers register new losses; Administrators can open and correct existing loss registrations.
- **Whole-Document Reversal (`Whole reversal` / 整单冲销 — Manager & Admin):**
  - Previewing a document displays every offsetting stock delta, offsetting signed money entry, and released after-sales entitlement.
  - **Pre-Reversal Dependency Check:** If downstream operations depend on the document (for example, shelf stock already sold or transferred, or a sale line already redeemed by an after-sales case), the preview lists the blocking obstacles and blocks authorization to preserve ledger integrity.

### 1.4 Promotions (`Promotions` / 促销活动 — Manager & Admin)

- **Versioned Rules:** Each promotion version stores its discount parameters (percentage or threshold/fixed rules inherited from P1), effective start/end dates (`Asia/Shanghai`), and complete scope definition.
- **Three Dynamic Scopes:**
  - **Explicit barcodes:** Deduplicated list of specific product barcodes.
  - **Category scope (`CATEGORY`):** Resolves dynamically on the sale's database connection using current category membership, automatically covering newly added or reclassified products.
  - **Whole-store scope (`STORE`):** Applies across all eligible store products during its active date window.
- **Lifecycle States:** Supports active offers (e.g., `HOUSEHOLD90`), scheduled future offers (e.g., `NEXT-STORE90`), and expired offers (e.g., `PAST-SNACK80`), while preserving historical posted sale lines as immutable snapshots.

### 1.5 History & Product Movements (`History` / 历史)

- **Documents Tab:**
  - Clerks see **My documents** (scoped to their own operations). Managers and Administrators see **All store documents**.
  - Supports filtering by reference/keyword and double-clicking any row to inspect full document details. From detail view, Managers/Admins can jump directly to **Reverse whole document**, and Administrators can jump to **Correct registration**.
- **Product Movements Tab (`Product movements` / 商品流水 — Manager & Admin only):**
  - Opening the tab with an empty barcode field automatically loads the **latest 50 stock ledger entries** ordered by `commit_ordinal DESC, event_key`.
  - Entering an exact barcode (e.g., `00183021`) traces all warehouse (`W`) and shelf (`S`) movements for that product; clearing the field restores the latest 50 rows.
  - Selecting any movement row and clicking **Open source** opens the exact originating document (`OPEN-*`, `RCV-*`, `SALE-*`, `AS-*`, etc.).

### 1.6 Check Payments / Financial Recovery (`Check payments` / 查询收退款)

- **Personal Payment & Refund Lookup:** Every operator can inspect their own completed sales and signed after-sales settlements (including historically seeded sales such as `clerk.b`'s `SALE-DEMO-01` and `manager.demo`'s `3.00` sample sale, cross-checked against original keys, documents, lines, stock, money, and receipts).
- **Neutral Boundary Guards:** Entering a blank string, whitespace-only input, unknown reference, wrong document type, or another operator's document returns neutral feedback, creates **zero** pending recovery rows, writes **zero** ledger entries, and keeps workspace navigation unlocked.
- **Interrupted Payment & Duplicate-Posting Protection:** If a real financial operation is interrupted mid-flight (`AFTER_PREPARE` or lost `AFTER_COMMIT` feedback), the system records the unresolved `op_intent` and locks non-recovery/non-history tabs until the operator queries the original request key:
  - If the original commit succeeded, recovery resolves to the single posted receipt and hides retry/repost actions.
  - If the original commit rolled back or no posting occurred, recovery confirms the safe state and allows controlled retry or claim release without duplicate charges or double refunds.

---

## 2. Role Permission Matrix

The table below reflects the exact UI visibility and service-level authorization enforced across `Desktop`, `InventoryPanel`, `AfterSalePage`, `HistoryPage`, `ReceiptPage`, `StockPage`, and the backend services.

| Workspace / Capability | `CLERK` | `MANAGER` | `ADMIN` |
| --- | :---: | :---: | :---: |
| **Checkout** (search, basket, confirm sale) | Yes | Yes | No |
| **After-sales:** Submit new return / exchange draft & photos | Yes | No | No |
| **After-sales:** Approve / decline submitted applications | No | Yes | View only |
| **After-sales:** Counter handover & settlement confirmation | Original clerk only | No | No |
| **Inventory → Goods receipts:** Create / edit own draft | No | Yes | No |
| **Inventory → Goods receipts:** Correct returned receipt (`My corrections`) | Assigned clerk | No | No |
| **Inventory → Goods receipts:** Approve / return pending receipt | No | Yes | Yes |
| **Inventory → Shelf & opening:** Transfer `W → S` (`TRANSFER`) | Yes | Yes | No |
| **Inventory → Shelf & opening:** Opening stock (`OPENING`) | No | Yes | Yes |
| **Inventory → Products:** Manage products & categories | No | Yes | Yes |
| **Inventory → Loss & disposition:** Register new loss | No | Yes | No |
| **Inventory → Loss & disposition:** View / correct loss registration | No | View | Yes (correct) |
| **Inventory → Whole reversal:** Preview & authorize reversal | No | Yes | Yes |
| **Promotions:** Create / edit dynamic offers | No | Yes | Yes |
| **History:** `My documents` (own records) | Yes | — | — |
| **History:** `All store documents` (storewide) | No | Yes | Yes |
| **History:** `Product movements` (latest 50 & barcode trace) | No | Yes | Yes |
| **Check payments:** Personal payment/refund lookup & recovery | Yes (own) | Yes (own) | Yes (own) |

---

## 3. Cross-Cutting Capabilities

### 3.1 Live Bilingual UI & Historical Snapshot Preservation

- A header toggle switches between **English** and **中文** at any time—including on the sign-in screen—without discarding in-progress form fields or reloading the database.
- Public document prefixes (`SALE`, `RCV`, `AS`, `OPEN`, `REV`) remain consistent across languages, and older printed references resolve to the same records.
- Posted sales and after-sales settlements retain immutable sale-time price, promotion, and line snapshots, ensuring later catalog edits or language switches never alter historical financial records.

### 3.2 Embedded Derby Transactions & Crash Recovery

- All store state resides in a local Apache Derby Embedded directory with serializable transaction boundaries for stock, money, and counter reservations.
- Every committed business operation receives a monotonic `commit_ordinal` and idempotent `request_key` (`op_intent` / `op_result`), enabling deterministic audit queries and duplicate-posting prevention across crashes or lost UI feedback.
- First-launch seeding builds the chosen profile in a private bootstrap and publishes it only when complete, preserving the recorded first business date (`Asia/Shanghai`) even across interrupted initialization.

### 3.3 Built-in Store Profiles: `SHOP` vs. `GRADING`

The launcher enforces strict profile isolation: an existing database directory remembers its store purpose (`SHOP` or `GRADING`) and rejects attempts to reopen it under a conflicting explicit profile flag.

| Dimension | `SHOP` Practice Store (`.\run.cmd`) | `GRADING` Store (`.\run.cmd --grading`) |
| --- | --- | --- |
| **Default Directory** | `data/p2-shop` | `data/p2-grading` |
| **Catalog Size** | 30 products (4 grading items + 26 catalog items in `HOME`, `SNACKS`, `DRINKS`, and uncategorized cups) | 4 products (`82000001`–`82000004`: tissues, cotton cloth, drinking cup, travel cup) |
| **Seeded Accounts** | 5 accounts (`manager.demo`, `clerk.a`, `clerk.b`, `clerk.trial`, `admin.demo`) | 4 accounts (`manager.demo`, `clerk.a`, `clerk.b`, `admin.demo`) |
| **Goods Receipts** | 6 staged receipts (`RCV-DAY-6101`–`6106`), including 24-line delivery and correction roundtrip | 1 pending cloth receipt (`RCV-DEMO-01`, 4 pieces of `82000002`) |
| **After-sales & Sales** | 6 cup sales (`SALE-DAY-6201`–`6206`), 4 staged applications (`AS-DAY-6301`–`6304`), 2 unused vouchers (`SL-SHOP-05`/`06`), manager `3.00` sale, plus `SALE-DEMO-01` | 1 historical cup sale (`SALE-DEMO-01`, `SL-DEMO-01`, 2 cups for `16.00`, dated day −1) |
| **Promotions** | 3 dynamic offers (`HOUSEHOLD90` active, `NEXT-STORE90` future, `PAST-SNACK80` expired) | None initially |
| **Primary Purpose** | Full-feature exploration, QA walkthroughs, and multi-scenario manual verification | Course three-step continuous grading route ([PRD §2.3](docs/p2/Project_PRD.md#23-three-step-grading-route-in-the-same-database)) |
