# Supermarket Management System

This Java 17 desktop application runs a single store with warehouse and shelf inventory, checkout, receiving, after-sales and authorized reversals. The Swing interface opens in English. The language selector also works before sign-in.

## Start the application

On Windows, double-click **run.cmd** in the project root. Use **run.command** on macOS or `sh run.sh` on Linux. A full JDK 17 or later is required. The first source build uses the included Maven Wrapper and downloads the declared build dependencies. The executable JAR includes Derby Embedded, its shared runtime, Jackson and the FlatLaf Swing theme.

```powershell
.\mvnw.cmd -B --no-transfer-progress verify
.\run.cmd
```

The application creates its own database at `data/p2-store`. Close the desktop window to shut Derby down normally. Reopen from the same directory to continue with the original documents and dates. To run a separate example use `run.cmd --db "D:\path\to\another-store"` with a new database path. The packaged entry is `java -jar target/supermarket-management-2.0.0-jar-with-dependencies.jar`.

## Grading accounts

| Username | Demo password | First task |
| --- | --- | --- |
| manager.demo | DemoManager26 | Open Goods receipts and approve RCV-DEMO-01 |
| clerk.a | DemoClerkA26 | Sell two packs of tissues using barcode 82000001 |
| clerk.b | DemoClerkB26 | Open the preset sale SALE-DEMO-01 in personal history |
| admin.demo | DemoAdmin26 | Inspect storewide records, correction and reversal |

The continuous grading route includes a real close and reopen between the tissue sale and the cup exchange. The preset cup sale is dated the day before database creation in Asia/Shanghai. Its eligibility window advances with the real calendar. [Grading route and starting fixtures](docs/p2/Project_PRD.md#23-three-step-grading-route-in-the-same-database)

## Verification and project history

- Windows Wrapper, JUnit and packaged-launch verification uses `powershell -File scripts/verify-p2.ps1`. Pass `-Offline` after the Wrapper and dependencies have been cached. Add `-Gui` to run the Swing routes in an interactive desktop session.
- The approved design and its SHA-256 register are in the [P2 index](docs/p2/README.md). The [development and acceptance record](docs/p2/Delivery.md) identifies the actual runs, GUI evidence and human-review status.
- The P1 console, historical JSON work and original demonstration remain available through the [P1 index](docs/p1/README.md). Its delivery commit is `ca0aa0a`.
