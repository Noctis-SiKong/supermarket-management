# Reopening the current correction after an access or version change

Windows ran commit `1eaf7d26051159aefd0522f0419564fd8dacbf0a` with executable JAR SHA-256 `DB8E782ABDB6D8AF00AE59137A24BFE27AAF5ECA553A7870930508E1A819FBD2`. All 18 access stages exited 0 in separate JVMs on independent file stores. They contributed 523 checks, 42 screen captures and 60 input ticket files to the full run. Each table entry below identifies a directory under `gui/corrections/` in the [raw archive](acceptance.zip). The stage log inside each directory is named `correction-<directory>.log`.

## Open the current number

At the first desk, clerk A applied a quantity of two to the returned cotton line, entered the recount explanation and selected ticket B in the original slot. Clicking **Open receipt** with the displayed number initiated the following checks. Each failed-verification case injected an exception at `RECEIPT_CORRECTION_RECHECK` and repeated the failed read once. While verification was unavailable the form concealed its lines, note and images, disabled viewing, saving and resubmission, and kept **Recheck original correction** available.

| Directory | What happened at the first desk | Saved version / D2 before and after the decisive query | JVM | Checks |
|---|---|---|---:|---:|
| `current-version` | The second desk saved four with ticket D. The first desk reported an update, withdrew the old input and required an explicit open. It then showed four, the second explanation and D. | v4 / 8 → v4 / 8 | 78932 | 20 |
| `current-revoked` | The second desk resubmitted three. The first click removed the closed round from My corrections and withdrew its form, replacement bytes and actions. Exact opening remained denied. | v5 / 9 → v5 / 9 | 109284 | 29 |
| `current-unverified` | After read access recovered, the same login restored the unchanged original round. The field still held `12`, the applied line held two and the local image was B. Derby held three and A. | v3 / 7 → v3 / 7 | 58868 | 25 |
| `current-unverified-version` | During isolation the second desk saved four and D. Recheck reported the update. Explicit reopen loaded the authorized four and D. | v4 / 8 → v4 / 8 | 80952 | 36 |
| `current-unverified-revoked` | During isolation the second desk resubmitted three. Recheck withdrew the ended round. A later assignment to A required opening the new round explicitly. | v5 / 9 → v5 / 9 | 47800 | 45 |
| `current-unverified-logout` | A signed out during isolation. After signing in again, the receipt reopened with the saved three, original explanation and ticket A. | v3 / 7 → v3 / 7 | 113236 | 25 |
| `viewer-revoked` | A opened the current number and retained local B in slot 1, then opened saved slot 2 in the viewer. The second desk resubmitted. Pressing **Previous** closed the viewer and withdrew the old form before displaying B. | v5 / 9 → v5 / 9 | 98836 | 19 |

The six `current-*` rows above contributed 180 checks, 14 screen captures and 20 input tickets. The separately listed viewer stage contributed 19 checks, two screen captures and three input tickets. The two desks in each multi-window case used separate authenticated sessions on the same embedded store.

## Verify what changed in Derby

Each comparison used a new serializable read-only JDBC connection. The snapshots included the saved form, stable lines, review round, approval and form events, per-version image slots, hashes recomputed from the BLOB bytes, requests and receipts, stock postings, money totals and the global success sequence D2. For multi-window cases the first snapshot was taken after the second desk's authorized write. All corresponding before/after read snapshots matched. Every access-stage store kept cotton at W/S 5/0, seven existing stock postings, a single pre-existing +16.00 payment and zero postings for this receipt.

In `current-version`, receipt `RCV-001003`, line `RL-001004`, round `RV-6ecd66e4-214e-439d-af0b-33cfd561960a` and slot `IMG-5b2b8fc0-7d3b-435a-b1ae-44dfa310983e` identify the two desks' observations. The second desk's explicit save advanced the form from v3 to v4 and D2 from 7 to 8. The newly opened form contained four units and “另一窗口复核，暂存四件”. Derby returned both the 2,314-byte original A at image version 1 and the 2,300-byte new D at image version 2. D's SHA-256 was `d59e7777c3db0ab005f57ff372149da1d6de9b62f18b7e4c21361557bf9f081d`. The original viewer displayed D after reopening.

In `current-unverified`, the same-session recheck restored round `RV-e34fba26-9841-4e5c-927e-b47047c51df5` and slot `IMG-845c7079-dfae-4e6f-b6b6-9802e36a84ac`. Screen and viewer showed B with SHA-256 `c8ba7f8c0c45b6414c7b9734ede533070340e178719a118e5d6fec975cf3beec`. The saved form still contained three and A with SHA-256 `a7870973a4b1e08d071bb79d949ba06f3c0c7d40b5a78cb11b8c4bc35016fc07`. The log records both failed checks and the subsequent successful readback.

In the ended-round cases, the second desk saved its own explanation and resubmitted three using the existing receipt number, reaching v5 / D2 9. When the manager subsequently assigned the receipt to A again it reached v6 / D2 10 with a different round. A then opened that new round and read the newly submitted three, explanation and A. The stale desk's open, denied exact lookup and later authorized reads had zero delta.

## Earlier entry paths on this same executable

| Operation | Directories under `gui/corrections/` | Passed stages / checks | Screen captures / input tickets |
|---|---|---:|---:|
| Refresh the list | `refresh-revoked`, `refresh-version`, `refresh-unverified`, `refresh-unverified-revoked`, `refresh-unverified-version` | 5 / 150 | 12 / 17 |
| Try to open an unavailable number | The same five suffixes with the `open-` prefix | 5 / 150 | 12 / 17 |
| Sign out after an unavailable refresh | `unverified-logout` | 1 / 24 | 2 / 3 |

The [JUnit service tests](../../../../src/test/java/nz/ac/aut/pdc/p2/CorrectionAccessTest.java) also exercised stale **save** and **resubmit**, the ended round after reassignment of the same number, direct image authority, failed verification and an expired login token. The three cases passed with zero failures, errors or skips. The [desktop probe](../../../../src/test/java/nz/ac/aut/pdc/p2/CorrectionAccessProbe.java) checked that the obsolete desk no longer offered the two write actions. The untouched-authority refresh, missing-number and B-only-number queries and explicit saves have separate entries in the [candidate report](README.md).
