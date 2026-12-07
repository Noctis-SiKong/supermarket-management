# Running and verifying P2

The Windows counter revision has a local [verification report and review evidence](evidence/counter-revision/README.md). Its business rules are recorded in the [shop practice and counter handover revision](Shop_Practice_Revision.md).

## Frozen Windows candidate · 2026-12-07

The published freeze tag `p2/windows-freeze-20261207` points to evidence commit `a1c3633`. The source and test commit is `265c62bf20de80d89027ab7cb50ea3abb8b29775`. The tested Windows executable has SHA-256 `2CFA13096E326D1C9E170C7E9DCA9417A8EA2179C8D3DC21D5FD404A993A8CFA`. The reviewer requested a retest of the two previously failing GUI stages. Both passed on this executable, each in its own new Derby store.

| Stage | Observed result |
|---|---|
| Receiving desk, 104 checks | In the 1160 × 780 English window the four upload buttons shared the same top coordinate (451) and height (37). A native mouse click on **View original** opened the second selected JPEG. All 210 × 90 decoded pixels matched the input. Closing the viewer returned to the selected image awaiting save. [Four buttons](evidence/windows-freeze/upload-buttons-wide-en.png) · [Opened upload](evidence/windows-freeze/opened-upload.png) · [Stage log](evidence/windows-freeze/receipt-desk-states.log) |
| Original-image viewer, 252 checks | At 100% on the first and last images, the outward arrow key kept the same page, zoom and viewport offset in wide and narrow windows. Paging to a different image fitted it to the window. [Stage log](evidence/windows-freeze/receipt-image-layout.log) |

The first upload-stage mouse attempt timed out. The driver then brought its window to the primary display and checked the native pointer was over the enabled button before clicking. Only the receiving desk test driver was recompiled. The JAR digest and the viewer stage's compiled driver were identical across the two attempts. The archive contains the first failure, passing stage logs, screenshots, inputs and build records. Its SHA-256 is `820c2ae946698d683c54809627102eb950528cc24f9abe5ae972316da1a248ac`. [Raw evidence](evidence/windows-freeze/two-stage-evidence.zip)

The preceding candidate used executable `AED5A34C4251019E779AF0D630C8FFFB213D5EBA26F96283DBD7C5F2BF8D50B6` for its GUI and business routes. Its source passed 291 JUnit cases. Of 123 GUI stages on 93 stores, 120 exited normally, one exited with the expected fault code 43 and two failed. The receiving screenshot shows the English upload row at the first failure. Independent Derby reads found five stock movements and one CNY 8.00 payment for the workday sale. On the grading store the exchange added one CNY 2.00 payment. The two targeted retests above belong to the later frozen executable. Independent reproduction on another computer is pending. [JUnit cases](evidence/pre-freeze-windows/junit-cases.csv) · [Stage outcomes and both failure messages](evidence/pre-freeze-windows/gui-stages.csv) · [Upload row before repair](evidence/pre-freeze-windows/upload-before.png) · [Ledger extracts](evidence/pre-freeze-windows/route-ledger.txt)

The data files reproduce selected columns from the pre-freeze case and stage registers. Case names and results were checked against the archived Surefire XML, and stage outcomes against the execution records. The ledger excerpts retain the payment, movement, balance and successful commit sequence lines from the two read-only queries. The source archive has SHA-256 `8a3e8374d7f4cb81466a2c5e6c30ef397408a70292fd798eeeb319c1ea740b07`.

To repeat these two stages from the frozen checkout on a Windows desktop, open PowerShell in the repository root with a full JDK 17 on the path. The first build downloads Maven and dependencies. Each invocation below creates fresh stores. The viewer stage uses the keyboard and the receiving stage uses the mouse.

```powershell
.\mvnw.cmd -B --no-transfer-progress -DskipTests package
if ($LASTEXITCODE -ne 0) { throw 'Package or test compilation failed' }
$jar = (Get-Item 'target/supermarket-management-2.0.0-jar-with-dependencies.jar').FullName
$cp = $jar + [IO.Path]::PathSeparator + (Resolve-Path 'target/test-classes').Path
$run = Join-Path (Get-Location) ('target/freeze-' + [Guid]::NewGuid().ToString('N'))
java '-Dfile.encoding=UTF-8' -cp $cp nz.ac.aut.pdc.p2.ReceivingDeskRevisionProbe receipt-desk-states "$run/desk/store" "$run/desk/evidence"
if ($LASTEXITCODE -ne 0) { throw 'Receiving desk check failed' }
java '-Dfile.encoding=UTF-8' -cp $cp nz.ac.aut.pdc.p2.ReceiptImageLayoutProbe receipt-image-layout "$run/viewer/store" "$run/viewer/evidence"
if ($LASTEXITCODE -ne 0) { throw 'Original-image viewer check failed' }
```

## Development decisions and evidence

The four approved design documents entered Git together at `065688e`. The following excerpts translate the user's Chinese instructions into English. Each example follows one decision through the AI-assisted implementation and its recorded review. Use `git show <commit>` in a checkout to inspect the corresponding change. [Design register](README.md) · [Original implementation instruction and roles](#ai-assistance-and-actual-decisions)

| User instruction (translated excerpt) | Change made and evidence to inspect |
|---|---|
| “First get the store operations working through application services in a real file-backed Derby database, then connect the full bilingual GUI to those services.” | The transaction coordinator (`094f37e`) and Swing workspaces (`55d49f5`) implemented the agreed boundary. A later correction moved the draft-ownership check ahead of recording a financial request (`cc50394`). The JUnit case checks that clerk B cannot reserve clerk A's draft, that B's request leaves zero intent rows, and that A can still confirm. [ERD transaction design](Project_ERD.md#41-one-connection-and-one-success-receipt) · [JUnit assertions](../../src/test/java/nz/ac/aut/pdc/p2/FinancialRecoveryTest.java) · [Case results for candidate 1eaf7d2](evidence/correction-current/junit-cases.csv) |
| “You put a checkbox to the left of this. Doesn't that make it look as though I have to tick it myself?” | The reviewer raised this while comparing the same sale before and after payment. The revision (`d9a8c39`) gave the clerk one amount-specific payment action. The reviewer later compared two designs and selected the two-column checkout (`1c61410`). The captures show two packs of tissues and CNY 8.00. [PRD review task](Project_PRD.md#15-how-to-review-the-checkout-screens) · [Original feedback and screens](evidence/gui/workplace/visual-review.md) · [Alternative layout and decision](evidence/gui/workplace/oil-ui/README.md) |
| “Match the screen after the same click with the independent Derby read and the new-process record after an explicit save.” | Reopening the current receipt discarded the clerk's pending edits even though the stored receipt still looked correct. The repair (`496f75c`) rechecked the clerk, return round and version before restoring local input. On candidate `1eaf7d2`, the screen retained two units and replacement ticket B while Derby still held three units and ticket A at v3. After an explicit save, a new process retrieved two units and ticket B at v4. [Receipt contract](Shared_Boundaries_and_Interface_Spec.md#54-goods-receipt-drafts-supporting-images-submission-and-approval) · [Old and repaired screens](evidence/correction-current/input-results.md) · [Independent ledger](evidence/correction-current/correction-ledgers.csv) |

Two storage regressions have separate evidence. In P2, repeating an opening-stock or loss confirmation after a lost reply created a second document. The fixes (`195c057`, `be46616`) retained the original request and let staff retrieve it after restart. Independent Derby reads on `081dd00` found one movement in each case and final warehouse/shelf balances of 13/5 and 8/5, respectively. [Original failure and repair](evidence/stock-registration/registrations.md) · [Three observation points](evidence/stock-registration/observation-points.csv)

In the inherited P1 JSON store, Windows sometimes denied replacement of the snapshot file. The repair (`d84417d`, `597e576`) retried the same prepared file for a bounded time. On `5e37bca`, a persistent file lock left the previous snapshot byte-identical and the shelf balance at five. Once the lock was released, the same request sold three units for 8.99 exactly once. [P1 case results](evidence/snapshot-replacement/p1-results.md) · [Windows file operations](evidence/snapshot-replacement/windows-cases.log)

## Local review of the receiving preview and original-image viewer

The Windows review package uses source and test drivers from `aee829b2d227a9217cec86aed9dbc25a05d2a380` on `p2/development`. Its executable SHA-256 is `243F08D0AC6182EFA96F60E5CCFC60B36E49C9E5F4822A7BBF7D2C22B086C56B`. A clean export of that commit compiled and packaged with `.\mvnw.cmd -B --no-transfer-progress --offline -DskipTests package` on Windows with Java 17. The build exited 0. No JUnit, GUI, store routes or specialist regression runs were performed on this candidate.

Extract `PDC-P2-review-aee829b2.zip` and open `Review/Start-Review.cmd`. The launcher's `--check` mode resolved the bundled JAR and independent store and verified the digest. The same check rejected different JAR bytes in an isolated directory. The ZIP has SHA-256 `FAAE9DDFF07FCA7540C941206320346EF27E5A8F809AD55536CAB048B969C069`. All 208 packaged files were compared with the unpacked delivery. The database and input ticket files match the sealed previous review fixture byte for byte.

| Review order | Sample and expected observation |
|---|---|
| Page preview | In the same wide window, compare the first 1000 × 600 landscape original of the one-line receipt `RCV-20261207-1030` with the single original of the five-line receipt `RCV-20261207-1057`. Compare the image corners and text size, then the original-image button and saved status. On `RCV-20261207-1032`, scroll to line 24 and switch between the 1000 × 600, 200 × 120 and 600 × 1000 originals. Check card edges, aspect ratio, and control positions. |
| Independent viewer | Use the three-image receipt to page by edge arrows and keyboard. Maximize, zoom, switch to 100%, scroll to an edge and restore the whole image. Use the five-line single-image receipt to check that both arrows are hidden. Clerk A can use `RCV-20261207-1078` to check that title-bar close and Escape return to the selected line and unsaved correction. |

`Review/Review.html` contains the two-part walkthrough, sign-in details and previous screenshots. `Review/samples.txt` identifies the authorized version, dimensions and digest of each original. During review, the user accepted the other changes and reported the clipped `100%` button. The Windows freeze entry above records the subsequent fixes and test scope. [Expected business accounts](evidence/desktop-revision/routes.md)

## Windows package for the consolidated user review

The review package binds source and GUI drivers at `07ff131cbdc08d5f1dd950812136d6e5f43b024e` on `p2/development` to executable SHA-256 `C435483DED951705A7DD1AB1D781B166BE99C8E0EDF9BE2F5606FA1D3454350D`. The Windows build used JDK 17.0.8 and the Maven Wrapper with `.\mvnw.cmd -B --no-transfer-progress --offline -DskipTests package`. Production sources and test drivers compiled, packaging exited 0 and Surefire reported that test execution was skipped.

Extract `PDC-P2-review-07ff131c.zip` into a writable directory. Open `Review/Review.html` for the illustrated checklist and `Review/Start-Review.cmd` for the application. The launcher verifies the packaged JAR and opens the supplied `Review/store`. Running `Start-Review.cmd --check` prints the resolved JAR, digest and database path without opening a window. The distributed ZIP has SHA-256 `1AE59AD3E69E2CC781ACE05D30203E7F77D16BFFF0EBCD1AF8A70588D8F6AEF2`. The launcher check and a byte comparison of all 218 extracted files completed on Windows.

| Review item | Prepared sample and operation |
|---|---|
| Receiving workspace | Open pending receipts `RCV-20261207-1030` (one line, two images) and `RCV-20261207-1032` (24 lines, three images). Compare the outer top and bottom edges of both cards in the wide window. Separately inspect the bordered image preview, editing buttons, original-image action, and independent tab heights in the narrow window. |
| Original image window | Page through the long receipt by mouse and arrow keys, maximize and restore using the title bar, zoom, fit and view at 100%. Return using the title bar and Escape. Clerk A can edit returned receipt `RCV-20261207-1078` and use `tickets/delivery-beta.png` as a pending replacement. |
| Catalog browsing | The prepared database has 29 products. Count fully visible rows before and after enlarging the window. Search, open an item, and return to its selection, filter and scroll position. Eight rows at the initial wide size is the designer's comparison target. |
| Catalog column edges | In both languages and window sizes follow the left edges of barcode, name and unit, and the right edges of price, warehouse and shelf. Barcode `00993300070001` identifies Morning Coast Orchard Cooperative Apple Juice at 128.50 per carton, with 124 in the warehouse and 7 on the shelf. |

**Historical count.** An offline recount of the prior executable's unchanged archive identified 3,858 named assertions in 123 stages across 93 stores. The three interrupted image-preparation logs contributed three assertions each. The expected financial interruption exited 43. [Stage index, counting rule and reproduction](evidence/desktop-revision/README.md#counts-and-reproduction)

**Subsequent user review.** The user reviewed this package and requested the receiving preview and original-image viewer changes recorded above. The earlier package's delivery included no new JUnit, AC01–AC07, business-route or specialist regression results. [Route expectations](evidence/desktop-revision/routes.md)

## Windows desktop revision and consolidated review

The local Windows candidate uses code and tests from `5294b52bc7d1f5c9e9f74003f847fcef03d9efc6`. Its assembly SHA-256 is `7E9C1F7844A8E1FF3106C6180B4DF61DE1B77BEAD39F4945522B05299192622A`. The eight changes cover the receiving, inventory, after-sales, history, reconciliation and promotions desks. The evidence distinguishes the automated run, developer visual inspection and the pending chief-designer and consolidated user review. [Results, commands and business accounts](evidence/desktop-revision/README.md) · [Same-size screen comparisons](evidence/desktop-revision/comparison/index.html) · [Role and page walkthrough](evidence/desktop-revision/page-walkthrough.csv)

## Windows reopening of the current receipt

The Windows package from `1eaf7d26051159aefd0522f0419564fd8dacbf0a`, JAR SHA-256 `DB8E782ABDB6D8AF00AE59137A24BFE27AAF5ECA553A7870930508E1A819FBD2`, kept the clerk's unsaved two units, note and replacement image when the active receipt number was opened again. Derby still held three units and the original image until the clerk saved. The normal build passed 289/289 JUnit cases. All 111 packaged desktop stages, both business routes and the additional layout check passed. On 7 December 2026 the reviewer accepted the overall workflow for both receiving-desk tasks and recorded concerns about receipt identification and button alignment. [Human review outcomes and limits of the observations](evidence/correction-current/README.md#separate-human-reviews) · [Tested code, counts, evidence and commands](evidence/correction-current/README.md) · [Old failure and new input checks](evidence/correction-current/input-results.md) · [AC01–AC07 and recovery](evidence/correction-current/p2-results.md)

## Archived Windows receipt correction queries

The local executable at **`f3aba1601a1d52eaa67a607683387a9ad6133a08`**, JAR SHA-256 **`EF6355A6FBDE9A0D4A9794AA0056811DF639818F6E22540A5B6B99F7D05381F3`**, passed all 289 JUnit cases and 98 packaged desktop stages. Refreshing or failing to open another receipt now preserves authorized in-progress corrections. After each query the clerk still saw 2 units and an unsaved replacement while Derby held 3 units and the submitted original. Only the explicit save made the two-unit correction and replacement reopenable. Version changes, withdrawn access and temporary access-check failures were exercised in independent windows. The two subjective receiving desk reviews await separate feedback. [Report, commands and version identities](evidence/correction-edit/README.md) · [Corrections and original images](evidence/correction-edit/corrections.md) · [Seven GUI scenarios and both business routes](evidence/correction-edit/p2-results.md)

## Archived Windows receiving desk candidate

The tested local code is **`7076bb73d14a415ee2d390a6fcc645fe0651a36e`**. The Windows JAR SHA-256 is **`40E807942FB42FCE051E2ED6888A9ABE2CC33E3138C8F08FBB3B8E331675F679`**. The clean Wrapper run passed 286/286 JUnit tests with zero failures, errors or skips. The same JAR passed all 80 expected GUI stages, including AC01–AC07, the same-store grading route and both stock-registration recovery cases. The independent workday also ran in two fresh JVMs from that JAR and its original accounts were queried from a separate connection. The two revised desk tasks await separate human review. [Delivery and same-size comparisons](evidence/receiving-workspace/README.md) · [Per-scenario results](evidence/receiving-workspace/p2-results.md) · [Reviewer guide](evidence/receiving-workspace/review.md)

## Archived Windows JSON snapshot replacement candidate

The local Windows executable was built and tested at **`5e37bca921e632b609edd81561fdfc0cd1d2fd53`**. The build-A JAR SHA-256 is **`7D28DCAC3B8383B5B6CA55B45860811692B6CA900D90764F34D96FF135A17DB9`**. Launch it with `run.cmd` in the project root. Each of two independent clean Wrapper builds passed all 281 JUnit tests and packaged the application. Each ran 219 inherited P1 tests, nine new P1 tests and 53 P2 tests with zero failures, errors or skips. [Complete report and commands](evidence/snapshot-replacement/README.md) · [All individual test results](evidence/snapshot-replacement/junit-cases.csv)

Real Windows handles denied atomic replacement during receipt creation and promoted sale confirmation. Releasing the handle after the first refusal let the original confirmation complete once. Holding it through the deadline returned `FAILED / PERSISTENCE_FAILED`; after reopening on the original bytes, an explicit same-key retry posted once. Each original business method also passed 300 additional runs. [Observed holds, original keys, receipts and accounts](evidence/snapshot-replacement/p1-results.md)

Build A passed the independent workday and same-store grading routes, AC01–AC07, and the opening and loss recovery scenarios. The GUI run completed 77 stages across 52 fixture databases, with 895 named checks and 121 screenshots. The two-column checkout and wide/narrow approval layouts retain their accepted status. At that handoff, 24-line navigation and ticket preview/zoom perception awaited human review. The subsequent session on that executable informed the receiving desk revision above. [P2 results by scenario](evidence/snapshot-replacement/p2-results.md) · [Independent query results](evidence/snapshot-replacement/p2-route-ledger.log) · [Archive of both builds and the desktop evidence](evidence/snapshot-replacement/acceptance.zip)

## Archived Windows opening and loss recovery candidate

The preceding local Windows executable was built from **`081dd00f548430466228fe3c238fb670f5731b87`**, with JAR SHA-256 **`F6B6215C1C06D095FE2651537D663751192692FBE11308E1D9EEDCF29775E0F0`**. On the original form and after process restart, a lost response returned the same opening at **13/5** or the same loss at **8/5**. A successful request advanced the business commit sequence once. Both registration workflows accepted a deliberate second identical transaction after the first result was checked. [Faults, original requests, receipts and stock entries](evidence/stock-registration/registrations.md)

The same JAR passed all seven GUI scenarios, the continuous grading route and 16 registration-specific GUI stages. The complete GUI run recorded 77 stages, 52 file databases, 895 named checks and 121 screenshots. The independent workday finished at 3/1 with five stock movements and one +8.00 payment on its original sale. Each of two full Wrapper runs passed 53/53 P2 tests and 218/219 inherited P1 tests. Each stopped before packaging on a failed assertion in the P1 JSON store tests. These are reported separately from the subsequent successful assembly and GUI verification. At that handoff the user elected to retain the P1 implementation. [Historical delivery report and exact commands](evidence/stock-registration/acceptance-report.md) · [JUnit evidence](evidence/stock-registration/junit-cases.csv) · [JFR and both failures](evidence/stock-registration/p1-investigation.zip) · [Packaged acceptance evidence](evidence/stock-registration/acceptance.zip)

The A checkout and accepted wide/narrow receiving actions remain in use. At that handoff the 24-line navigation and ticket zoom/perception checks awaited independent human feedback. [Review screens and interactive fixture](evidence/stock-registration/visual-review.md)

## Archived Windows design-audit candidate

On 6 December 2026 the clean worktree at `_build/p2-audit-aa7cbcf8/project/` in the course workspace built and ran commit **`aa7cbcf8fe8d7227816f3e4aa6038996c8eabb77`** from `p2/development`. Its Windows assembly at `target/supermarket-management-2.0.0-jar-with-dependencies.jar` has SHA-256 **`E5242B0643D95AD9344A6A9AF4654900298A24F0882EC5510D9A430F4F88323C`**. The launcher and every Swing process used that assembly. Surefire ran the tests compiled from the same commit. At that handoff the assembly was copied to the development launcher. The archived clean worktree retains this original JAR. [Run identity and counts](evidence/candidate/source-and-results.txt) · [Build environment](evidence/candidate/environment.log) · [Windows launch PIDs](evidence/candidate/launches.log)

The command below was run on an interactive Windows 11 desktop using Microsoft OpenJDK 17.0.8, Maven Wrapper 3.9.11, Derby Embedded 10.16.1.1 and JUnit 4.13.2. The local dependency cache was already populated. Each GUI fixture started with a new database directory, and its restart stages reopened the original database. Omit `-Offline` to populate a new dependency cache.

```powershell
.\scripts\verify-p2.ps1 -Offline -Gui
```

| Final candidate verification | Observed result | Evidence |
| --- | --- | --- |
| JUnit | P1 219 passed, P2 46 passed. Both groups had zero failures, errors and skips. | [Cases](evidence/candidate/junit-cases.csv) · [Suites](evidence/candidate/junit-suites.csv) |
| Independent workday | Barcode 0912736458 at 4.00 moved through W/S 0/0 → 2/0 → 2/0 → 6/0 → 3/3 → 3/1. A new JVM read clerk A's SALE-W01 / SL-W01 and its single +8.00 payment. Five movements remained after refusing a transfer of four and a sale of two. | Archive `independent/workday.log` and `independent/reopen.log` |
| One-store grading | Two `run.cmd` windows opened and closed the grading store. Before each corresponding grading stage the launcher exited, then a fresh Swing driver JVM opened the packaged Desktop main on that same store. The manager approved RCV-DEMO-01 (cloth 2/0 → 6/0). Clerk A recovered from an incorrect password and sold two tissue packs for +8.00. After restart A retrieved the sale at 10/3 and a sale of four was refused. A exchanged B's SALE-DEMO-01 / SL-DEMO-01, collected +2.00, left 1 unit/8.00 on the original line and 2 travel cups on the shelf. | Archive `gui/workplace/grading/` |
| AC01 | Sale, operator, payment and refusal survived process restart. | `workplace/grading` |
| AC02 | English and Chinese saved recounts reopened across JVMs. The two independent receipt branches reached 7/0 and 6/2 respectively. Image permissions, replay and shortages passed. | `inventory/cloth`, `cloth-zh`, `no-image`, `image-*`, `shortage` |
| AC03 | The 20.00 offer beat 27.00. Discounts split 3.34/3.33/3.33. Both entry orders applied a 3.33 credit and a 6.67 refund before rejecting a further claim. | `sales/ac03-*` |
| AC04 | The crash before intent commit exited 43. Its recovery, partial rollback, lost reply, changed input and unavailable lookup branches passed. Successful settlement had one +2.00 entry. | `workplace/no-intent`, `rollback`, `lost`, `pending`, `changed` |
| AC05 | Exact-line and full-sale vouchers, independent reads, replay, failed tracing, cancellation and retained grants passed. | `sales/ac05`, `workplace/audit-cancellation` |
| AC06 | B's later warehouse issue blocked the whole receipt. Reversing the transfer released the block. Clerk authorization was refused. The authorized receipt reversal left A and B at 0/0. | `inventory/reversal` |
| AC07 | Two switches and one save preserved the typed product. Restart restored the default English UI. Stale product and promotion forms were refused and the original sale text remained available. | `workplace/language`, `offer-conflict`, `inventory/product`, `catalog-original` |

The final GUI manifest records **61 process stages, 40 independent Derby stores and 97 screenshots**. Sixty stages exited normally and the simulated pre-intent termination exited at its required code of 43. The GUI driver completed 580 named checks, including 206 in the new audit routes. Compared with audit HEAD 1c2f0e6, the test-source diff includes 88 added and 1 removed JUnit assertion sites, and 75 added and 1 removed GUI check sites. Eight additional named P2 JUnit cases ran. The evidence archive includes the Wrapper output, launcher log, GUI records, screenshots, Surefire reports and both independent-workday logs. File names in the AC table are below its `gui/` folder. [Stage-by-stage PIDs, exits and checks](evidence/candidate/gui-stages.csv) · [Candidate evidence archive](evidence/candidate/acceptance.zip)

For the last shelf unit and the last original-line entitlement, two real JDBC connections contended under both holder-commit and holder-rollback schedules. A third connection observed the Derby lock wait. The retained stores were also copied and queried to verify the winner, the losing document, their stock and money legs, entitlements and receipts. [Original fixture identifiers, SQL and readback](evidence/candidate/contention.log)

The [four-blocker and six-difference audit](evidence/candidate/audit-results.md) pairs each old observation with the candidate's GUI, service or Derby checks. The [original observations](evidence/candidate/baseline-observations.zip) retain all eight source logs byte for byte. [SHA-256 inventory](evidence/candidate/baseline-sha256.csv)

**Earlier full run.** Candidate `2fbab39a62e427dbc832b7650a0f97b09f01624a` stopped during Wrapper verification (262 JUnit cases, two failures, zero errors or skips). The failed P1 cases were `FullRuntimeTest.realTraceFailureUnknownResponseRetryCancelAndDeleteReplay` and `OriginalSaleAccessTest.failedTraceSaveReleasesNoDataAndLeavesSnapshotAndDraftUnchanged`. Each failed while retrying an intentionally failed snapshot save. Against those original compiled classes, both failing methods passed 20 consecutive repetitions each. Five further JVMs ran both complete classes successfully with diagnostic exception printing. The first failure's underlying cause remains unconfirmed. That run did not reach packaging or GUI. The following candidate included the typed history-number fix and persistent proof of a completed transfer rollback, then repeated the entire verification from a clean checkout. [Earlier run and isolated replays](evidence/candidate/earlier-attempts.zip)

**Receiving review and full rerun.** The previous candidate `74dac244bb6ede9ff629a63e6fa83148d61aa0c8`, JAR SHA-256 `54624575269958379799C0A3186544BBD016524D6BA8335C610DCECE908050B2`, passed 265 JUnit cases and its full 61-stage GUI run on 40 stores. Evidence-only commit `da5f3357f6ab5993fe2cd274b69cd23a69c95cfd` preserves those results and its 93 screenshots. The reviewer then found that the correction and approval buttons floated above their associated inputs. After the layout and regression driver changed, the candidate above repeated the full Wrapper, restart and GUI run on new stores. [Reviewer's words, measurements and review images](evidence/candidate/visual-review.md)

Two intermediate builds were also run in clean worktrees as the reviewer refined the control placement. Their manifests and measurements are under `aligned-2d523db6/` and `trailing-9782683f/` in the [earlier-run archive](evidence/candidate/earlier-attempts.zip). The final result for the image-card alignment is recorded above.

| Intermediate review layout | Code | Executable SHA-256 | JUnit | GUI stages / stores / screenshots |
| --- | --- | --- | --- | --- |
| actions aligned | `2d523db6` | `43E36CC051BF219E3D6BFBDC700138001908BEC35FD14E30287A3242FAFE04E7` | 265 passed | 61 / 40 / 97 |
| actions at the right edge | `9782683f` | `1975A7DDEC0DCBD83565D349C1C3BB38A5AFD5E233AD182A30D8AB82A8D101B8` | 265 passed | 61 / 40 / 97 |

The approved two-column checkout is the production view. [Before collecting 8.00](evidence/candidate/visual/checkout-before-payment.png) · [Completed sale](evidence/candidate/visual/checkout-completed.png)

On 6 December the reviewer accepted the wide-window action group centered beneath the delivery-image card and the narrow-window action group on the next row at the left. The review record preserves the successive layouts, the reviewer’s words and the independent technical checks for images and long receipts. Windows first launch, close and reopen were exercised. Native macOS and Linux remain untested in this delivery. The complete standalone Git clone, final ZIP, report, video and Canvas submission belong to the later course hand-in. [Receiving visual review](evidence/candidate/visual-review.md)

### Audit changes by workstream

| Workstream | Paths and scoped commits |
| --- | --- |
| Inventory | StockPage, Inventory, Transfers, Store and Startup handle multi-line stock, retained requests and proof of rollback. Loss and Reversal invalidate an effective correction after reversal. See `97b1373`, `8e1fae7`, `74dac24`, `38515f7`. |
| Sales and after-sales | AfterSalePage and AfterSale pair quality exchanges. History reports each original line's closing entitlement. Finance and RecoveryPage recognize a proven cancellation and keep contradictory evidence read-only. See `8eee7a2`, `cf96c50`, `461af73`, `d8d1b42`, `2fbab39`. |
| GUI, search and verification | Inventory, History, HistoryPage and DocumentKind preserve original product text, resolve bilingual type filters and honor the number typed into history. The two Windows verification scripts and the receipt, catalog, transfer and after-sale probes cover the reported operations from the packaged desktop. See `bf101ed`, `27092d1`, `57d897a`, `82d1c66`, `c7550c7`. |

The approved receiving layout is implemented in ReceiptPage and shares form styling with DeskForm. ReceiptReviewAlignment measures the real controls during the Chinese recount's restart stage. The aligned controls were introduced in `e40fa5a` / `2d523db`, the right-edge trial in `bd0f513` / `9782683`, and the image-card-centered, narrow-left version in `b5ccbe5` / `aa7cbcf`. The earlier-run archive also retains the counterexamples for the earlier layouts and the first centered trial’s resize and scrolling failures. [Accepted wide view](evidence/candidate/visual/receipt-review-actions-wide-zh.png) · [Accepted narrow view](evidence/candidate/visual/receipt-review-actions-narrow-zh.png)

## Entry and fixtures

Use the [root quick start and grading accounts](../../README.md). The executable main class is `nz.ac.aut.pdc.p2.Desktop`. The assembly includes the JDBC 4 driver `org.apache.derby.iapi.jdbc.AutoloadedDriver`, the Derby engine and derbyshared. The normal Windows launch invokes the JAR through `run.cmd`. No database server is required. Every verification fixture has its own Derby directory. A restarted fixture reuses its original path.

The fixed **English | 中文** selector appears at the top right of sign-in and every workspace. A new process opens in English. Signing out retains the selected language. The catalogue supplies both names and packaging units for the grading products. Product editors can enter translations and keep the original staff wording. Sale and replacement lines retain their descriptions at confirmation. Opening an existing P2 store upgrades its schema in place and preserves historical numbers, dates, amounts and commit order.

## Requirements and implementation evidence

The initial worktree was clean on `p2/development` at `065688e5b1b7e5f85c90fc80df305d7869db2a71`. The four in-tree English documents match the SHA-256 values in the [freeze register](README.md). P1 on main is `ca0aa0a`. The P1 Wrapper run under Microsoft JDK 17.0.8, Apache Maven 3.9.11 and Windows 11 completed 219 JUnit tests with zero failures, errors or skips. Its preserved Windows output has SHA-256 `5440aebe5a23b52b56e94654c9d2f817068be741210e2b631d6fe5a202b3ae10`. [Baseline run](evidence/p1-wrapper-baseline.log)

| Boundary | Implementation and observation |
| --- | --- |
| Swing views and controllers | Desktop and the task pages bind the session and editing state to Swing controls. Controllers call services through the opaque session. The bilingual switch redraws the same form. GUI routes exercise actual enabled controls and inspect both their visible output and Derby facts. |
| DAO and business transactions | Sql, InventoryDao and SalesDao perform targeted JDBC reads and writes on the caller's connection. Store prepares a durable input then takes the singleton Derby write lock for revalidation, effect rows and the result. Removing a partial business write retains the previously committed intent. |
| P1 pricing and entitlements | Sales uses Pricing for selection and proportional allocation. The P2 extension uses arbitrary-precision arithmetic for large totals. AfterSale applies QuotaCalculator by original line, processing exchange allocations before refunds. |
| P1 access and reversal rules | OriginalSaleAccess and EffectiveDependencies operate on P1 WorkingCopy structures. AfterSale preserves the separately committed trace and fresh disclosure check on Derby. Reversal matches original stock, money and entitlement pairs by their stable keys before excluding dependencies. |
| Opening and recovery | Startup and DemoData validate the seed stages, preserve the original Shanghai sale date and publish the closed database by same-volume rename. A recovered transaction checks the actual operator, stable target, request, return receipt and original effects. Signed-in staff explicitly confirm any eligible reposting. |

The [frozen interface mapping](Shared_Boundaries_and_Interface_Spec.md#82-course-constraints-and-evidence-by-interface) defines five read groups with five distinct interfaces and six method references. The sixth reference revisits the source through History.detail.

| Check | Read method(s) in this code | Independent business write |
| --- | --- | --- |
| Personal sale and actual payment | History.detail | Receipt.submit records the submitted receipt and its exact lines without changing stock. |
| Submitted receipt, image version and original bytes | Receipt.readImage | Receipt.approve posts the reviewed quantity to the warehouse exactly once. |
| Effective per-line quantity and money | AfterSale.preview | Inventory.confirmTransfer posts the warehouse and shelf legs under a single ordinal. |
| Outcome of the original financial request | Finance.reconcile | Sales.confirm posts the shelf issue and payment for the sale. |
| Blocking transfer and source document | Reversal.preview and History.detail | AfterSale.confirm posts redemptions, replacement stock, disposition and the net payment together. |
| Whole-document reversal | — | Reversal.confirm posts reverse references for every affected line or refuses the whole document. |

### Development by workstream

| Workstream | Main implementation and scoped local commits | Verification entry |
| --- | --- | --- |
| Shared storage and startup | [Store](../../src/main/java/nz/ac/aut/pdc/p2/Store.java), [Startup](../../src/main/java/nz/ac/aut/pdc/p2/Startup.java), [Finance](../../src/main/java/nz/ac/aut/pdc/p2/Finance.java), [SchemaV2](../../src/main/java/nz/ac/aut/pdc/p2/SchemaV2.java). Bootstrap and transactions `094f37e`, restart and workday tests `31cede1`, reconciliation `9bd2ef8`, startup recovery `10ecb37`, bilingual upgrade and readable legacy numbers `9146568`. | [Wrapper, launch and restart](../../scripts/verify-p2.ps1) |
| Inventory | [Inventory](../../src/main/java/nz/ac/aut/pdc/p2/Inventory.java), [Receipt](../../src/main/java/nz/ac/aut/pdc/p2/Receipt.java), [Reversal](../../src/main/java/nz/ac/aut/pdc/p2/Reversal.java), [ReceiptPage](../../src/main/java/nz/ac/aut/pdc/p2/ReceiptPage.java) with InventoryDao, InventorySchema, Loss and InventoryPanel. Receipt rounds and originals `00d53c1`, workflow `e3688b1`, grants `fefb250`, translations `f4e3d57`, responsive reviewing `4824f88`, narrow view `9cd2118`. | [Inventory GUI probe](../../src/test/java/nz/ac/aut/pdc/p2/InventoryGuiProbe.java), [database assertions](../../src/test/java/nz/ac/aut/pdc/p2/InventoryWorkflowTest.java) |
| Sales and after-sales | [Sales](../../src/main/java/nz/ac/aut/pdc/p2/Sales.java), [AfterSale](../../src/main/java/nz/ac/aut/pdc/p2/AfterSale.java), [SalesDao](../../src/main/java/nz/ac/aut/pdc/p2/SalesDao.java), [SalesLedger](../../src/main/java/nz/ac/aut/pdc/p2/SalesLedger.java), promotion and payment pages. Original transactions `8c44c4b`, receipt-era reconciliation `8f787ac`, last-unit contention `5dab3de`, bilingual price snapshots `68ccf54`, list and detail layout `ffa8231`. | [Sales routes](../../src/test/java/nz/ac/aut/pdc/p2/GuiSalesRoutes.java), [crash and contention tests](../../src/test/java/nz/ac/aut/pdc/p2/SalesDatabaseTest.java) |
| GUI and integration | [Desktop](../../src/main/java/nz/ac/aut/pdc/p2/Desktop.java), [CheckoutPage](../../src/main/java/nz/ac/aut/pdc/p2/CheckoutPage.java), [AfterSalePage](../../src/main/java/nz/ac/aut/pdc/p2/AfterSalePage.java), [history](../../src/main/java/nz/ac/aut/pdc/p2/HistoryPage.java) with shared form controls and theme. Initial workspaces `55d49f5`, readable receipts and selector `d9a8c39`, shared theme `fd4a470`, two-column checkout `322edc4`, narrow header `ddcd171`, visible settlement lines `a803796`, safe quotation failure display `bd81d11`. | [GUI launcher](../../scripts/verify-p2-gui.ps1), [workday and fault routes](../../src/test/java/nz/ac/aut/pdc/p2/GuiWorkdayRoutes.java) |

## Business routes and scenario evidence

### Historical Windows receiving revision

The receiving revision was exported at `cd12a61bc019ff3014c9814479f2f14d625b05f0` and built with the Wrapper in a clean directory. The executable SHA-256 is `B13496AA9B4B4D395F896C4A31352EE60454CE5C18BF3BF5A7ED6F15490F36A7`. All **257 JUnit tests** passed, comprising 38 P2 and 219 P1 tests. Two instances of the Windows launcher opened and closed the same new Derby store in sequence, with Java PIDs 95804 and 98348. [Wrapper output](evidence/verified/receiving/wrapper.log) · [JUnit suites](evidence/verified/receiving/junit-results.csv) · [Executable and launch record](evidence/verified/receiving/launcher.log)

All 19 inventory GUI stages passed on 13 independent Derby stores. Two further JVMs saved and reopened the Chinese recount on a fourteenth store. The follow-up exercises the English clerk’s saved recount, navigation of a 24-product receipt, and a fixed preview of landscape and portrait originals on short and long deliveries. The earlier seven-scenario evidence is identified by its own revision below. Run the current Windows checks in PowerShell, adding `-Offline` to reuse a populated dependency cache. [Inventory stages](evidence/verified/receiving/inventory-stages.log) · [Chinese restart](evidence/gui/inventory/cloth/zh/cloth-zh-review.log)

```powershell
.\scripts\verify-p2.ps1
.\scripts\verify-p2-gui.ps1 -Suite Inventory -SkipBuild
```

For this historical run, both retained database paths are relative to its archived **project root** at `_build/p2-receiving-cd12a61b/project/` in the course workspace. The incomplete Derby database is `target/p2-runs/missing-table-77084850554085775/store`. The unrecognized database is `target/p2-runs/unrecognized-5075951002025479642/store`. Lines 97–98 of the archived Wrapper output identify the actual run. A fresh checkout creates its own fixture directories on verification. [Archived Wrapper output](evidence/verified/receiving/wrapper.log) · [Receiving review and pictures](evidence/gui/inventory/README.md#long-deliveries-and-supporting-images)

### Full seven-scenario Windows run

The initial seven-scenario delivery was exported at `bd81d11d5d756e5031d9eb4b0cb4a142788c94b7` into a new directory with no compiled classes, packaged JAR or Derby store. The export used the committed source and build files. This run reused the Maven dependency cache on D:. With a cold cache, omit `-Offline` on the initial build.

```powershell
.\mvnw.cmd -B --no-transfer-progress verify
.\run.cmd
# Repeat the Wrapper, two launches and the GUI routes in new fixtures.
.\scripts\verify-p2.ps1 -Gui
```

Microsoft OpenJDK 17.0.8, Maven Wrapper 3.9.11 and Derby Embedded 10.16.1.1 ran on Windows. The Wrapper passed **255 JUnit 4 tests**. The suite includes **36 P2 tests** and **219 inherited P1 tests**, with zero failures, errors or skips. Windows launched the executable twice on the same new Derby path, with PIDs **81976** and **72648**. The tested executable SHA-256 was `73DFE8101699D7471C88CF7523370F2563A2549B69D157851CA3C55988945922`. The packaged theme is FlatLaf 3.7.2. The macOS and Linux launcher paths have not been exercised on those platforms. [JUnit results by suite](evidence/verified/junit-results.csv) · [Windows launch record](evidence/verified/launcher.log) · [source, versions and commits](evidence/verified/source-and-versions.txt).

The retained raw verification directory is `_build/p2-verified-bd81d11d/project/target`, alongside the development worktree under `Project_1`. The abnormal stores deliberately preserved by the test are `p2-runs/missing-table-3852620033854722553/store` and `p2-runs/unrecognized-2303793293558308976/store` below that directory. The clean-run archive contains the GUI stage logs, screenshots, JUnit text reports, P2 XML test cases and Wrapper output. The portable XML omits host JVM properties. The original Surefire XML remains in `target/surefire-reports` of the clean export.

All **38 GUI process stages on 24 independent file-store fixtures** returned their expected process outcomes. The before-intent crash deliberately exited at code 43. The archive has 57 screenshots. The logs retain the operator, database, target number, line, request key, visible result and corresponding Derby observations for each case. The artifact was copied byte-for-byte to the development worktree's usual executable location after verification. [All stage outcomes](evidence/verified/gui-stages.log) · [underlying evidence archive](evidence/verified/acceptance.zip).

The nine planned JUnit groups are covered by StoreJourneyTest (startup, restart and shortage), InventoryWorkflowTest (correction and replay, multi-product reversal), and SalesDatabaseTest (offer allocation, both redemption entry orders, partial rollback, lost response and changed content, voucher audit and cancellation, two-connection contention). FinancialRecoveryTest extends request and target protection. VoucherIsolationTest races disclosure against cancellation. SalesLanguageTest and SchemaUpgradeTest cover immutable bilingual descriptions and reopening older stores. For contention the tests waited for a real JDBC lock waiter, then committed or rolled back the holder in separate fixtures for both the last shelf unit and the last original entitlement.

**Independent product.** Barcode `0912736458` sold for 4.00 per box with no applicable promotion. Creation, warehouse opening, receipt submission, approval, transfer and sale produced W/S balances of **0/0 → 2/0 → 2/0 → 6/0 → 3/3 → 3/1**. The five stock rows comprised one opening, one approved receipt, both transfer legs and one shelf sale. A second JVM read clerk A's `SALE-W01`, line `SL-W01` and one +8.00 settlement. Neither the attempted transfer of four nor the attempted sale of two added stock or money. [Application-service and JDBC output](evidence/verified/independent-route.log).

**One-store grading route.** The manager approved the four units in `RCV-DEMO-01`, raising cotton cloth from 2/0 to 6/0. After retrying an incorrect password, clerk A sold two tissue packs for 8.00. A new process opened the same store, retrieved the original sale by A and found tissue at 10/3. Four packs were refused. A then used B's original `SALE-DEMO-01 / SL-DEMO-01` for a travel cup. One exchange collected +2.00, left one original unit with 8.00 available and two travel cups on the shelf. The surrendered item's disposition was recorded. The final clean GUI log identifies each new receipt, original line, operator and request key. [Clean-run records and pictures](evidence/verified/acceptance.zip).

| Scenario | Observed result | Detailed evidence |
| --- | --- | --- |
| AC01 | Wrong password allowed retry. `SALE-001005` had one +8.00 collection under `b4797d16-3cf0-42cf-a8cf-84957eef1a33` and one shelf movement of −2. Both survived restart. The following shortage left the balances unchanged. | Clean archive `gui/workplace/grading` |
| AC02 | In separate 5/0 stores, 3/A became 2/B after a saved recount and unsaved cancellation, ending at 7/0 even on replay. An explanation-only correction kept three units, became 8/0 on approval and 6/2 on transfer. Authorization, the actual bytes and image-intent recovery were checked separately. | [Receiving and original image evidence](evidence/gui/inventory/README.md) |
| AC03 | The lower price was 20.00 against 27.00. Stable rows received discounts of 3.34, 3.33 and 3.33. Both entry orders spent 3.33 on exchange credit and refunded 6.67. Both quotas became zero and a further claim was refused. | [Sales and entitlement evidence](evidence/gui/sales/README.md) |
| AC04 | Separate stores exercised exit before intent commit, partial write rollback, committed result with response lost and a failed reconciliation read. Unknown outcomes limited the clerk to lookup. Reposting or recovering a successful result yielded exactly one +2.00 and one shelf issue. Changing content required a linked successor. The continuous grading run's exchange was `AS-001010`, key `d6decc48-11c7-490b-9322-68b313ca0e7a`. | Clean archive `gui/workplace/no-intent`, `rollback`, `lost`, `pending`, `changed` |
| AC05 | A line voucher returned just that line, a sale voucher returned all three. Each independent read had an audit event, replay reused its event, failed tracing disclosed no fields, and cancellation preserved a traced draft. | [Voucher and new-process verification](evidence/gui/sales/README.md) |
| AC06 | A later B/W−2 blocked the entire receipt after restart. Reversing the transfer released the block. Clerk authorization was refused. The authorized receipt reversal left both products at 0/0 with paired references. | [Reversals and read-only discrepancy investigation](evidence/gui/inventory/README.md) |
| AC07 | Two switches retained input, session and verbatim staff text. One save changed the ordinal once. Sign-out retained Chinese and a new process started in English. Stale product and promotion forms were refused as a whole. Reopening returned the version needed to save and preserved the historical sale facts. | Clean archive `gui/workplace/language`, `offer-conflict`, `gui/inventory/product`, and [sales snapshot evidence](evidence/gui/sales/README.md) |

## Evidence for subsequent course delivery

### Human visual review

The reviewer inspected the [original checkout preview](evidence/gui/workplace/visual-review/first-preview.png) and [original completion](evidence/gui/workplace/visual-review/first-completion.png). The checkbox implied another manual step, the search and add controls appeared misaligned, the completed sale showed an unreadable internal identifier, and an English view contained Chinese merchandise. The reviewer also found that showing only the other language in the upper-right corner made the two layouts inconsistent.

The first revision introduced one amount-specific payment action, aligned search controls, bilingual product descriptions and short receipt numbers that resolve to the original records. Both language names stay at fixed positions. Asked about the earlier difficulties, the reviewer reported none and said the visual style felt twenty years old. [Reviewer's original wording and before/after evidence](evidence/gui/workplace/visual-review.md).

The next revision uses the same Swing services with a FlatLaf light theme. Checkout places the basket beside the payment summary. After posting, the same summary groups the completed state, amount received and retrievable sale number. At narrow widths the groups stack. Sign-in and all workspaces share the same language selector and focus treatment. [Modern checkout preview](evidence/gui/workplace/visual-review/modern/checkout-before-payment.png) · [same completed transaction](evidence/gui/workplace/visual-review/modern/checkout-completed.png) · [English product and amount](evidence/gui/workplace/visual-review/modern/checkout-before-payment-en.png).

The user accepted the two-column version and asked for a separate design trial with a file-level change record. Local tag `p2/ui-reviewed-two-column` identifies the reviewed design at `a33b256fbb7a5e2e37c96e1e45ce019363c30507`. The accepted preview has SHA-256 `BFE14ED04591B9189BFF09A2E72CF6C6F435BACAE9059B3C98E3FCD3303E9A6F`. Its completed receipt has SHA-256 `66B37FEFE4A216AB483C3A3917C5E724CA68CFF6826F3B7B9DCD82E996B9205D`. The production entry opens the accepted design. The trial has its own executable and Derby location. The reviewer's free response confirmed the earlier reading and selection difficulties were resolved. They did not dictate the three numerical answers individually.

After comparing both applications, the user chose **A, the two-column checkout** on 6 December 2026. The alternative used the local Oil UI skill and the public Frontend Design guidance to explore a single high-contrast customer amount display. Its editable source difference is confined to CheckoutPage in the isolated trial. The production tree keeps the subsequent handling of quotation errors and readable after-sales previews. [File-level trial record](evidence/gui/workplace/oil-ui/README.md) · [offline comparison](evidence/gui/workplace/oil-ui/style-explorer.html) · [single-file difference](evidence/gui/workplace/oil-ui/checkout.patch).

For receiving, the reviewer requested Chinese pictures because English would affect their judgement. The Chinese review fixture used a Chinese delivery note from the point of entry. The original image in Derby was kept intact. At the pending state of the same receipt `RCV-001006`, the store showed the submitted line `RL-001007`, two cleaning cloths, warehouse five and shelf zero. Switching languages and opening the two narrow tabs left the selected line, saved image and successful commit counter unchanged. [Chinese wide document](evidence/gui/inventory/cloth/zh/receipt-wide-zh.png) · [narrow delivery lines](evidence/gui/inventory/cloth/zh/receipt-narrow-lines-zh.png) · [narrow original image](evidence/gui/inventory/cloth/zh/receipt-narrow-image-zh.png). The earlier implementation review found horizontal clipping. Contextual controls and wrapping were revised and retested. The Chinese set has been presented for human review.

### AI assistance and actual decisions

The initiating request asked the coding session to “先让门店业务通过应用服务在真实文件型 Derby 库上运行，再把完整双语 GUI 接到这些服务”. The later instruction “不要重新开始，也不要重复已完成的步骤” led to checking branch, HEAD, file hashes, prior commands and existing test reports before resuming the same worktree. The supplied full prompt attachment had SHA-256 `b63012f8a99c1d3ce3d0c44b82cfd06a3b778407fa800ec914614c0e6581fed5`.

The assistant implemented and exercised the storage, inventory, sales and Swing work. Revisions prompted by execution included naming the columns in the Derby recovery scan and checking draft ownership before reserving a financial request. The user froze the design, directed the continuation from the existing worktree and reviewed the cashier and language interfaces. The visual-review record connects that feedback to actual changes and screenshots. Student-specific contribution statements and individual reflections require the participants’ own accounts.

For the final course package, use the real Canvas group number, student numbers and deadline, a standalone clone with its full Git history, the report and the demonstration video. The linked development worktree uses a `.git` pointer. The existing V11 movie demonstrates P1. [P2 scope and delivery requirements](Project_Spec.md#1-course-constraints)
