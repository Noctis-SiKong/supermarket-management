# Design audit findings and candidate results

The four blockers and six functional differences below compare the Windows delivery built from `cd12a61` with candidate `aa7cbcf8fe8d7227816f3e4aa6038996c8eabb77`. W and S denote warehouse stock and shelf stock. D2 denotes the database-wide successful commit sequence. Document numbers can repeat across independent stores. Each GUI log identifies the database, stage and process.

The [eight original observations](baseline-observations.zip) preserve the audit logs. A final `PASS` in those logs means that the observation ran to completion. The observed balance, amount, form state or query result establishes the failure. Candidate paths below refer to files inside the [candidate evidence archive](acceptance.zip).

The packaged candidate has SHA-256 `E5242B0643D95AD9344A6A9AF4654900298A24F0882EC5510D9A430F4F88323C`. GUI probes drove its displayed Swing controls. JUnit service checks used test classes compiled from the same source commit against isolated file-backed Derby stores.

## Delivery blockers

### B1. Repeated shelf transfer after a lost reply

**Old observation.** In `stock-lost-response.log`, the manager moved three units from 10/5. The first click committed 7/8. The second click created a second transfer, leaving 4/11. The audit found both TR-001004 and TR-001006.

**Expected operation.** The original button must look up its existing target and request while the result is uncertain. After reliable rollback, the operator may explicitly retry the same content and key. A completed transfer has one receipt, one successful sequence and exactly two opposite stock legs per line. [Shared specification §§3.3, 5.5, 7.1](../../Shared_Boundaries_and_Interface_Spec.md)

**Candidate result — PASS (GUI + Derby, including a new process).** From 10/5, manager.demo transferred three tissue packs on TR-001004. After the reply was lost, a second press returned TR-001004 under `d559465f-8254-4c92-bfa8-09b419a05b9d`. Derby still had 7/8, one document, one receipt, one line, two legs and D2=4. In the independent 6/0 fixture, JVM 71588 returned the same TR-001006, key and 3/3 balance saved by JVM 61804 at D2=6.

A failure between legs left 6/0 and D2=5 with zero documents, receipts, lines or legs. Explicit retry under `1cc51df8-568c-4814-a8e3-43275acea6d6` posted once at D2=6 and left 3/3. A failed reconciliation locked the line controls and allowed only lookup. The next successful lookup returned the original posting. In the service tests, both interruption before intent commit and interruption after preparation remained UNKNOWN after reopening at 10/5 and D2=3. A separately verified rollback survived reopening. An interruption before dispatch of its retry cleared permission to post again.

**Evidence.** `gui/inventory/transfer-old-response/transfer-old-response.log`, `gui/inventory/transfer-rollback/transfer-rollback.log`, `gui/inventory/transfer-unknown/transfer-unknown.log`, both logs in `gui/inventory/transfer-lost/`, and `junit/TEST-nz.ac.aut.pdc.p2.TransferRollbackEvidenceTest.xml`.

### B2. Same-product quality exchange entered in separate steps

**Old observation.** In `quality-exchange-and-history.log`, direct entry gave zero difference for a cup originally paid at 8.00 and now priced at 10.00. Adding the return first and its replacement later collected 2.00, also recorded in Derby.

**Expected operation.** Direct entry, appending later and completing a reopened draft must all link the issued cup to its own quality redemption. Each valid pair consumes one unit/8.00, issues one shelf unit and settles zero. Ambiguous pairings need an explicit selection. Invalid pairings reject the whole document. Ordinary exchanges retain their own settlement. [Shared specification §6.2](../../Shared_Boundaries_and_Interface_Spec.md)

**Candidate result — PASS (GUI input and confirmation + Derby).** Each clerk.a route used SL-DEMO-01, its 8.00 unit entitlement, and a cup currently at 10.00. Direct entry posted AS-001003 at D2=7, and separate entry posted AS-001006 at D2=11. Completing the saved draft in a new JVM posted AS-001003 at D2=8 in its own store. All three showed zero difference and recorded one zero settlement, one 8.00 claim, one shelf issue (2→1) and the actual destination “Keep at the counter”. The split case used request `fbe5565d-47bb-4345-95ca-c7c3a24c03a2` and uniquely linked the issue to AL-001007. It also recovered an unambiguous older draft while preserving its issue ID.

The mixed case required the clerk to choose between two matching return lines. Both selected pairs settled zero. The ordinary 10.00 issue against a separate 4.00 credit collected 6.00 at D2=9. The continuous grading case collected the original +2.00 for the ordinary travel-cup exchange on AS-001010 at D2=8. Service counterexamples for a wrong barcode, wrong quantity and duplicate redemption were rejected at preview and confirmation. Each preserved D2 and shelf balances and produced no settlement, claim, line or success receipt.

**Evidence.** `gui/sales/quality-direct/quality-direct.log`, `gui/sales/quality-split/quality-split.log`, `gui/sales/quality-draft/quality-draft-reopen.log`, `gui/sales/quality-mixed/quality-mixed.log`, and `gui/workplace/grading/grade-reopen.log`. Invalid explicit pairs are recorded in `junit/TEST-nz.ac.aut.pdc.p2.SalesDatabaseTest.xml`, case `invalidExplicitQualityPairRejectsTheWholeDocumentAtPreviewAndConfirmation`.

### B3. Cancelled after-sale blocked an unrelated sale after restart

**Old observation.** In `cancel-before-restart.log`, clerk A established reliable rollback and cancelled AS-001003. Derby showed CANCELLED and zero payments. In `cancel-after-restart.log`, a new JVM called the outcome pending and kept checkout inaccessible.

**Expected operation.** The owner’s verified cancellation after reliable rollback is terminal. Its voucher event and authorized lines remain auditable, the retired financial request cannot post, and a new sale may complete. An in-flight operation, failed lookup or contradictory evidence restricts the operator to lookup. A committed transaction whose response was lost still returns its original receipt. [Shared specification §§6.1, 7.2–7.3](../../Shared_Boundaries_and_Interface_Spec.md)

**Candidate result — PASS (two GUI processes, application services and Derby).** In JVM 34756, clerk.a verified the rolled-back AS-001003 and cancelled it at D2=6. Financial request `7c126447-68cd-452a-a304-cf5b9cabb766` had no success receipt. Its retained read event covered exactly SL-DEMO-01. There was no payment, redemption, customer loss or stock issue. Drinking cups stayed at 0/2 and travel cups at 0/3. JVM 116068 logged in as the same clerk, recognized CANCELLED on login and repeated lookup, and offered no repost. Clerk A completed an unrelated sale of two tissue packs, retrieved SALE-001009 in personal history and had exactly one +8.00 payment under `ab455948-3dd6-4bec-ae73-e3cbd7672d94` at D2=7. Tissue finished at 10/3.

**Evidence.** `gui/workplace/audit-cancellation/audit-cancel-before.log` and `audit-cancel-reopen.log` in the same directory. `junit/TEST-nz.ac.aut.pdc.p2.FinancialRecoveryTest.xml` covers an in-flight request, a failed read, conflicting evidence, blocked reuse of the retired key and another clerk's refusal. `gui/workplace/lost/recover-lost.log` confirms that a committed request with a lost reply still returns the original result.

### B4. Stale loss correction changed stock after reversal

**Old observation.** `loss-correction-reversal.log` is an application-service and file-backed Derby observation. The administrator held a version-2 form for one lost unit at W9. Reversing its correction restored an effective loss of two at W8, still at version 2. Submitting the stale form brought W back to 9.

**Expected operation.** Reversal invalidates forms based on the superseded effective loss. A stale disposition edit changes neither successful sequence, correction count nor stock. A fresh disposition-only correction is recorded with stock delta zero. [PRD §§7.2–7.3](../../Project_PRD.md)

**Candidate result — PASS (application services + Derby, independent manager and administrator sessions).** On barcode `82000001`, manager.demo registered `LOSS-AUDIT`. The administrator (`admin.demo`) corrected it under `CORR-AUDIT`, then the manager authorized `REV-AUDIT`. W went 10→8→9→8 while S stayed at 5. Reversal advanced the effective loss from v2 to v3. Both preview and confirmation of the old edit were refused. Before and after refusal Derby showed D2=6, one correction and nine stock entries. The fresh disposition-only correction raised D2 to 7 and made a second correction without another stock entry. Reopening the store returned two lost units, “Bin B”, v4 and the original/correction/reversal actors and references.

**Evidence.** `junit/TEST-nz.ac.aut.pdc.p2.LossCorrectionAuditTest.xml`, case `reversingAnEffectiveCorrectionRejectsAnOldDispositionEditAndKeepsItsLineage`. Its output records all five keys, including stale request `8761ec40-10d6-42d3-83d8-688dc027ed72` and accepted disposition-only request `72ffec76-8622-4078-81ab-1d470c98e514`.

## Functional differences

### D1. Show the balances at transfer confirmation

**Old observation.** In `stock-confirmed-balance.log`, the clerk’s success view repeated W10→8/S5→7 from the preview, although the actual post ended at W11/S7 after an intervening receipt.

**Expected operation.** The success view and later lookup use the committed receipt, including W13→11 and S5→7 in this example. [Shared specification §5.5](../../Shared_Boundaries_and_Interface_Spec.md)

**Candidate result — PASS (GUI + Derby).** The clerk (`clerk.a`) previewed 10→8 in the warehouse and 5→7 on the shelf. The manager (`manager.demo`) approved RCV-001004, raising W to 13 before confirmation. The completion screen for TR-001006 showed W13→11 and S5→7. Derby recorded one receipt, one line and two legs under `72dc796a-1e41-4704-ab0a-f8794963655d` at D2=7. After warehouse stock later rose to 13, lookup showed the same committed 13→11 and 5→7 and added no successful ordinal.

**Evidence.** `gui/inventory/transfer-balances/transfer-balances.log` and `gui/inventory/transfer-balances/transfer-committed-balances.png`.

### D2. Multiple lines on one shelf transfer

**Old observation.** The audited StockPage form and `Inventory.StockForm`/`confirmTransfer` signature could express only one barcode and one quantity. This finding comes from the old form and service contract. The eight old logs contain no execution of a three-line transfer.

**Expected operation.** Starting at A 3/0 and B 2/0, reject A×2, A×2, B×1 for aggregate shortage with no partial B issue. After editing to A×2, A×1, B×1, retain three stable lines and six paired legs on one document at a common time and ordinal. Reopening and retrying preserve that result. [Shared specification §5.5](../../Shared_Boundaries_and_Interface_Spec.md)

**Candidate result — PASS (GUI + Derby, including replay and a new process).** For A (82000908) and B (82000909), the 4-unit aggregate request for A exceeded its 3 available. Both balances and D2 were unchanged. After correction, clerk.a posted TR-001008 under `8e946eae-7c1f-4e70-8382-c289b30baf8d`. A×2 used line `L-29e7c064-8244-483e-ae54-ad01dd397cc8`, A×1 used `L-fe454f68-b403-4f88-adf0-51c8310dcabc`, and B×1 used `L-07ab8de4-f15f-4124-b586-2355110434fd`. Each line had one warehouse deduction and one equal shelf addition under its own transfer key. All six legs matched the document time, actor and D2=8. Repeated confirmation, lookup and opening the store in JVM 77008 returned one document and one receipt with A at 0/3 and B at 1/1.

**Evidence.** `gui/inventory/transfer-multi/transfer-multi.log`, `gui/inventory/transfer-multi/multi-reopen.log` and `gui/inventory/transfer-multi/transfer-three-lines.png`.

### D3. Clear the previous customer’s eligibility

**Old observation.** In `quality-exchange-and-history.log`, starting a new customer after a completed quality exchange retained both Opened and Quality issue.

**Expected operation.** Start a new case with clean qualification, reason, disposition, quantity and replacement inputs. Reject opened goods without a quality issue. Reopening the same saved draft preserves its original facts. [PRD §6.2](../../Project_PRD.md)

**Candidate result — PASS (GUI + saved Derby draft).** After either AS-001003 in the direct fixture or AS-001006 in the split fixture, clerk.a opened a new case. The opened and quality flags cleared, both quantities reset to one, and reason, disposition and replacement fields cleared. After explicitly choosing opened goods with no quality issue, the GUI refused preview. Shelf stock stayed at one and D2 stayed at 8 or 12 in the respective fixtures. Separately, in the saved-draft fixture two language changes left D2 at 6. Closing and reopening in a new JVM preserved original SL-DEMO-01, return line AL-001004, its eligibility, reason and disposition.

**Evidence.** `gui/sales/quality-direct/quality-direct.log`, `gui/sales/quality-split/quality-split.log`, `gui/sales/quality-draft/quality-draft-save.log` and `quality-draft-reopen.log` in the same directory.

### D4. Retrieve the original line balances at case closure

**Old observation.** The history for AS-001003 in `quality-exchange-and-history.log` identified SL-DEMO-01 and its 8.00 credit, but displayed no closing entitlement.

**Expected operation.** Both languages identify the units and money remaining at the end of that specific after-sale for each original line. They remain retrievable after another case uses the rest. Ordinary history permissions continue to apply. [PRD §§2.3, 6.2](../../Project_PRD.md)

**Candidate result — PASS (bilingual GUI history + authorized service detail + Derby).** AS-001003 closed for clerk.a with SL-DEMO-01 at 1 unit/8.00, request `668ee190-9c52-4858-85b4-a94ab524e43d`, D2=8. The later refund AS-001011 used the final unit/8.00. JVM 87444 displayed 1/8.00 for AS-001003 in both English and Chinese while the original sale had 0/0.00 left. Both history reads left D2 at 11. The manager opened the case, and access for the other clerk was refused. In the separate mixed fixture, SL-DEMO-01 closed at 0/0.00 and SL-TISSUE-AUDIT at 1/4.00 on the same after-sale.

**Evidence.** `gui/sales/quality-draft/quality-draft-reopen.log`, `quality-history-reopen.log` and screenshots `closed-entitlement-en.png` and `closed-entitlement-zh.png` in that directory. The mixed case is in `gui/sales/quality-mixed/quality-mixed.log`.

### D5. Filter history by the displayed business type

**Old observation.** In `history-type-search.log`, the manager could find the sale and receipt by exact ID or their database codes. Entering the displayed Chinese names 销售 and 收货 returned zero rows.

**Expected operation.** The displayed Chinese and English type names should retrieve the authorized records. Exact document number and displayed business date must keep working. Management sees storewide activity and the clerk sees their own. Queries must leave D2 unchanged. [PRD §7.1](../../Project_PRD.md)

**Candidate result — PASS (GUI searches and direct detail + Derby).** The manager obtained SALE-001002 and SALE-DEMO-01 using either “Sale” or “销售”, RCV-DEMO-01 using “Goods received” or “收货”, and AS-001008 using the corresponding after-sales labels. Searching by SALE-DEMO-01 and by its displayed business date 2026-12-05 returned the original sale. On the same data clerk.a obtained only their own SALE-001002 and no receiving records in either language. After selecting their own result, the clerk typed B’s document number and was refused access. The clerk could still open their own sale. All reads left D2 at 5.

**Evidence.** `gui/inventory/history-localized/history-localized.log` includes both account identities and their exact result sets. The same directory contains `history-business-date.png`.

### D6. Identify products without a translation

**Old observation.** In `catalog-no-translation.log`, the English catalog replaced the saved name 青禾方巾 with “Product 82000907 (English name needed)”. The Chinese catalog showed the original.

**Expected operation.** Show the saved name until the requested translation exists. Switching languages preserves input and makes no business write. Later translations must leave the saved original and the sale-time descriptions intact. [Spec AC07](../../Project_Spec.md)

**Candidate result — PASS (catalog, checkout and history GUI + saved sale line).** The manager (`manager.demo`) entered 青禾方巾, barcode 82000907, unit 件, price 5.00. Two switches retained the original input and session at D2=3. One save advanced D2 to 4. The English and Chinese views displayed 青禾方巾 with “piece” and “件” respectively. JVM 8628 reopened the same database and read both views at D2=6. Saving “Qinghe square towel”/“towel” once updated the English catalog and preserved the original wording. Sale SALE-001002, line SL-001006, still showed 青禾方巾 and 5.00 in both history views. The saved original and English sale-time name fields both contained 青禾方巾.

**Evidence.** `gui/inventory/catalog-original/catalog-original.log`, `catalog-original-reopen.log` and `original-name-english.png` in the same directory.
