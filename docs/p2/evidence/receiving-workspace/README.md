# Receiving desk on Windows

On 6 December 2026 the local branch `p2/development` built and tested commit **`7076bb73d14a415ee2d390a6fcc645fe0651a36e`**. All GUI processes used the assembly with SHA-256 **`40E807942FB42FCE051E2ED6888A9ABE2CC33E3138C8F08FBB3B8E331675F679`**. The change covers choosing a delivery from a paper note, locating the physical item and its two stock balances, reading originals and returning to the selected line. The A two-column checkout and the approved wide and narrow approval-button placements are retained. [Executable and archive identities](identity.json) · [Windows usage and grading accounts](../../../../README.md)

The reading order, feedback timing, receipt versions and access checks follow the [PRD §§1.4, 3, 4 and 6–7](../../Project_PRD.md) and [shared boundaries §§5.2, 5.4, 6.1 and 7.2](../../Shared_Boundaries_and_Interface_Spec.md). Scope and database assertions use the [project specification](../../Project_Spec.md) and [ERD](../../Project_ERD.md).

## Candidate and reproduction

The clean worktree started with no build output. The Windows 11 x64 run used Microsoft OpenJDK 17.0.8, Maven Wrapper 3.3.4, Maven 3.9.11, JUnit 4.13.2 and Derby Embedded 10.16.1.1. These are the two commands run in sequence from the checked-out candidate, with the local Maven dependency cache already populated. The first compiled and ran all tests and packaged the application. The second launched that same assembly and drove the live Swing interface. Both commands exited 0. The environment record and complete process output are in the [raw archive](acceptance.zip), including `environment.log`, `verify.log`, `gui.log` and `launcher/launches.log`.

```powershell
.\mvnw.cmd -B --no-transfer-progress --offline verify
.\scripts\verify-p2.ps1 -Offline -Gui -LauncherOnly
```

The supplemental independent workday used the packaged production classes in two JVMs with the test probe and its JUnit assertion libraries. Its first external invocation omitted JUnit and exited 1 before creating the independent product. The corrected class path ran both phases on a fresh database. Both invocations are retained in the archive under `earlier/driver-classpath/` and `independent/`.

The packaged launcher is `run.cmd`. Use `run.cmd --db "<path to an independent store>"` for a new exercise. The [facilitator guide](review.md) uses a separate [prepared review store](review-store.zip).

| Change | Local commits |
| --- | --- |
| Responsive navigation, notices and viewport checks | `fd17def`, `25a834e` |
| Receipt preview tiers and original viewer, with desktop geometry and access probes | `e1a9f49`, `c0bd09e` |
| Branded items, balances, dated tickets and search checks | `8266092`, `a3e4b59`, `17bb7e7` |
| Document clues, authorized versions, service and GUI checks | `d0e33ba`, `2828b7d` |
| Receipt and inventory pages integrated | `dcce136` |
| Preserve and identify the current draft/loss when another number cannot be opened; desktop regression | `7076bb73d14a415ee2d390a6fcc645fe0651a36e` |

[Receipt selection and action controller](../../../../src/main/java/nz/ac/aut/pdc/p2/ReceiptPage.java) · [Authorized receipt reads](../../../../src/main/java/nz/ac/aut/pdc/p2/Receipt.java) · [Line lookup and current selection](../../../../src/main/java/nz/ac/aut/pdc/p2/ReceiptLineNavigator.java) · [Original image viewer](../../../../src/main/java/nz/ac/aut/pdc/p2/ReceiptImageViewer.java) · [Document choice probe](../../../../src/test/java/nz/ac/aut/pdc/p2/DocumentChoiceProbe.java) · [Complete desktop runner](../../../../scripts/verify-p2-gui.ps1)

## Acceptance results

| Windows check | Result |
| --- | --- |
| Full JUnit | **286/286 passed**. P1 228, P2 58. All 281 previously archived cases ran, including real Windows snapshot replacement. 5 additional P2 cases ran. Zero failures, errors and skips. [Individual results](junit-cases.csv) |
| Packaged desktop | **80/80 stages met their expected exit**, including the deliberate pre-intent process exit 43. 55 independent fixture databases, 1199 completed named checks and 202 screenshots. [Stage and database index](gui-stages.csv) |
| AC01–AC07 and the two business routes | Passed. The independent product finished at 3/1 with five movements and one +8.00 payment. The same-store sale and exchange collected +8.00 and +2.00 respectively. [Seven scenarios and original keys](p2-results.md) · [Independent JDBC accounts](route-ledger.log) |
| Opening and new loss after lost success feedback | Passed. The original form and a new JVM returned the first receipt. The three readbacks stayed at 13/5 for opening and 8/5 for loss. [Originals, events and stock entries](p2-results.md#opening-and-loss-after-a-lost-success-response) |
| Selection, privacy, branded goods, preview geometry, viewer and return | Passed under the Windows desktop driver. The supplementary SQL readback used closed-store copies. The desk report includes the observer's answer key. [Receiving desk findings](desk-findings.md) |
| Feedback while a financial result is unknown | Dismissing an ordinary notice left the original-result action available. Repeated failed queries neither advanced the ordinal nor posted money. [Stage index](gui-stages.csv), archive `gui/workplace/pending/fault-pending.log` |

## Supplemental test of reliable amounts in financial lookup

After the 80-stage desktop run exited, a separate Swing driver ran **32/32 checks with four additional screenshots** using the same JAR and another independent file database. A sale and an ordinary exchange were rolled back before their business commits. With their original price basis intact, both the list and detail showed the original +8.00 sale and +2.00 exchange. After two product price edits, current quotes would have been 10.00 and 3.00. Looking up the same original requests still gave Unposted, with Unverified in the amount column and no figure in the detail. Each target had zero successful receipts, stock movements and payments. The existing after-sales voucher trace remained. Only the two manager edits advanced D2, from 5 to 7. The driver, reproduction script, logs and four screen captures are under `finance-amount/` in the [evidence archive](acceptance.zip). Supplemental observations are counted separately from the 80 stages.

## Checks added after the first integration build

The first clean integration at `dcce1369e81fef2296f54ab56a811d07b7f72229` passed all 285 then-current JUnit cases. A subsequent review found two cases in which the editable document number could show a rejected destination while the existing form still belonged to the previous document. Both problems were reproduced in independent databases with the first integration JAR (SHA-256 `E7BE1250FE56994BCE034C3BEEB80A40643205B5DF25CDFEF461C14B5B348673`); screenshots and original logs are under `earlier/dcce136/` in the archive. The final candidate identifies the current after-sales draft or loss, restores its number on an unsuccessful open, and retains unsubmitted entries. The desktop driver tested a clerk with an already priced unsaved return and a manager with an unsaved disposition. Each tried another number. The original form and its permitted operations remained available, and independent counters showed no additional stock, money, disposition or success receipt. See `gui/inventory/document-choices/document-choices.log` in the [raw archive](acceptance.zip).

## Space available for goods and approval

The same unaltered sample was extracted into separate stores for the old and revised assemblies. Both opened the same receipt numbers, selected the same language and started at the top of the body. Swing measurements use logical pixels relative to the frame at Windows 125% scaling. “Body” measures the scroll viewport; “rows” counts fully visible detail rows at this scroll position. The archived photograph at a different window height did not enter these measurements.

| Receipt | Language | Window | Fixed top, before → after | Body height, before → after | Complete rows, before → after |
| --- | --- | --- | ---: | ---: | ---: |
| RCV-001030 | ZH | 1160 × 780 | 258 → 176 | 499 → 591 | 8 → 9 |
| RCV-001030 | ZH | 740 × 690 | 258 → 176 | 409 → 501 | 2 → 5 |
| RCV-001030 | EN | 1160 × 780 | 258 → 176 | 499 → 591 | 8 → 9 |
| RCV-001030 | EN | 740 × 690 | 295 → 176 | 372 → 501 | 1 → 5 |
| RCV-001029 | ZH | 1160 × 780 | 258 → 176 | 499 → 591 | 1 → 1 |
| RCV-001029 | ZH | 740 × 690 | 258 → 176 | 409 → 501 | 1 → 1 |
| RCV-001029 | EN | 1160 × 780 | 258 → 176 | 499 → 591 | 1 → 1 |
| RCV-001029 | EN | 740 × 690 | 295 → 176 | 372 → 501 | 1 → 1 |

The wide header combines identity and work areas in one row. At narrow widths the current work area is a selector; the desk test actually switches to History and back. A successful original lookup shows its number and can be dismissed, with a seven-second timeout for ordinary success feedback. The first row and review buttons kept identical coordinates before, during and after dismissal. Scrolling to the actions exposed both complete enabled buttons. [Measurement CSV](workspace.csv) · [Chinese wide before](comparison/before-zh-1160-24.png) · [after](comparison/after-zh-1160-24.png) · [Chinese narrow before](comparison/before-zh-740-24.png) · [after](comparison/after-zh-740-24.png) · [English wide before](comparison/before-en-1160-24.png) · [after](comparison/after-en-1160-24.png) · [English narrow before](comparison/before-en-740-24.png) · [after](comparison/after-en-740-24.png)

## Human review

The review of the preceding executable was completed. The observer first saw the barcode and quantity, needed a prompt to find both stock balances and could identify the item and approval actions after closing the image. The fixed top and bottom regions, unused image space on the long receipt, and having to close the viewer to change pictures or inspect small print led to this revision. The earlier approval of the checkout and button placements is recorded separately. [Previous layout decision](../candidate/visual-review.md) · [Original sample and fixture notes](../stock-registration/review-fixture.txt)

| Revised candidate task | Human status |
| --- | --- |
| Choose the delivery, find the physical product, read all three quantities and return to the selected item | Awaiting independent human review |
| Compare short and long page previews, turn pages and zoom in one original viewer | Awaiting independent human review |

Use a fresh copy of the review store. Give the reviewer time to describe their first impression before supplying the delivery cues. The stage logs and the desk findings include the expected readings and should be held by the observer until the session ends. Platform scope for this candidate is Windows; macOS and Linux desktop runs were not performed. [Review procedure](review.md)

The [archive index](identity.json) records the SHA-256 of both the old sample and the closed branded store. The archived [previous Windows candidate](../snapshot-replacement/README.md) retains its build and test evidence.
