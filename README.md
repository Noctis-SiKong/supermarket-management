# Supermarket Management System (P2)

A single-store desktop management application built for the PDC course project. It combines warehouse and shelf inventory control, counter checkout with dynamic promotions, versioned after-sales returns and exchanges, authorized reversals, and crash-safe financial recovery on top of an embedded relational ledger.

## Technology Stack

- **Runtime & Build:** Java 17+, Maven Wrapper (`mvnw.cmd` / `mvnw`), fat JAR packaging (`target/supermarket-management-2.0.0-jar-with-dependencies.jar`)
- **Desktop UI:** Java Swing with FlatLaf (`FlatLightLaf`) and live English / Chinese switching (including before sign-in)
- **Persistence:** Apache Derby Embedded (single-store ACID transactions, serializable ledger commits, and crash recovery) and Jackson JSON snapshots
- **Domain Foundation:** Inherits the P1 core pricing, promotion precedence, cent-level allocation, and inventory dependency rules ([P1 index](docs/p1/README.md), commit `ca0aa0a`)

## Project Directory Structure

```text
Project/
├── pom.xml                   # Maven configuration, dependencies (Derby, Jackson, FlatLaf), and fat-JAR build
├── mvnw / mvnw.cmd           # Maven Wrapper scripts for reproducible builds
├── run.cmd                   # Windows launcher (prints JAR SHA-256, DB path, and store purpose)
├── run.command / run.sh      # macOS and Linux launcher scripts (native desktop verification pending)
├── README.md                 # Repository overview, quick start, and documentation index (this file)
├── FEATURES.md               # Detailed English functional specification and role permission matrix
├── src/
│   ├── main/                 # Java 17 domain, service, Derby persistence, and Swing UI source code
│   └── test/                 # JUnit 4 test suites and automated Swing GUI verification drivers
├── test-cases/               # Technical test manual (README.md), 26-item catalog.tsv, and sample PNG images
├── data/                     # Local Derby Embedded store directories (e.g., p2-shop, p2-grading)
├── docs/
│   ├── p1/                   # Inherited P1 console baseline, logs, and interface contracts
│   └── p2/                   # Approved English design specs (Spec, PRD, ERD, Shared Boundaries) & Delivery.md
└── scripts/                  # PowerShell and Python verification helpers (verify-p2.ps1, etc.)
```

## Core Features Overview

For full workflow details, business rules, and the complete role permission matrix, see **[FEATURES.md](FEATURES.md)**.

| Workspace | Primary Capabilities | Visible To |
| --- | --- | --- |
| **Checkout** | Real-time search (EN/ZH, barcode, pinyin, initials), live basket preview, automatic best-offer promotion selection | Clerk, Manager |
| **After-sales** | Traced voucher lookup, versioned return/exchange submission with photos, manager review, counter handover & entitlement tracking | Clerk, Manager, Admin |
| **Inventory** | Goods receipts (multi-image & correction roundtrip), shelf transfer/opening stock, product & category catalog, stock loss/disposition, whole-document reversal | Clerk (receipts/transfer), Manager, Admin |
| **Promotions** | Time-bounded percent/fixed offers with explicit barcode, category, or whole-store dynamic scopes | Manager, Admin |
| **History** | Personal or storewide document audit trail and product stock movements (latest 50 rows by default or exact-barcode trace) | Clerk (personal docs), Manager, Admin |
| **Check payments** | Personal payment/refund history lookup and interrupted financial-operation reconciliation (duplicate-posting guard) | Clerk, Manager, Admin |

**Role Summary:** **Clerk** operates checkout, counter after-sales submission/handover, shelf transfers, and returned receipt corrections. **Manager** additionally approves goods receipts and after-sales applications, registers opening stock/loss, manages products/categories/promotions, and views storewide history and movements. **Administrator** oversees storewide documents, product/category configuration, promotions, loss registration corrections, and authorized whole-document reversals without operating the checkout counter.

## Start the Local Development Version on Windows

Double-click [run.cmd](run.cmd) to open the 30-product shop practice store. A full JDK 17 or later is required. For grading or an isolated database, run the same launcher from PowerShell in `Project/`. It prints the executable path, SHA-256 digest, and database directory (also shown on hover over the login form's database label).

| Entry Command | Default Database | Initial Profile |
| --- | --- | --- |
| `.\run.cmd` | `data/p2-shop` | **SHOP** — 30 products, 6 receipt queues, 4 after-sales states + 2 unused vouchers, 3 promotions, and manager sample sale |
| `.\run.cmd --grading` | `data/p2-grading` | **GRADING** — 4 grading products, pending cloth receipt (`RCV-DEMO-01`), and historical cup sale (`SALE-DEMO-01`) |
| `.\run.cmd --db "path-to-store"` | Exact directory supplied | Reopens an existing store with its saved data (e.g., `.\run.cmd --db ".\data\p2-store"`) |
| `.\run.cmd --demo --db ".\data\test-run-1"` | New isolated directory | Creates a clean **SHOP** practice copy without touching `data/p2-shop` |

Source builds use:

```powershell
.\mvnw.cmd -B --no-transfer-progress -DskipTests package
```

The packaged executable is `target/supermarket-management-2.0.0-jar-with-dependencies.jar`.

## Built-in Seeded Test Accounts

The system ships with five built-in seeded test accounts (`clerk.trial` is seeded in the **SHOP** profile; the other four exist in both **SHOP** and **GRADING**):

| Username | Password | Role | Quick Starting Point |
| --- | --- | --- | --- |
| `manager.demo` | `DemoManager26` | Manager | Goods receipt approval, after-sales review, **Check payments** (`3.00`), **History → Product movements** |
| `clerk.a` | `DemoClerkA26` | Clerk | Checkout, **After-sales** (`SL-SHOP-05`/`06` or `SL-DEMO-01`), **My corrections**, personal payments |
| `clerk.b` | `DemoClerkB26` | Clerk | Personal payments including historical cup sale `SALE-DEMO-01` (`16.00`) |
| `clerk.trial` | `DemoTrial26` | Clerk | Initially empty personal payments in **SHOP** (boundary-guard testing) |
| `admin.demo` | `DemoAdmin26` | Administrator | Storewide history, product/category configuration, loss correction, authorized reversals |

For the complete technical test manual—including step-by-step checklists, barcodes, voucher IDs, and sample images—see **[test-cases/README.md](test-cases/README.md)**.

## Start the Frozen Windows Version

P2 development continues on `p2/development`. To reproduce the Windows freeze from 7 December 2026 (freeze record `a1c3633`), run in PowerShell:

```powershell
git fetch origin --tags
git switch --detach p2/windows-freeze-20261207
.\run.cmd
```

On first launch in a fresh clone, the Maven Wrapper downloads dependencies and builds the fat JAR. In the frozen checkout, the default database is `data/p2-store`; pass `.\run.cmd --db ".\data\another-store"` for a clean copy, or run `java -jar target/supermarket-management-2.0.0-jar-with-dependencies.jar`.

## Verification and Documentation Index

- **[FEATURES.md](FEATURES.md)** — Detailed module-by-module functional specification, role permission matrix, and SHOP vs. GRADING comparison.
- **[test-cases/README.md](test-cases/README.md)** — Technical QA checklist covering all 6 workspaces, grading route, seeded vouchers, and bundled test assets.
- **[docs/p2/README.md](docs/p2/README.md)** — Official P2 design index (Spec v1.1, PRD v1.1, ERD v1.0, Shared Boundaries v1.0 and SHA-256 digests).
- **[docs/p2/Shop_Practice_Revision.md](docs/p2/Shop_Practice_Revision.md)** — Post-freeze business and schema changes (schemas 5–6).
- **[docs/p2/Delivery.md](docs/p2/Delivery.md)** — Verification status, independent Windows audit results, freeze evidence, and reproduction commands.
- **[docs/p2/Project_PRD.md](docs/p2/Project_PRD.md#23-three-step-grading-route-in-the-same-database)** — Continuous three-step grading route and starting balances.
- **Automated Verification Suite:** Run `.\scripts\verify-p2.ps1` in PowerShell to build, run JUnit, and exercise a packaged close/reopen cycle (add `-Gui` for interactive Swing routes; add `-Offline` when dependencies are cached).
