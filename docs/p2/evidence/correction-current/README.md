# Opening the current receipt during a correction

On Windows, opening the same receipt twice kept clerk A on the selected line, with two units, the complete correction note and the pending replacement image in its original slot. At both clicks a separate Derby connection still read the returned three-unit form and its original image. The first explicit save made the two-unit form and replacement image available in a new process. [Before and after screenshots, original IDs and hashes](input-results.md) · [Per-observation database accounts](correction-ledgers.csv)

| Identity | Verified value |
| --- | --- |
| Local branch and tested commit | `p2/development` · `1eaf7d26051159aefd0522f0419564fd8dacbf0a` |
| Runnable JAR SHA-256 | `DB8E782ABDB6D8AF00AE59137A24BFE27AAF5ECA553A7870930508E1A819FBD2` |
| Evidence ZIP SHA-256 | `13ACDEAB214E987A30E7479DB4257AA316A4A8B43ED705B4A27CC84F3B301F28` |
| Old executable that failed the new assertion | `97ab5c492e6b8266a61e0c2c719269be6a2c8ad9` · JAR `6DB2DFA3A1D9B27FF92E4A514EB3FD01D3397CA81706AA1B9FDB0176FBC04157` |
| Local starting point | `0d02cc59511c6ca799269b52b13a73dfb1972187`, identical source tree to the old executable |

## Reproduction and change

After a list refresh on the old executable, the next successful open reloaded the saved form. Its GUI showed **3**, “已按送货票逐项登记” and the saved original A. The new assertion failed with exit 1 even though independent database comparisons passed. The raw package includes the previous observation and the stricter reproduction under `prior/`. The new package passed the same button sequence with **2**, “已逐件复点，实到 2 件” and replacement B marked pending. The open viewer showed B. Separate byte checks verified the selected local image and the original saved in Derby. [Raw logs, screenshots and original tickets](acceptance.zip)

A second check paired the previous JAR with the exact test class compiled by the final clean build. It independently reproduced the same 3/A screen and exit 1. The native command, class digest, GUI screenshot, underlying assertion and database observations are under `prior/old-jar-final-probe/` in the archive.

When an active corrector opens the current number, the page now rechecks the trusted login, receipt, assigned round and version before keeping the editor. On a successful check the clerk can keep typing in the same controls. Temporary verification failure suspends the edits within that login. Reassignment, outdated versions and ending the login withdraw the old editor. [Receipt page](../../../../src/main/java/nz/ac/aut/pdc/p2/ReceiptPage.java) · [Authority, version and viewer results](access-results.md)

| Change | Local commit |
| --- | --- |
| Two-session and failed-query desktop assertions | `4918f91763944eac0e380765c09a76108d8b42b5` |
| Successful same-number query in the receipt page | `496f75c8f3afcab572455bbbad3ebf08dd79c200` |
| Input, BLOB, posting and cross-process assertions | `507b81c629b012bd2d283aec2e683a2e4eb642d9` |
| Packaged runner, fresh fixtures and restart stages | `814921d1aa6bd3142201b247715726901e230187` |
| Explicit reopening of the updated correction in the existing original-viewer test | `1eaf7d26051159aefd0522f0419564fd8dacbf0a` |

The first candidate, `814921d1aa6bd3142201b247715726901e230187` (Windows JAR `7668093405FEB76EFBBB5D3CB90FF0E950FE1C0ACEEBAB9BD5E80F1B85A44FBB`), passed its 289 JUnit cases and first 99 GUI stages. At stage 100, the existing viewer test attempted to open an original immediately after the GUI reported a concurrent version update. That run exited 1. The revised test explicitly asserts the update message and withdrawal of the old image action, opens the current version, verifies the saved explanation and unchanged accounts, and proceeds with its original paging and withdrawal checks. The final source change affected this test only. The first failure screenshot, manifest, log and package identity are retained under `prior/intermediate-candidate/`. All results below are from the subsequent clean build and complete runner.

## Windows verification

| Scope | Observed outcome |
| --- | --- |
| Clean full Wrapper verify and assembly | **289/289** JUnit passed. P1 228, P2 61. Failures, errors and skips were all zero. The inherited Windows JSON replacement regressions ran. [Case index](junit-cases.csv) |
| Packaged desktop runner | **111/111** expected stage outcomes on **84** file databases with **2128** named checks. The before-intent process interruption produced its expected native exit 43. The complete runner exited 0. [Stage, fixture, PID and native exit](gui-stages.csv) |
| Receipt corrections within that runner | **31 stages**, **29** stores, **895** named checks and **164** observed ledger snapshots. Included direct and refreshed same-number open, typed `0017`, missing and out-of-scope numbers, explicit discard or save, stale writes, withdrawal and verification failure. [Input observations](input-results.md) · [Access decisions](access-results.md) |
| AC01–AC07 and the continuous grading store | All seven passed. Cloth 6/0, original tissue sale +8.00, cup exchange +2.00, original line balance 1 unit / 8.00, two replacement cups on the shelf. [Individual AC results, original targets and keys](p2-results.md) |
| Independent new product, two JVMs | 3/1, five movements, one +8.00 payment. Refused transfer of four and sale of two added no stock or payment rows. [Read-only final accounts for both routes](route-ledger.log) |
| Lost success response for opening and loss | Original click, original-page lookup and new-process lookup each returned the same opening at 13/5 or the same loss at 8/5. One posted movement and one successful receipt per store. [Three observations per request](p2-results.md) |
| Supplemental layout check | One additional stage on a separate store with 45 passed checks. At Windows 125% scaling, the six-line threshold, table/footer/card gaps of 2/8, row height 30 and narrow Chinese column widths 317/176/139 matched the accepted layout. The Chinese status badge was 63 × 27 at 14 pt in its original place. The A checkout remained in two columns. Wide and narrow approval actions were also covered by the full receiving image-layout stage. See `gui/layout-verification/` and `gui/inventory/image-layout/` in the archive. |

On the direct and after-refresh stores, the queried receipt stayed at v3 / D2 7. An explicit save produced v4 / D2 8, same-number resubmission v5 / D2 9 and manager approval v6 / D2 10. The original-result button queried the approval. Replaying its key through the service returned the original receipt at D2 10. Only approval moved the warehouse from 5 to 7, with one W +2 on the original line and no payment change.

The GUI checks matched the actual pending image bytes and sampled a distinctive band on the thumbnail and the open viewer. The ledger reader recomputed the stored BLOB digests from Derby. It compared the target receipt's forms, lines, rounds, events, images, requests and movements, the two stock balances, the global payment count and signed total, and the successful commit sequence. A separate manager session read the previously submitted form. GUI restrictions and the stale service writes were checked at their respective entry points.

The four English/Chinese, wide/narrow 24-line receipt screenshots in `gui/layout-verification/` each matched their corresponding accepted reference in `prior/layout/` byte for byte. This Windows comparison concerns the fixed fixture and display conditions recorded in the measurement log.

## Image accounting

| Image set | Interface screenshots | Input receipt originals | Total image files |
| --- | ---: | ---: | ---: |
| Packaged runner | 267 | 100 | 367 |
| Supplemental layout check | 4 | 0 | 4 |
| All current GUI evidence | 271 | 100 | 371 |
| Correction stages, included above | 68 | 93 | 161 |

The full and correction manifests identify each archive-relative path, purpose, producer, byte length and SHA-256. Original-viewer captures count as screenshots. Delivery images provided to the application count as input tickets. Report excerpts and old-package reproductions are outside the candidate totals. Recompute the lists with `python image-inventory.py --zip acceptance.zip --out audit` using the source inside the ZIP. [Full inventory](full-suite-images.csv) · [Correction inventory](correction-images.csv)

The historical `f3aba160` package had 289 JUnit cases and 98 GUI stages. Its 296 GUI images comprised 235 screenshots and 61 inputs. Its 94 correction images comprised 40 screenshots and 54 inputs. Its [original archive](../correction-edit/acceptance.zip) retains SHA-256 `23259AF242E137EA4D5505A308E93F64B536512CDB5D9859590E05C5E1A33AC5`. The six layout regression groups reported for the subsequent `97ab5c49` build belong to that layout candidate.

## Reproduce

The clean checkout used Windows 11 x64, Microsoft OpenJDK 17.0.8, Maven Wrapper 3.3.4, Maven 3.9.11, JUnit 4.13.2 and Derby Embedded 10.16.1.1. With the populated offline dependency cache and matching test classes, run from the candidate checkout. The raw archive records `environment.log`, both command logs, Surefire XML and text, the packaged launcher observations and restart/process identities.

```powershell
.\mvnw.cmd -B --no-transfer-progress --offline verify
.\scripts\verify-p2.ps1 -Offline -Gui -LauncherOnly
```

Use `run.cmd` to open the application. To repeat the corrections alone on fresh stores, use `.\scripts\verify-p2-gui.ps1 -Offline -SkipBuild -Suite ReceiptCorrections` after the normal verified build. The archive includes `independent/command.log` for the workday route, `layout/CurrentReceiptLayout.java` for the complementary measurements and `WorkdayLedgerReadback.java` for the independent route readback. [Launcher and grading accounts](../../../../README.md) · [Execution totals](execution.json) · [Raw archive](acceptance.zip)

## Separate human reviews

On 7 December 2026 the reviewer accepted the overall workflow for both tasks on Windows JAR `DB8E782ABDB6D8AF00AE59137A24BFE27AAF5ECA553A7870930508E1A819FBD2`. In translation, the reviewer's verdict covering both tasks was “I found no problems in the overall workflow during the manual review.”

| Review task | Recorded outcome |
| --- | --- |
| Choose the receipt, locate the branded item, read arriving quantity, warehouse and shelf amounts and return to the item | Closed with overall acceptance. The reviewer found the receipt number hard to recognise and noticed a number before selecting a receipt. The review record omits individual spoken quantities and units. |
| Compare short and long previews at fixed width, then navigate, zoom and fit the originals in the same viewer | Closed with overall acceptance. The reviewer could see the ticket and said the **View original** button appeared to float out of alignment. The record omits the spoken paging sequence, text read at higher zoom and step-by-step account of restoring the whole image. Button alignment remains a follow-up. |

A closed copy of the candidate's review store and a blind task guide were prepared locally. The raw archive contains the copy verification under `review/`. The previously accepted A checkout and the approval button positions continue to apply. The wide button pair is centered under the image card. At narrow width the pair sits left-aligned on the next row beneath the inputs. Desktop execution for this delivery was on Windows.
