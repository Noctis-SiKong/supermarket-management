# Technical Test Manual & Seeded Test Cases

This manual provides end-to-end manual verification procedures for developers, QA engineers, and graders testing the P2 Supermarket Management System. For architecture overview and build commands, see [../README.md](../README.md). For full functional rules and role permissions, see [../FEATURES.md](../FEATURES.md).

---

## 1. Test Environment Preparation & Data Isolation

Run all commands from the `Project/` root directory in PowerShell (JDK 17+ required). The launcher [run.cmd](../run.cmd) prints the executable JAR path, SHA-256 digest, database directory, and store profile on startup.

| Profile | Default Command | Default Directory | Clean Isolated Test Copy Command |
| --- | --- | --- | --- |
| **SHOP** (30 products) | `.\run.cmd` | `data/p2-shop` | `.\run.cmd --demo --db ".\data\test-run-1"` |
| **GRADING** (4 products) | `.\run.cmd --grading` | `data/p2-grading` | `.\run.cmd --grading --db ".\data\grading-run-1"` |

> **Data Protection Notice:** Always use an isolated directory such as `.\run.cmd --demo --db ".\data\test-run-1"` for repeatable or destructive test runs so you do **not** overwrite or pollute the live working store at `data/p2-shop`. Reopening the same `--db` directory resumes that exact store's documents, stock, and business date.

**Conventions used in this manual:**
- **`DAY`**: On first launch, a new store records its business date in `Asia/Shanghai` as 8 digits (`YYYYMMDD`, e.g., `20261208`). Replace `DAY` in document numbers below with that date.
- **Public prefixes**: `SALE` (sale), `RCV` (goods receipt), `AS` (after-sales application), `OPEN` (opening stock), `REV` (reversal). Prefixes are identical in English and Chinese.
- **Voucher window**: Each new store starts its own 30-day after-sales eligibility window.

---

## 2. Built-in Seeded Test Accounts

The five built-in seeded test accounts below are pre-populated by the bootstrapper (`clerk.trial` is seeded in **SHOP** only; the other four exist in both **SHOP** and **GRADING**):

| Username | Password | Role | Initial Seeded Data & Primary Testable Entry Points |
| --- | --- | --- | --- |
| `manager.demo` | `DemoManager26` | `MANAGER` | **SHOP:** Owns the `3.00` CNY sample sale (`00183021`); reviews `RCV-DAY-6101`–`6106` and `AS-DAY-6301`; accesses **History → Product movements** and **Promotions**.<br>**GRADING:** Approves pending cloth receipt `RCV-DEMO-01`. |
| `clerk.a` | `DemoClerkA26` | `CLERK` | **SHOP:** Owns `SALE-DAY-6201`–`6206`, completed refund `AS-DAY-6303` (`-8.00`), completed exchange `AS-DAY-6304` (`+2.00`), approved exchange `AS-DAY-6302`, and returned receipt `RCV-DAY-6103` under **My corrections**.<br>**GRADING:** Sells `82000001` and handles `SL-DEMO-01` exchange submission & counter handover. |
| `clerk.b` | `DemoClerkB26` | `CLERK` | **SHOP & GRADING:** Owns historical seeded cup sale `SALE-DEMO-01` (`SL-DEMO-01`, 2× `82000003`, `+16.00` CNY, dated day −1), visible in **Check payments** and **History → My documents**. |
| `clerk.trial` | `DemoTrial26` | `CLERK` | **SHOP only:** Initially empty personal payments (`0` rows). Used to test empty states and lookup boundary guards. |
| `admin.demo` | `DemoAdmin26` | `ADMIN` | **SHOP & GRADING:** Storewide **History**, **Products** & categories, **Promotions**, **Loss & disposition** corrections, and **Whole reversal** (no **Checkout** tab). |

---

## 3. Detailed Module-by-Module Test Checklist

Unless noted otherwise, execute sections **(a)** through **(f)** on a fresh isolated **SHOP** store (`.\run.cmd --demo --db ".\data\test-run-1"`), and section **(g)** on a fresh isolated **GRADING** store (`.\run.cmd --grading --db ".\data\grading-run-1"`).

### (a) Checkout, Bilingual / Pinyin / Leading-Zero Search & Dynamic Promotions

#### Case A1: Real-time search, leading-zero barcodes, and basket stability
- **Precondition & Account:** Fresh **SHOP** store; sign in as `clerk.a` / `DemoClerkA26`; open **Checkout**.
- **Step-by-step Actions:**
  1. Type `pocket tissues`, then switch language to **中文** and type `纸巾`, then test full pinyin `zhijin` and initials `zj`.
  2. Type exact leading-zero barcodes `00183001`, `00183002`, and `00183003` one by one.
  3. Select `00183001` using the mouse, enter quantity `1`, and add to the basket.
  4. Change the search box to `00183002`, select with keyboard, and confirm a provisional quantity is cleared when the search text changes while the existing `00183001` basket line remains intact.
- **Expected UI & Ledger Outcome:**
  - All search modes (English, Chinese, `zhijin`, `zj`, and leading-zero barcodes) surface the matching tissue items (`00183001`–`00183003`).
  - Existing basket items and their stable line IDs stay untouched when searching for additional items.

#### Case A2: Dynamic promotion evaluation (`HOUSEHOLD90` → `18.60` CNY)
- **Precondition & Account:** Fresh **SHOP** store; active promotion `HOUSEHOLD90` (90% = 10% off `HOME`, day −1 to +30), future `NEXT-STORE90` (day +31 to +45), expired `PAST-SNACK80` (day −15 to −2); sign in as `clerk.a`.
- **Step-by-step Actions:**
  1. Clear any draft basket in **Checkout**.
  2. Add **1×** `00183001` Riverleaf pocket tissues (`HOME`, `4.00`).
  3. Add **1×** `00183004` Riverleaf lemon dish soap (`HOME`, `10.00`).
  4. Add **1×** `00183016` Orchard Bay mango juice (`DRINKS`, `6.00`).
  5. Preview the total, then confirm payment.
- **Expected UI & Ledger Outcome:**
  - Only `HOUSEHOLD90` applies (`HOME` subtotal `4.00 + 10.00 = 14.00` × `90%` = `12.60`; `DRINKS` item `6.00` undiscounted).
  - Final payable total is **`18.60` CNY**. Neither `NEXT-STORE90` nor `PAST-SNACK80` is applied.
  - Confirming posts one `SALE-DAY-*` receipt, one `+18.60` payment in `clerk.a`'s **Check payments**, and `-1` shelf (`S`) movements for `00183001`, `00183004`, and `00183016`.
  - *(Optional scope test)* On a separate fresh copy, sign in as `manager.demo`, edit/create `SNACKS`, `DRINKS`, or `STORE` promotions under **Promotions**, and verify Checkout dynamically applies the best offer to newly classified items.

---

### (b) Goods Receipts, 24-Line Delivery & Correction Roundtrip

The **SHOP** profile seeds six staged goods receipts:

| Exact Reference | Account & Primary Action | Initial Seeded State & Bundled Images |
| --- | --- | --- |
| `RCV-DAY-6101` | `manager.demo` → open draft, attach a delivery image | `DRAFT` · 1 line (`00183001` Riverleaf pocket tissues ×3), no images |
| `RCV-DAY-6102` | `manager.demo` → open pending review, inspect lines & 3 sheets | `PENDING_REVIEW` · 24 products; sheets [long-1.png](receiving/long-1.png), [long-2.png](receiving/long-2.png), [long-3.png](receiving/long-3.png) |
| `RCV-DAY-6103` | `clerk.a` → open **My corrections**, recount 3 → 2, replace slip, save & submit | `NEEDS_CORRECTION` · returned to `clerk.a`, 3 packs on [packing.png](receiving/packing.png); replace with [recount.png](receiving/recount.png) |
| `RCV-DAY-6104` | `manager.demo` → review resubmission and approve | `PENDING_REVIEW` · resubmitted by `clerk.a` with 2-pack note and [recount.png](receiving/recount.png) |
| `RCV-DAY-6105` | `manager.demo` → inspect approved receipt in **History** | `APPROVED` · 3 packs, [packing.png](receiving/packing.png), posted to warehouse (`W`) |
| `RCV-DAY-6106` | `manager.demo` → open pending review without image | `PENDING_REVIEW` · 1 line (`00183001` ×3), no image |

#### Case B1: Draft editing, 24-line review, and original-image viewer (`RCV-DAY-6101`, `6102`, `6105`, `6106`)
- **Precondition & Account:** Sign in as `manager.demo` / `DemoManager26`; open **Inventory → Goods receipts**.
- **Step-by-step Actions:**
  1. Open `RCV-DAY-6101` (draft), upload a sample PNG (e.g., `test-cases/receiving/packing.png`), click **View original** to verify decoding, then save.
  2. Open `RCV-DAY-6102` (pending review), scroll through all 24 product lines, select different lines, and open sheets 1–3 (`long-1.png`, `long-2.png`, `long-3.png`) in the original-image viewer.
  3. Open `RCV-DAY-6106` (pending review, no image) to verify zero-image handling; open `RCV-DAY-6105` in **History** to verify approved warehouse (`W`) entry and archived image.
- **Expected UI & Ledger Outcome:**
  - All 24 lines and all 3 delivery sheets display cleanly; zooming/paging in the viewer works without losing selection.
  - Images saved in submitted receipts remain viewable from Derby even if the original disk file is moved.

#### Case B2: Clerk correction roundtrip & approval (`RCV-DAY-6103` and `RCV-DAY-6104`)
- **Precondition & Account:** Sign in as `clerk.a` / `DemoClerkA26`; open **Inventory → Goods receipts**.
- **Step-by-step Actions:**
  1. Select `RCV-DAY-6103` under **My corrections** (status `Needs correction`).
  2. Change `00183001` quantity from `3` to `2`, replace the original slip (`packing.png`) with `test-cases/receiving/recount.png`, add a recount note, click **Save**, then **Submit**.
  3. Sign out and sign in as `manager.demo`. Open `RCV-DAY-6103` (and compare with pre-resubmitted `RCV-DAY-6104`), inspect the replaced image and note, and click **Approve**.
- **Expected UI & Ledger Outcome:**
  - After clerk submission, `RCV-DAY-6103` moves to `Pending review`.
  - After manager approval, status becomes `Received into warehouse` (`APPROVED`) and warehouse (`W`) balance for `00183001` increases by `+2` (verifiable in **History → Product movements**).

---

### (c) After-sales Full Lifecycle

All six seeded after-sales base sales (`SALE-DAY-6201`–`6206`) are owned by `clerk.a` and sell **2× Pebble Cove stoneware cup** (`00183023`, `8.00` each, `16.00` total). Replacement items are **Pebble Cove travel tumbler** (`00183024`, `10.00`, initial **SHOP** shelf balance `3` after seeded `AS-DAY-6304` consumed 1 of 4) and **Pebble Cove picnic cup** (`00183025`, `6.00`).

| Sale Receipt | Stable Line | Initial Application State | Sample Image |
| --- | --- | --- | --- |
| `SALE-DAY-6201` | `SL-SHOP-01` | `AS-DAY-6301` — Refund submitted, awaiting manager | [refund-pending.png](after-sales/refund-pending.png) |
| `SALE-DAY-6202` | `SL-SHOP-02` | `AS-DAY-6302` — Exchange approved, awaiting `clerk.a` handover | [swap-approved.png](after-sales/swap-approved.png) |
| `SALE-DAY-6203` | `SL-SHOP-03` | `AS-DAY-6303` — Refund completed by `clerk.a` (`-8.00`) | [refund-completed.png](after-sales/refund-completed.png) |
| `SALE-DAY-6204` | `SL-SHOP-04` | `AS-DAY-6304` — Exchange completed by `clerk.a` (`+2.00`) | [swap-completed.png](after-sales/swap-completed.png) |
| `SALE-DAY-6205` | `SL-SHOP-05` | Unused voucher for a fresh **refund** | [refund-new.png](after-sales/refund-new.png) |
| `SALE-DAY-6206` | `SL-SHOP-06` | Unused voucher for a fresh **exchange** | [swap-new.png](after-sales/swap-new.png) |

#### Case C1: Inspect pre-seeded four lifecycle states (`AS-DAY-6301`–`6304`)
- **Precondition & Account:** Sign in as `manager.demo` (and optionally `clerk.a`); open **After-sales → Review and counter**.
- **Step-by-step Actions:**
  1. Open `AS-DAY-6301` (pending review), `AS-DAY-6302` (approved, awaiting handover), `AS-DAY-6303` (completed refund `-8.00`), and `AS-DAY-6304` (completed exchange `+2.00`).
- **Expected UI & Ledger Outcome:**
  - Each case shows its exact status, attached original photo, quote/settlement amount, and audit actors.

#### Case C2: Fresh refund lifecycle (`SL-SHOP-05`)
- **Precondition & Account:** Fresh **SHOP** store; start as `clerk.a` / `DemoClerkA26`.
- **Step-by-step Actions:**
  1. In **After-sales → Process with voucher**, enter `SL-SHOP-05` and load the original sale.
  2. Choose **Return**, enter quantity `1` (unopened), enter reason and actual disposition, upload `test-cases/after-sales/refund-new.png`, preview (`-8.00`), and click **Submit**. Note the generated `AS-DAY-*` number.
  3. Sign out and sign in as `manager.demo`. Open the submitted `AS-DAY-*` under **After-sales → Review and counter**, inspect the photo and `-8.00` estimate, and click **Approve**.
  4. Verify before handover that `SL-SHOP-05` still retains `2` units and `16.00` available entitlement.
  5. Sign out and sign in as `clerk.a`. Open the approved `AS-DAY-*` under **Review and counter**, begin counter handover, hand back `8.00`, and confirm actual refund.
  6. Reopen `SL-SHOP-05` / the completed `AS-DAY-*`.
- **Expected UI & Ledger Outcome:**
  - Approval alone posts **zero** stock or money.
  - Counter confirmation posts `-8.00` in `clerk.a`'s **Check payments**, records actual disposition, and reduces `SL-SHOP-05` remaining entitlement to **`1` unit / `8.00` CNY**.

#### Case C3: Fresh exchange lifecycle (`SL-SHOP-06`, shelf `3 → 2`)
- **Precondition & Account:** Fresh **SHOP** store (complete Case C3 **before** settling `AS-DAY-6302` if verifying travel tumbler shelf `3 → 2`); start as `clerk.a`.
- **Step-by-step Actions:**
  1. In **After-sales → Process with voucher**, enter `SL-SHOP-06` and load the original sale.
  2. Choose **Exchange**, enter `1` returned unopened cup (`00183023`), add `1` outgoing travel tumbler (`00183024`, `10.00`), enter reason and disposition, upload `test-cases/after-sales/swap-new.png`, preview (`+2.00`), and **Submit**.
  3. Sign in as `manager.demo`, open the submitted `AS-DAY-*` under **Review and counter**, inspect photo and `+2.00` quote, and **Approve**.
  4. Sign back in as `clerk.a`, open the approved `AS-DAY-*`, begin counter handover (reserves entitlement and outgoing tumbler), collect `+2.00`, and confirm the physical exchange.
  5. Reopen `SL-SHOP-06` and check **History → Product movements** for `00183024`.
- **Expected UI & Ledger Outcome:**
  - Remaining entitlement on `SL-SHOP-06` is **`1` unit / `8.00` CNY**.
  - Travel tumbler (`00183024`) shelf balance drops from **`3 → 2`** with a `-1` shelf movement linked to the `AS-DAY-*` document.
  - Signed payment `+2.00` appears in `clerk.a`'s **Check payments**, alongside recorded approval actor and disposition.
  - *(Optional)* Use a separate fresh store to test a cheaper replacement (`00183025`, `-2.00`) or a same-item quality exchange (`0.00`).

---

### (d) History & Product Movements

#### Case D1: Latest-50 default load, exact-barcode trace (`00183021`), and Open source
- **Precondition & Account:** Fresh **SHOP** store; sign in as `manager.demo` / `DemoManager26`.
- **Step-by-step Actions:**
  1. Open **History**, then switch to the **Product movements** tab **without** typing a barcode.
  2. Observe the row count and ordering.
  3. Enter `00183021` (Reedbank sparkling water) and click **Trace movements**.
  4. Select the `-1` sale movement row and click **Open source**.
  5. Return to **Product movements**, enter an unknown barcode (e.g., `99999999`), click **Trace movements**, then clear the barcode field and click **Trace movements** again.
- **Expected UI & Ledger Outcome:**
  - First visit with blank barcode loads **exactly 50 rows** in descending `commit_ordinal` order.
  - Filtering `00183021` returns **2 rows**: shelf opening (`OPEN-DAY-*`, `+1`) and manager sale (`SALE-DAY-*`, e.g., `SALE-DAY-1196`, `-1`, net shelf balance `0`).
  - **Open source** opens the exact manager sale receipt (`3.00` CNY).
  - Unknown barcode shows `0` rows (`No matching stock movements.`); clearing restores the latest **50 rows**.

#### Case D2: Clerk history tab isolation
- **Precondition & Account:** Sign in as `clerk.a` / `DemoClerkA26`.
- **Step-by-step Actions:**
  1. Open **History**.
- **Expected UI & Ledger Outcome:**
  - Only **1 tab** is visible (**My documents**). The **All store documents** and **Product movements** tabs are not shown.

---

### (e) Check Payments & Boundary Guards

#### Case E1: Manager, Clerk A, and Clerk B personal payment lookup
- **Precondition & Account:** Fresh **SHOP** store.
- **Step-by-step Actions:**
  1. Sign in as `manager.demo` → open **Check payments**.
  2. Sign in as `clerk.a` → open **Check payments**.
  3. Sign in as `clerk.b` → open **Check payments** and look up `SALE-DEMO-01`.
- **Expected UI & Ledger Outcome:**
  - `manager.demo` sees the **`3.00` CNY** sample sale of 1 can of Reedbank sparkling water (`00183021`). *(Note: On upgraded legacy stores where `00183021` already has shelf movements, the bootstrap selects another untouched priced product—or fallback `99183021`—to preserve earlier reversal eligibility.)*
  - `clerk.a` sees the six practice sales (`SALE-DAY-6201`–`6206`), completed refund (`-8.00` from `AS-DAY-6303`), and completed exchange (`+2.00` from `AS-DAY-6304`).
  - `clerk.b` sees `SALE-DEMO-01` (**`+16.00` CNY**, 2× `82000003` Qingwan drinking cups) with settled status (never `PENDING`).

#### Case E2: Empty account and invalid/cross-operator lookup boundary guards
- **Precondition & Account:** Fresh **SHOP** store; sign in as `clerk.trial` / `DemoTrial26`.
- **Step-by-step Actions:**
  1. Open **Check payments** and click Refresh.
  2. Query each of the following inputs in turn:
     - Empty string `""`
     - Whitespace only `"   "`
     - Unknown reference `SALE-00000000-9999`
     - Wrong document type `RCV-DAY-6105`
     - Another operator's sale `SALE-DEMO-01`
  3. Click **Checkout** in the top navigation bar.
- **Expected UI & Ledger Outcome:**
  - Initial list is empty (`0` rows).
  - Every invalid or other-operator lookup returns neutral operator feedback, creates **zero** pending recovery rows, writes **zero** ledger entries, and does **not** lock navigation—switching to **Checkout** succeeds immediately.
  - *(Note: Genuine interrupted financial requests—such as `AFTER_PREPARE` or lost `AFTER_COMMIT` feedback—are covered by automated JUnit/GUI recovery drivers `FinancialRecoveryTest`, `refund-lost`, and `payment-pending-guard`, which verify navigation lock until reconciliation and single-posting guarantees.)*

---

### (f) Inventory Operations, Loss & Whole-Document Reversal

#### Case F1: Opening stock, shelf transfer, and stock loss / correction
- **Precondition & Account:** Fresh **SHOP** store.
- **Step-by-step Actions:**
  1. Sign in as `manager.demo` → **Inventory → Shelf & opening stock**.
  2. Register an **Opening stock** (`OPENING`) of `+5` into Warehouse (`W`) for `00183006` (Cloudmill kitchen roll, initially `W=0, S=0`). Note the `OPEN-DAY-*` number.
  3. Switch mode to **Transfer to shelf** (`TRANSFER`) and transfer `2` units of `00183006` from `W` to `S`.
  4. Open **Inventory → Loss & disposition**, register a loss of `1` unit of `00183006` from `W` with reason and disposition.
  5. Sign in as `admin.demo`, open **History → All store documents**, double-click the loss document, and click **Correct registration** to verify admin correction access.
- **Expected UI & Ledger Outcome:**
  - `00183006` balances progress cleanly (`W: 0 → 5 → 3 → 2`, `S: 0 → 2`).
  - `admin.demo` can open the loss document for correction, while `manager.demo` is the role that creates new loss registrations.

#### Case F2: Whole-document reversal & pre-reversal dependency blocking
- **Precondition & Account:** Same store as Case F1; sign in as `manager.demo` or `admin.demo`; open **Inventory → Whole reversal**.
- **Step-by-step Actions:**
  1. Enter `SALE-DAY-6203` (which already has completed refund `AS-DAY-6303`) and click **Preview all effects**. Attempt to authorize reversal.
  2. Enter the `OPEN-DAY-*` document from Case F1 (whose warehouse stock was subsequently transferred and lost) and click **Preview all effects**.
  3. Register a brand-new untouched **Opening stock** of `+1` into `W` for `00183006`, enter its `OPEN-DAY-*` number in **Whole reversal**, click **Preview all effects**, provide a reason, and click **Authorize whole reversal**.
- **Expected UI & Ledger Outcome:**
  - For `SALE-DAY-6203` and the Case F1 opening, preview displays **Whole reversal blocked** with specific downstream dependency obstacles; authorization is rejected and no ledger changes occur.
  - For the untouched opening, preview lists the offsetting `-1` movement, authorization creates a `REV-DAY-*` document, marks the original as `Reversed`, and restores `W` balance.

---

### (g) GRADING Store Three-Step Continuous Route Quick Check

This route verifies the official course grading scenario ([PRD §2.3](../docs/p2/Project_PRD.md#23-three-step-grading-route-in-the-same-database)) in a **single** grading database.

- **Environment Setup:** Launch `.\run.cmd --grading --db ".\data\grading-run-1"` (or default `.\run.cmd --grading`).
- **Initial Grading Balances:**
  - `82000001` Qinghe tissues (`4.00`): `W=10, S=5`
  - `82000002` Qinghe cotton cloth (`6.00`): `W=2, S=0` (pending receipt `RCV-DEMO-01` for `4` pieces)
  - `82000003` Qingwan drinking cup (`8.00`): `W=0, S=2` (after historical `SALE-DEMO-01` of 2 cups for `16.00`)
  - `82000004` Qingwan travel cup (`10.00`): `W=0, S=3`

| Step | Account | Actions | Expected UI & Ledger Outcome |
| --- | --- | --- | --- |
| **1. Approve cloth receipt** | `manager.demo` / `DemoManager26` | Open **Inventory → Goods receipts** → select pending `RCV-DEMO-01` (4 pieces of `82000002`) → **Approve**. | `RCV-DEMO-01` becomes `Received into warehouse`; `82000002` Warehouse `W` rises `2 → 6`. |
| **2. Sell tissues & persist across restart** | `clerk.a` / `DemoClerkA26` | Open **Checkout** → scan/enter `82000001`, quantity `2`, confirm sale (`8.00` CNY). Note the `SALE-*` number. **Close** the app completely and **reopen** the same `--db` directory. Sign in as `clerk.a` and open **Check payments** / **History**. | `82000001` Shelf `S` drops `5 → 3`; single `+8.00` CNY payment persists after restart. |
| **3. Cross-clerk exchange (`SL-DEMO-01`)** | `clerk.a` → `manager.demo` → `clerk.a` | 1. As `clerk.a`, open **After-sales**, read Clerk B's voucher `SL-DEMO-01`, enter `1` returned cup (`82000003`) + `1` outgoing travel cup (`82000004`), preview (`+2.00`), **Submit**.<br>2. As `manager.demo`, open **After-sales → Review and counter**, review and **Approve**.<br>3. As `clerk.a`, open the approved case, begin counter handover, collect **`+2.00` CNY**, and **Confirm**. | Single `+2.00` CNY additional payment posted to `clerk.a`; `SL-DEMO-01` remaining entitlement = **`1` unit / `8.00` CNY**; `82000004` Shelf `S` drops `3 → 2`. |

---

## 4. Bundled Test Assets & Packaging Notes

> **Do Not Delete or Rename:** During Maven packaging (`pom.xml`), the entire `test-cases/` directory is bundled into the executable JAR under `/store-examples/` and loaded at runtime by `ShopDemo.java` when bootstrapping a **SHOP** store. Removing or renaming any file below will break **SHOP** store initialization.

| Asset Path | Purpose & Mapped Seeded Document |
| --- | --- |
| [catalog.tsv](catalog.tsv) | Tab-separated definitions (barcode, category, EN/ZH names & units, price, opening `W`/`S` stock) for the 26 additional **SHOP** products (`00183001`–`00183026`). |
| [receiving/long-1.png](receiving/long-1.png), [receiving/long-2.png](receiving/long-2.png), [receiving/long-3.png](receiving/long-3.png) | Three delivery-slip sheets attached to 24-line receipt `RCV-DAY-6102`. |
| [receiving/packing.png](receiving/packing.png) | Original 3-pack delivery slip attached to `RCV-DAY-6103` and `RCV-DAY-6105` (also usable for `RCV-DAY-6101`). |
| [receiving/recount.png](receiving/recount.png) | Two-pack recount slip used by `clerk.a` to replace `packing.png` on `RCV-DAY-6103` (and pre-attached to `RCV-DAY-6104`). |
| [after-sales/refund-pending.png](after-sales/refund-pending.png) | Evidence photo attached to pending refund `AS-DAY-6301` (`SL-SHOP-01`). |
| [after-sales/swap-approved.png](after-sales/swap-approved.png) | Evidence photo attached to approved exchange `AS-DAY-6302` (`SL-SHOP-02`). |
| [after-sales/refund-completed.png](after-sales/refund-completed.png) | Evidence photo attached to completed refund `AS-DAY-6303` (`SL-SHOP-03`). |
| [after-sales/swap-completed.png](after-sales/swap-completed.png) | Evidence photo attached to completed exchange `AS-DAY-6304` (`SL-SHOP-04`). |
| [after-sales/refund-new.png](after-sales/refund-new.png) | Upload photo for testing a fresh refund on unused voucher `SL-SHOP-05`. |
| [after-sales/swap-new.png](after-sales/swap-new.png) | Upload photo for testing a fresh exchange on unused voucher `SL-SHOP-06`. |
