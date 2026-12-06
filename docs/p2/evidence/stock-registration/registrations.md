# Opening stock and new loss registration

Tested on 6 December 2026 with Windows candidate `081dd00f548430466228fe3c238fb670f5731b87`, executable SHA-256 `F6B6215C1C06D095FE2651537D663751192692FBE11308E1D9EEDCF29775E0F0`. The packaged application and its Swing controls produced the following results. All ten recovery branches and the two supplementary GUI cases passed. Each branch used its own file database and barcode 82000001. Each original/reopen pair shared one file database across two JVMs. A separate serializable, read-only JDBC connection captured each observation. The latest entry was located from the original operator’s page without supplying its document number or request key. [Observation points](observation-points.csv) · [Execution manifest](execution.log)

## Failure reproduced in the previous candidate

Tested code `aa7cbcf8fe8d7227816f3e4aa6038996c8eabb77`, executable SHA-256 `E5242B0643D95AD9344A6A9AF4654900298A24F0882EC5510D9A430F4F88323C`, evidence commit `3060af86068ce9605a7e43b1293b07c1c45de9cc`. In each fixture the first click committed at D2 4 before the window reported an error. Clicking the same control committed a second document at D2 5. The historic driver printed PASS when it finished recording the reproduced defect. Both entries failed the single-posting requirement. [Original logs, SQL output and screenshots](old-reproduction.zip)

| Old fixture / log within archive | First document and request key | Second document and request key | W/S before → after first → after second |
|---|---|---|---|
| `opening/first-run.log` | OPEN-001004<br>f7972b72-1b30-43b9-9d81-0fbf94e8c9fb | OPEN-001006<br>bf19d769-6fe2-4250-9f37-3406a42d4e63 | 10/5 → 13/5 → 16/5 |
| `opening/opening-visual.log` | OPEN-001004<br>440ac42b-0fbd-42a9-8664-b0a727498955 | OPEN-001006<br>8b0724c2-aa96-4472-8fb5-643bef54972b | 10/5 → 13/5 → 16/5 |
| `loss/loss-visual.log` | LOSS-001004<br>859dcd38-3cf6-4e7d-bd8e-9b85eaf99cc4 | LOSS-001006<br>205de436-4a0f-4e22-a575-707b949a048b | 10/5 → 8/5 → 6/5 |

The GUI probe compiled at the final candidate also exercised the old JAR as a negative control. Its first repeat click found two different targets and keys in each fixture, at W/S 16/5 or 6/5 and D2 5. Both probe processes exited 1 on the duplicate-posting assertion. [Negative-control logs and screenshots](old-driver-checks.zip)

The revised executable also opened copies of the old opening and loss databases. It found both original requests in each database and replayed the four saved receipts unchanged. D2, total receipts, stock entries and money rows stayed 5, 5, 8 and 1 in each copy. The two historical end balances stayed 16/5 and 6/5. See legacy-reopen.log inside the [candidate archive](acceptance.zip).

## Opening registration

The store manager (`manager.demo`) confirmed three warehouse units with source “Morning opening count”.

| GUI branch | Original document / request key | Trigger or operator action | Independent Derby result (W/S · D2) | Raw evidence |
|---|---|---|---|---|
| Click again while sending | OPEN-001004<br>e1745af4-5406-4573-bebd-07db4203904d | Second click queued at BEFORE_BUSINESS_COMMIT and delivered. One transaction reached commit. | 13/5 · 4, one movement and one receipt. | [opening-send](registrations/opening-send.log) |
| Response lost after commit | OPEN-001004<br>4c230cdb-fcac-4320-9d13-1279b2950512 | AFTER_COMMIT fired once. Original confirmation control queried the committed request. Original operator signed back in after shutdown. | 13/5 · 4 after the first commit, on the original page and after restart. | [opening-lost](registrations/opening-lost.log) · [opening-reopen](registrations/opening-reopen.log) |
| Lookup also unavailable | OPEN-001004<br>85b88481-70ae-463d-844d-0bcab3d522a7 | AFTER_COMMIT fired once. Lookup failed 2 times on the original page and 1 time after restart. The UI kept the form locked during each outage. | 13/5 · 4 while pending and 13/5 · 4 after lookup recovered. The original event, receipt and movement matched. | [opening-unknown](registrations/opening-unknown.log) · [opening-reopen-unknown](registrations/opening-reopen-unknown.log) |
| Reliable business rollback | OPEN-001004<br>5e710c0f-5fe6-4006-b53f-220c4600ae4e | BEFORE_BUSINESS_COMMIT fired once. Lookup showed an explicit retry action. The operator confirmed the retained input with the original key. | 10/5 · 3 after rollback and query, with zero new documents, receipts and movements. After retry 13/5 · 4. | [opening-rollback](registrations/opening-rollback.log) |
| New registration with identical content | First OPEN-001004<br>a47e4942-82ae-4c1b-a927-197b9e5b0dbc<br>Second OPEN-001006<br>3f4cd724-a9b6-48ef-b04f-737a62177fce | Operator checked the first result, started a new entry, previewed and confirmed again. | First 13/5 · 4, second 16/5 · 5. Two distinct lines and receipts. | [opening-next](registrations/opening-next.log) |

### Original receipt across the three observations

The database returned stable line `L-4c230cdb-fcac-4320-9d13-1279b2950512`, confirmation event `EV-67b5fb44-ba12-478f-a680-2c4431ebb7a3`, stock entry `ST-27a5b628-c875-44e4-8b5a-a4044e780b5a` (W +3) and one receipt under `4c230cdb-fcac-4320-9d13-1279b2950512`, D2 4. The original confirmation and page query ran in JVM 1736, the fresh login in JVM 95904. Receipt content at all three observations follows.

    {"document":"OPEN-001004","line":"L-4c230cdb-fcac-4320-9d13-1279b2950512","shelf":5,"warehouse":13}

Relative to preview, the first commit added one document, one stable line, one confirmation event, one stock entry and one receipt. Both later observations returned the same rows. Each query by request or target returned zero payments and zero corrections. [Pending feedback](visual/opening-lost-feedback-lost.png) · [Original page](visual/opening-lost-original-page-recovered.png) · [New process](visual/opening-reopen-after-reopen.png) · [Lookup unavailable](visual/opening-unknown-lookup-unavailable.png)

The administrator (`admin.demo`) cancelled the preview at 10/5, D2 3. The clerk (`clerk.a`) could not select opening registration and the counts remained unchanged. Admin then posted three shelf units to `OPEN-001008 / dd9a4e09-d255-4196-b3ff-51823e78f145`, source line `L-dd9a4e09-d255-4196-b3ff-51823e78f145`, reaching 10/8 · 4. The manager’s warehouse registration appears in the five branches above. [opening-roles](registrations/opening-roles.log) · [Confirm and preview permission tests](junit-cases.csv)

## New loss registration

The store manager (`manager.demo`) confirmed two warehouse units with reason “Packaging torn” and actual disposition “Damaged goods bin”. Every posted registration linked one confirmed loss document, one source line and one STORE loss record to one REGISTER_LOSS event and one negative movement.

| GUI branch | Original document / request key | Trigger or operator action | Independent Derby result (W/S · D2) | Raw evidence |
|---|---|---|---|---|
| Click again while sending | LOSS-001004<br>40ab113e-f949-41d9-ac95-b299386b1a5c | Second click queued at BEFORE_BUSINESS_COMMIT and delivered. One transaction reached commit. | 8/5 · 4, one movement and one receipt. | [loss-send](registrations/loss-send.log) |
| Response lost after commit | LOSS-001004<br>dc665554-7b52-419d-aa3a-97508dac0955 | AFTER_COMMIT fired once. Original confirmation control queried the committed request. Original operator signed back in after shutdown. | 8/5 · 4 after the first commit, on the original page and after restart. | [loss-lost](registrations/loss-lost.log) · [loss-reopen](registrations/loss-reopen.log) |
| Lookup also unavailable | LOSS-001004<br>035617d0-d3eb-4374-bc13-5121c6c381f4 | AFTER_COMMIT fired once. Lookup failed 2 times on the original page and 1 time after restart. The UI kept the form locked during each outage. | 8/5 · 4 while pending and 8/5 · 4 after lookup recovered. The original event, receipt and movement matched. | [loss-unknown](registrations/loss-unknown.log) · [loss-reopen-unknown](registrations/loss-reopen-unknown.log) |
| Reliable business rollback | LOSS-001004<br>3367c084-3eea-4622-8573-591edda1af29 | BEFORE_BUSINESS_COMMIT fired once. Lookup showed an explicit retry action. The operator confirmed the retained input with the original key. | 10/5 · 3 after rollback and query, with zero new documents, receipts and movements. After retry 8/5 · 4. | [loss-rollback](registrations/loss-rollback.log) |
| New registration with identical content | First LOSS-001004<br>23605b5b-2eb6-4e2f-b2f7-2706613e99d7<br>Second LOSS-001006<br>a441cfb1-6402-433f-8da8-e80de0b9aa8e | Operator checked the first result, started a new entry, previewed and confirmed again. | First 8/5 · 4, second 6/5 · 5. Two distinct lines and receipts. | [loss-next](registrations/loss-next.log) |

### Original receipt across the three observations

The database returned stable line `L-dc665554-7b52-419d-aa3a-97508dac0955`, confirmation event `EV-205e096b-0763-4eea-897f-996a958b93ff`, stock entry `ST-a0e6c132-b6a6-4473-ada8-3e756d323767` (W −2) and one receipt under `dc665554-7b52-419d-aa3a-97508dac0955`, D2 4. The original confirmation and page query ran in JVM 95724, the fresh login in JVM 74100. Receipt content at all three observations follows.

    {"balance":{"barcode":"82000001","shelfAfter":5,"shelfDelta":0,"warehouseAfter":8,"warehouseDelta":-2},"document":"LOSS-001004","line":"L-dc665554-7b52-419d-aa3a-97508dac0955","registration":{"barcode":"82000001","disposition":"Damaged goods bin","pending":false,"position":"W","quantity":2,"reason":"Packaging torn"}}

Relative to preview, the first commit added one document, one stable line, one confirmation event, one stock entry and one receipt, plus one loss record. Both later observations returned the same rows. Each query by request or target returned zero payments and zero corrections. [Pending feedback](visual/loss-lost-feedback-lost.png) · [Original page](visual/loss-lost-original-page-recovered.png) · [New process](visual/loss-reopen-after-reopen.png) · [Lookup unavailable](visual/loss-unknown-lookup-unavailable.png)

### Follow-up disposition and stale correction

The GUI first recorded a pending loss under `LOSS-001004` / `5cea99f1-d0e6-414d-9112-51a9da8e38f7`. The follow-up “Delivered to recycling” used `fb30da10-8e6a-451b-8a95-ad313ac83e74`. The event sequence was REGISTER_LOSS, DISPOSE. D2 advanced from 4 to 5, W/S stayed 8/5, and the ledger retained one W −2 movement at D2 4, one loss record, zero corrections and no additional money. [loss-dispose](registrations/loss-dispose.log)

The independent JUnit case opened LOSS-AUDIT, request `475a1fe9-0bac-42a3-afaa-ef77d9668123`, disposed it with request `d879ea12-28c0-4006-960e-5c033244c9bf`, and previewed an administrator correction. A manager reversed the original loss with REV-AUDIT / `00aad284-b4f3-4cd2-bf67-a4b18e94a984`. The stale correction `3583d420-e739-497a-a524-f7fb232f2023` was then refused both at preview and confirm. Before and after refusal the database contained zero corrections and eight stock rows, with W/S 10/5 and D2 6. The scoped query found no receipt for the rejected key. See LossCorrectionAuditTest in the Surefire XML and the original request/ordinal values in verification.log. [Candidate archive](acceptance.zip)
