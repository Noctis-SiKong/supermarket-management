# Supermarket Management System

This Java 17 desktop application runs a single store with warehouse and shelf inventory, checkout, receiving, after-sales and authorized reversals. The Swing interface opens in English. The language selector also works before sign-in.

## Start the local development version on Windows

Use a full JDK 17 or later. From the project directory, choose the store you want. Each launcher prints the actual executable, SHA-256 and database directory. The window title identifies the store and the database label on the login form shows its full path on hover.

| Entry | Default database | First launch |
| --- | --- | --- |
| `run-demo.cmd` | `data/p2-shop` | 30 products, receipt queues, return applications, payments, activities and unused customer vouchers for hands-on practice |
| `run-grading.cmd` | `data/p2-grading` | Four grading products and the independent original cup sale |
| `run.cmd --db "path-to-existing-store"` | Exact directory supplied | Reopens the original data, including stores created before this revision. The original no-argument entry still uses `data/p2-store` |

Use an unused directory with `run-demo.cmd --db ".\data\another-shop"` to start a fresh practice copy. Use the same directory to continue after closing. Source builds use `.\mvnw.cmd -B --no-transfer-progress -DskipTests package`. The executable is `target/supermarket-management-2.0.0-jar-with-dependencies.jar`. The current development workflow and test status are documented separately from the December freeze. [Practice accounts, vouchers and upload materials](test-cases/README.md) · [Post-freeze business changes](docs/p2/Shop_Practice_Revision.md)

For the revised grading exchange, clerk A reads B's voucher `SL-DEMO-01`, enters one returned cup and one travel cup, then submits the application. Sign in as the manager to review and approve it. Sign back in as A to begin the handover, collect 2.00 and confirm the exchange. The earlier cloth approval and tissue sale use the same four-product grading database.

## Start the frozen Windows version

P2 development is on `p2/development`. To reproduce the Windows version frozen on 7 December 2026, clone the repository using GitHub's **Code** menu, then open PowerShell in the clone. The tag below identifies freeze record `a1c3633`.

Use the `p2/development` branch to read the development records published after the freeze.

```powershell
git fetch origin --tags
git switch --detach p2/windows-freeze-20261207
.\run.cmd
```

A full JDK 17 or later is required. On the first launch in a fresh clone, the Maven Wrapper downloads the build dependencies and builds the executable JAR. The JAR includes Derby Embedded, Jackson and the FlatLaf Swing theme. For subsequent launches, double-click **run.cmd**. The repository also includes **run.command** for macOS and `sh run.sh` for Linux. Native desktop verification on those platforms is pending.

The first launch creates a demonstration database at `data/p2-store`. Close the window normally and reopen from the same directory to continue with the original documents, stock and payments. For a fresh example, run `.\run.cmd --db ".\data\another-store"` with an unused path. The packaged entry is `java -jar target/supermarket-management-2.0.0-jar-with-dependencies.jar`.

## Grading accounts

| Username | Demo password | Role and first task |
| --- | --- | --- |
| manager.demo | DemoManager26 | Manager. In **Inventory → Goods receipts**, open the pending delivery of four pieces of Qinghe cotton cloth and approve it. |
| clerk.a | DemoClerkA26 | Clerk A. In **Checkout**, sell two packs of Qinghe tissues using barcode `82000001`. |
| clerk.b | DemoClerkB26 | Clerk B. In personal history, find the seeded sale of two Qingwan drinking cups for CNY 16.00. |
| admin.demo | DemoAdmin26 | Administrator. Inspect storewide documents, loss corrections and authorized reversals. |

For the continuous grading route, use one database. After the manager approves the cloth, Clerk A sells the tissues, notes the sale number, closes the application and reopens it to find the CNY 8.00 payment in personal history. Still signed in as A, use the customer's voucher for Clerk B's cup sale (`SALE-DEMO-01`) to exchange one drinking cup for a travel cup. The additional payment is CNY 2.00. The seeded cup sale is dated the day before database creation in Asia/Shanghai, and its eligibility follows the real calendar. [Step-by-step grading route and starting stock](docs/p2/Project_PRD.md#23-three-step-grading-route-in-the-same-database)

## Verification and project history

- **Repeat the freeze checks.** The freeze record gives the Windows commands for the receiving desk and original-image viewer, the tested JAR digest and the two passing stage logs. It identifies the earlier executable used for the full JUnit and business-route runs. [Freeze record and reproduction steps](docs/p2/Delivery.md)
- **Run the broader suite.** From the repository root in PowerShell on Windows, run `.\scripts\verify-p2.ps1` to build, run JUnit and exercise a packaged close and reopen. Add `-Gui` to run the Swing acceptance routes in an interactive desktop session. Pass `-Offline` once the Wrapper and dependencies are cached.
- **Review the design and development evidence.** The P2 index registers the four approved English design documents and their SHA-256 values. The delivery record connects human review to the implementation commits and observed results. [Design index](docs/p2/README.md) · [Development decisions and evidence](docs/p2/Delivery.md#development-decisions-and-evidence)
- The P1 console, historical JSON work and original demonstration remain available through the [P1 index](docs/p1/README.md). Its delivery commit is `ca0aa0a`.
