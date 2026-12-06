# Correction form queries on the packaged desktop

Every case used its own file store. Each observation labelled JDBC opened an independent serializable read-only Derby connection, fetched the version, form, submitted lines, events, image slots, BLOB bytes, request receipts, inventory, money and successful ordinal, then closed the connection. The full observations and original images are under `gui/corrections/` in [acceptance.zip](acceptance.zip).

## What was visible and what was saved

In the three independent posting cases, A applied two units to the original cotton-cloth line, entered the full recount explanation and selected B in the original image slot. The quantity field could also hold a different, unapplied value without changing the line. Image hashes were computed again from the bytes read on the database connection. A manager separately read the three submitted units and A until the correction was resubmitted.

| Case | Original / line | Correction round and slot | Recomputed SHA-256 of image A then B | D2 before / after query / after save / resubmit / approve / replay | Approval request |
| --- | --- | --- | --- | --- | --- |
| foreign | `RCV-001003` / `RL-001004` | `RV-79bfc6c3-c3c0-44ec-acb6-14e3e6558b0a` / `IMG-a4f86fef-1d15-43c4-aa1e-c8e3c779976d` | `a7870973a4b1e08d071bb79d949ba06f3c0c7d40b5a78cb11b8c4bc35016fc07`<br>`c8ba7f8c0c45b6414c7b9734ede533070340e178719a118e5d6fec975cf3beec` | 10 → 10 → 11 → 12 → 13 → 13 | `c7533c54-1363-4fea-bd90-4b32e32cad2b` |
| missing | `RCV-001003` / `RL-001004` | `RV-cad573e4-d058-4133-bd19-3b4de38ea458` / `IMG-4cb5af88-e944-4b33-b8f5-d0f5fc20a9c8` | `a7870973a4b1e08d071bb79d949ba06f3c0c7d40b5a78cb11b8c4bc35016fc07`<br>`c8ba7f8c0c45b6414c7b9734ede533070340e178719a118e5d6fec975cf3beec` | 7 → 7 → 8 → 9 → 10 → 10 | `ac34e285-edb1-42dd-8483-34fd002b43eb` |
| refresh | `RCV-001003` / `RL-001004` | `RV-f51c37f1-0528-4573-95f4-06cefbc40d9e` / `IMG-3466197b-4135-4006-99a9-0e5d1dd65fdf` | `a7870973a4b1e08d071bb79d949ba06f3c0c7d40b5a78cb11b8c4bc35016fc07`<br>`c8ba7f8c0c45b6414c7b9734ede533070340e178719a118e5d6fec975cf3beec` | 7 → 7 → 8 → 9 → 10 → 10 | `30578aa2-b12d-409a-ab57-e873037640a0` |

[Before refreshing](screens/refresh-before-query-unsaved-B.png) · [Refresh while B awaited save](screens/refresh-after-query-unsaved-B.png) · [Refresh case after explicit save and reopen](screens/refresh-reopened-saved-B.png) · [Unknown-number refusal](screens/missing-after-query-unsaved-B.png) · [Unknown-number case after save](screens/missing-reopened-saved-B.png) · [Restricted-number refusal](screens/foreign-after-query-unsaved-B.png) · [Restricted-number case after save](screens/foreign-reopened-saved-B.png) · [Every JDBC observation](correction-ledgers.csv)

The saved correction at version 4 contains two units and image B. The stable submitted line and the manager’s submitted-form view still show three units and image A until resubmission. At version 5 the same number is pending review at 5/0. Approval at version 6 posts one warehouse +2, reaching 7/0. Replaying that approval returns the original receipt. Each independent case recorded zero new money entries.

## Refusals, cancellations and concurrent windows

| Operation | Observed result | Stage suffix under `gui/corrections/` |
| --- | --- | --- |
| Refresh twice with un-applied text | The quantity editor retained `0017`, the selected grid line stayed at two and the saved form stayed at three. Only Update selected put 17 on the in-memory line. | `typed` |
| Missing number and B-only number | Both languages gave the same refusal for either number, named A’s current receipt and restored that number in the field. The actual refreshed chooser excluded B’s receipt. No document changed on lookup. The explicit save changed A’s original only. | `missing`, `foreign` |
| Continue editing and discard | Continuing preserved the text, quantity and local B or C image. Explicit discard restored the returned 3/A or the latest saved 2/B in that round. Neither answer posted an event, moved stock or changed D2. | `cancel-returned`, `cancel-saved` |
| A resubmits in a second desk window | Both lookup entry points withdrew restricted content and disabled the old actions. An exact link to the closed round disclosed nothing. A new assignment reopened only its authorized version. | `refresh-revoked`, `open-revoked` |
| A saves a newer version in the same round | Both entry points withdrew the old editor, reported the update and required an explicit reopen. The four units and explanation saved at the second desk were retrieved. The old input did not replace them. | `refresh-version`, `open-version` |
| Verification unavailable, then restored | Both entry points hid restricted content and disabled reads and writes. Retry restored the pending local image and inputs only on the same login, receipt, round and version. The separate revoked and updated branches withdrew the old edits. | `refresh-unverified`, `open-unverified` and each one’s `-revoked` / `-version` fixtures |
| Logout or page turn following withdrawal | A fresh login exposed only the saved form. Paging from an already open original viewer after withdrawal closed the viewer and cleared the old editor. | `unverified-logout`, `viewer-revoked` |

The [stage index](gui-stages.csv) gives the exact log and process for each branch. Full JSON in the raw logs retains all original IDs, image versions, request keys, actors and event snapshots.
