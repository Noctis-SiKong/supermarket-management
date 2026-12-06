# Opening stock and new loss recovery on Windows

The tested code and test drivers are local commit `081dd00f548430466228fe3c238fb670f5731b87` on `p2/development`. The original Windows candidate was `aa7cbcf8fe8d7227816f3e4aa6038996c8eabb77`, with evidence archived at `3060af86068ce9605a7e43b1293b07c1c45de9cc`. Its JAR had SHA-256 `E5242B0643D95AD9344A6A9AF4654900298A24F0882EC5510D9A430F4F88323C`. The reproducible identities of the present clean build, GUI stages and files appear in the [run manifest](source-and-results.txt) and [Windows environment](environment.log).

## Operator workflow and transaction boundary

Both original confirmation handlers reserved another document number and generated a new request key when clicked again. A Derby commit could finish before control returned to the part of the handler that cleared the preview. The second click therefore submitted the unchanged form as another receipt.

The first explicit confirmation now retains the operator's input, target and request key together. The source line for new entries derives from that key. While sending, the page displays and locks the original entry. After a lost reply or an unavailable lookup, the original button checks that entry. After restart the original operator can use the recent-entry control without typing a number. The lookup checks the intent, original event, receipt, line, movement and balances at the original commit ordinal. It also checks the loss record and actual destination for a loss. A receipt with contradictory evidence remains pending.

A completed rollback records proof against the original request after Derby has rolled back. Once the operator checks the result, the retry button can submit that same input, target and key. The service checks current permissions and stock again. After a posted result, **New opening entry** or **New loss**, followed by preview and confirmation, creates a separate operation even when every input matches. The GUI shows staff-readable line numbers. Internal request keys and source-line identities appear in the audit evidence.

| Local implementation commit | Scope |
| --- | --- |
| `0244f72` | Verify effective disposition, reversal of the original loss and subsequent refusal of a stale correction. |
| `195c057` | Reconcile the two stock registrations, retain their identity, prove rollback, check role and original input, and exercise competing requests. |
| `be46616` | Bind the opening and loss forms to the original action and expose operator-specific recovery after restart. |
| `081dd00` | Drive both real GUI entries, capture injected faults and query each independent Derby fixture through a separate JDBC connection. |

## Reproduce the candidate

Two clean Windows worktrees ran the full Wrapper command below. Both stopped at one inherited P1 JUnit failure before packaging. All P2 cases passed in each. To complete desktop validation on the second worktree, the Wrapper then packaged that exact revision with the already compiled test classes and the launcher verified that JAR separately against fresh databases. The first command's failures are included in the result totals and evidence.

```powershell
.\scripts\verify-p2.ps1 -Offline -Gui
.\mvnw.cmd -B --no-transfer-progress --offline -DskipTests package
.\scripts\verify-p2.ps1 -Offline -Gui -LauncherOnly
```

For just the registrations after a build, run `.\scripts\verify-p2-gui.ps1 -Offline -SkipBuild -Suite StockRecovery`. For normal use run `.\run.cmd` or supply `--db` with a new file-database path. The offline build used the populated local dependency cache in the environment log. The [project quick start](../../../../README.md) contains the grading accounts. The [full archive](acceptance.zip) includes the Wrapper build failure, subsequent successful assembly, launcher records, workday logs, Surefire results and GUI evidence. Raw Surefire XML remains at the location in the run manifest.

## Full JUnit outcome and local decision

Each clean run executed **272 tests**, with **271 passed, 1 failed, 0 errors and 0 skipped**. In each, all **53 P2** cases passed, and **218 of 219 P1** cases passed. On the first run the failing P1 method was `AOperationsTest.receiptNeedsCorrectionThenSelfReviewApprovesOnlyOnceWithMatchingOrdinal` at line 57. On the second run it was `AOperationsTest.promotedSaleKeepsOriginalActivityAndAllocationAfterActivityEditAndRestart` at line 170. Both assertions observed `FAILED` where `SUCCESS` was expected.

Using the first run's unchanged compiled classes, independent JUnit repetitions reached the original receipt-creation assertion again on repetition 269. Java Flight Recorder captured Windows throwing `AccessDeniedException` on the atomic rename from `snapshot.next.json` to `snapshot.json` in `JsonStore.save`. The exact process denying the rename is unknown. Neither original Surefire run captured an OS stack trace. In a separate private temporary directory under Windows the P1 stress run still saw one failure in 390 cases. The user directed that P1 be left as-is and the passing and failing results reported separately. [Both full attempts, failing assertions, reproduction commands, JFR and stack](p1-investigation.zip) · [All final JUnit cases](junit-cases.csv) · [Suite totals](junit-suites.csv)

## Delivered package and measured GUI totals

The executable SHA-256 is **`F6B6215C1C06D095FE2651537D663751192692FBE11308E1D9EEDCF29775E0F0`**. The normal development launcher uses an identical copy. The full Windows Swing run completed **77 process stages on 52 independent file databases**, with **895 completed named checks** and **121 screenshots**. All stages matched their required exit code, including the deliberate pre-intent termination at 43. The two registration tasks contributed 16 process stages on 12 databases and 315 completed checks. The acceptance archive SHA-256 is `1DBE6A45E42E7857D5837734F707B85829A0F0D8A68286AA7B6688FD0401D395`. [Per-stage results](gui-stages.csv) · [Independent JDBC observations](observation-points.csv) · [Registration fault branches and original receipts](registrations.md)

## End-to-end routes

The independent workday used barcode `0912736458` at 4.00 without a promotion. W/S ran **0/0 → 2/0 → 2/0 → 6/0 → 3/3 → 3/1**. JVM 94432 handled the workday and JVM 57396 reopened the same closed database. The original sale `SALE-W01`, line `SL-W01`, was made by `clerk.a` for one +8.00 payment under request `afacc3a6-5958-460a-8708-9243ae63fb4f`. A transfer of four and sale of two were refused. The separate final JDBC read found the five stock rows, the one payment for that sale and D2 10. See `independent/workday.log` and `independent/reopen.log` inside the [archive](acceptance.zip). [Final SQL readback](route-ledger.log)

In the continuous grading store the manager approved `RCV-DEMO-01` (cloth 2/0 → 6/0). Clerk A retried after a wrong password, sold two tissue packs and reopened `SALE-001005` / `SL-001007`, with one +8.00 receipt, request `a38212ad-121e-4e06-975c-570f05793f62`, at 10/3. A sale of four was refused. A then exchanged one cup using B's `SALE-DEMO-01` / `SL-DEMO-01`. The resulting `AS-001010`, request `494fec43-3f17-46ee-a73a-53715c84e39c`, collected +2.00 once. One unit and 8.00 remained on the original line, the travel cup had 2 on the shelf, and the returned cup's destination was recorded as “交值班店长暂存”. See `gui/workplace/grading/` in the complete archive. [Actual launcher process IDs](launches.log) · [Final SQL readback](route-ledger.log)

## Seven packaged GUI scenarios

The following paths are inside [the complete evidence archive](acceptance.zip). The [stage manifest](gui-stages.csv) connects each log to its database, JVM, exit code and completed check count.

| Scenario | Windows outcome | Observed result | GUI evidence under `gui/` |
| --- | --- | --- | --- |
| AC01 Sale and reopen | Passed | Clerk A recovered from a wrong password. The two-pack sale, its +8.00 and operator survived a process restart. Four more were refused at 10/3. | `workplace/grading/` |
| AC02 Receipt correction and shelving | Passed | Both branches started separately. The saved 2-unit recount and replacement image survived restart and cancellation of a later unsaved edit. The 2-unit route ended at 7/0 after approval and replay. The no-image route reached 8/0, then 6/2 after shelving two. Permissions, source details and shortage responses were exercised. | `inventory/cloth/`, `inventory/cloth-zh/`, `inventory/no-image/`, `inventory/image-*/`, `inventory/shortage/` |
| AC03 Promotions and two entitlement limits | Passed | The 20.00 offer beat 27.00. The three discounts were 3.34, 3.33 and 3.33. Both entry orders applied 3.33 exchange credit before refunding 6.67. Further redemption at 0 units / 0.00 was refused. | `sales/ac03-offers/`, `sales/ac03-exchange-first/`, `sales/ac03-refund-first/` |
| AC04 Financial interruption | Passed | Exit 43 occurred at the intended pre-intent termination. Rollback, a lost committed reply, failed reconciliation and changed inputs used their appropriate query or explicit recovery actions. Each completed original settlement recorded one +2.00. | `workplace/no-intent/`, `workplace/rollback/`, `workplace/lost/`, `workplace/pending/`, `workplace/changed/` |
| AC05 Voucher reading and cancellation | Passed | The exact-line voucher disclosed only the second line. The whole-sale voucher returned three. Independent reads, same-key replay, failed trace with zero disclosure, retained audited cancellation and deletion of an unaudited draft were checked. | `sales/ac05/`, `workplace/audit-cancellation/` |
| AC06 Whole-document reversal | Passed | B's later W−2 blocked reversal of both receipt lines. After the shelving reversal, the clerk was refused and an authorized reversal brought both products to 0/0. Original and reversing entries remained traceable. | `inventory/reversal/` |
| AC07 Language and version conflicts | Passed | The entered product and session survived two switches and one save. Logout retained Chinese and a new process opened in English. Old product and promotion forms were rejected. Historical sale details retained the original promotion and price. | `workplace/language/`, `workplace/offer-conflict/`, `inventory/product/`, `inventory/catalog-original/` |

The [registration recovery report](registrations.md) contains separate fault-injection and business observations for all five opening branches and all five loss branches. The [human review record](visual-review.md) lists the accepted button placement and the two independently pending reviews. Windows was exercised with Microsoft OpenJDK 17.0.8, Maven Wrapper 3.3.4 running Maven 3.9.11, Derby Embedded 10.16.1.1 and JUnit 4.13.2. This candidate has no native macOS or Linux test run.

