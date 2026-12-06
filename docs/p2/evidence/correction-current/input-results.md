# Opening the receipt already being corrected

The Windows desktop checks used commit `1eaf7d26051159aefd0522f0419564fd8dacbf0a`, JAR SHA-256 `DB8E782ABDB6D8AF00AE59137A24BFE27AAF5ECA553A7870930508E1A819FBD2`. Clerk A worked with item `82000002` in an assigned correction round. The test clicked **Open receipt** with the original number already present in the field. Each query was paired with an independent serializable Derby read.

## The same button on the previous and revised packages

The earlier audit's `PASS open-current` recorded normal completion and printed the values after the click. Running the new assertion against the previous JAR (`6DB2DFA3A1D9B27FF92E4A514EB3FD01D3397CA81706AA1B9FDB0176FBC04157`, source `97ab5c49`) returned **exit 1**. In that independently recreated case, `RCV-001003` / `RL-001004`, slot `IMG-49133f98-a940-4996-95cb-9b290d20b553`, stayed at v3 and D2 7 in Derby. The first same-number open after refresh changed the screen from 2 to 3, restored the original explanation and showed saved A. The unchanged ledger passed its comparison. The assertion on the operator's actual form failed. The prior stage's log and screenshot are under `prior/red/` in the [raw archive](acceptance.zip). [Previous package immediately after the button](screens/previous-after-open.png)

On the revised JAR, both same-number opens retained 2, the complete explanation “已逐件复点，实到 2 件”, the original selected product, line and image slot, and the marker “已选择，待暂存”. The probe compared the selected slot’s source bytes with the input file byte for byte. It also checked a printed colour marker on the rendered thumbnail and in the open original viewer. The independent connection still found v3, 3, “已按送货票逐项登记” and saved ticket A. The manager's separately authenticated receipt service session still read the last submitted 3/A. The fetched byte digests were A `a7870973a4b1e08d071bb79d949ba06f3c0c7d40b5a78cb11b8c4bc35016fc07` and B `c8ba7f8c0c45b6414c7b9734ede533070340e178719a118e5d6fec975cf3beec`. [Revised package after the same button](screens/current-after-open.png)

Only **Save draft / correction** created v4 with 2, the clerk’s full new explanation and version 2 of the existing image slot. A fresh JVM opened the same file store and verified the original line, note, saved marker, thumbnail and B bytes. The corresponding read-only ledger matched the snapshot taken just after saving. The same-number submission at v5 kept W/S at 5/0. The manager's approval at v6 posted one W +2 on the original line, reaching 7/0. A desktop lookup followed by an approval service call with the original key returned the original approval receipt. The replay added zero inventory movements or payments and kept the commit ordinal. The manager also read ticket A from slot 1 of submitted form v2. [Saved ticket B after restart](screens/current-reopened-saved.png)

| Independent case | Receipt / stable line | Correction round / original attachment | Save JVM → reopen JVM | Approval request |
|---|---|---|---|---|
| `current-direct` | `RCV-001003` / `RL-001004` | `RV-32c1dc72-ce18-4edd-b957-cb62ba793bde` / `IMG-82b374f8-eeb1-4bed-8208-49b9cce8c343` | 61308 → 73872 | `c16e6316-ef14-43c5-9c7c-f066e8a40878` |
| `current-after-refresh` | `RCV-001003` / `RL-001004` | `RV-509894c2-cf55-46db-8e4d-f5c1c5d32e3b` / `IMG-262e5081-de2f-4a17-8119-051c17a80b9a` | 101872 → 75232 | `adb229cb-d6c9-48c5-ba4a-7eadae0b8493` |

In each case, D2 before querying, after the repeated opens, after save, after resubmit, after approval and after replay was **7 → 7 → 8 → 9 → 10 → 10**. The comparison covers document status and version, saved line quantities and note, image slots and BLOB digests, review rounds, events, intents and receipts for the document, source-linked inventory movements, both item stock balances, the store-wide payment count and signed sum, and the global commit ordinal.

## Seven stages on five independent file stores

The seven stages below completed 168 named checks. Each pair of save/reopen stages shares its own file store. In the archive, `gui/corrections/<case>/correction-<stage>.log` contains the observations. For the two restart stages, `<case>` is the save stage's case name. Each input image is named `delivery-alpha.png`, `delivery-beta.png` or `delivery-gamma.png`. The linked report screenshots copy images already counted in the desktop run.

| Stage | JVM | Checks | Observed actions and result |
|---|---:|---:|---|
| `correction-current-direct` | 61308 | 30 | Open the unchanged current number twice. The line, note, selected slot, pending marker and original B survive both reads. Explicitly save. |
| `correction-current-direct-reopen` | 73872 | 25 | In a new JVM retrieve saved B. Resubmit, approve, replay the approval, then read historical A as manager. |
| `correction-current-after-refresh` | 101872 | 34 | Refresh first, then open the unchanged number twice. Derby still contains A while the displayed original is B. Explicitly save. |
| `correction-current-after-refresh-reopen` | 75232 | 25 | In a new JVM reopen the saved B and complete the same resubmission, approval, replay and historical read. |
| `correction-current-typed` | 64872 | 20 | Leave 0017 in the input box and 2 on the line. Two same-number opens preserve both while Derby retains 3. Only Update selected applies 17 to the screen. |
| `correction-current-cancel-returned` | 100484 | 17 | After opening the current number, keep editing retains 2/B. Explicit discard restores the returned 3/A and original explanation. |
| `correction-current-cancel-saved` | 35216 | 17 | Save 2/B, then change to 1/C. Keep editing retains 1/C. Explicit discard restores the saved 2/B and its saved explanation. |

The version, round, withdrawal and temporarily unavailable read cases are reported separately in this evidence set.
