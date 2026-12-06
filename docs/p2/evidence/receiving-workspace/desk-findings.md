# Receiving desk evidence

Windows Swing and Derby were exercised at `7076bb73d14a415ee2d390a6fcc645fe0651a36e` with JAR SHA-256 `40E807942FB42FCE051E2ED6888A9ABE2CC33E3138C8F08FBB3B8E331675F679`. The table identifies three distinct databases and their completed desktop processes. Document numbers are local to each fixture. The separate same-sample window comparison uses the original one-line RCV-001029 and 24-line RCV-001030 in `gui/inventory/workspace/`. File references in this report are entries inside the [acceptance archive](acceptance.zip).

| GUI stage | JVM | Named checks | PNG captures | Native exit | Raw log |
| --- | ---: | ---: | ---: | ---: | --- |
| document-choices | 116368 | 57 | 13 | 0 | `gui/inventory/document-choices/document-choices.log` |
| receipt-brand-review | 85476 | 107 | 7 | 0 | `gui/inventory/brand-review/receipt-brand-review.log` |
| receipt-image-layout | 35588 | 130 | 52 | 0 | `gui/inventory/image-layout/receipt-image-layout.log` |

After these processes closed, a separate JDBC reader opened ZIP copies of the three stores in Derby’s read-only archive mode. For every stored evidence slot it compared the BLOB length and a newly computed SHA-256 against the stored manifest. The archive includes `DeskLedgerReadback.java` and `desk-ledger.log`. The latter records the source paths, database-copy hashes, receipt event versions, original hashes, scope traces and ledger totals.

## Choosing a document before opening it

The manager received two pending deliveries on 2026-12-06. The item clue “Amberhill Orchard Cooperative Reserve Mango juice” (琥珀山果园合作社典藏系列芒果汁) identified `RCV-001003` before opening it. Qinghe tissues identified `RCV-001006`. At 1160 × 780 and 740 × 690 the English and Chinese picker each had one matching date/product row. At both widths the long name fit the 255 × 124 English cell and 255 × 86 Chinese cell through its final character. The complete original number reopened the same form, registrar `manager.demo`, version 2 and SHA-256 `4c6b58f80710cd003ab14baba7d682ba16b7d43f10d635e1fdfc392bfc0cbc72`. Choosing, switching and reopening preserved the prior ledger. See `gui/inventory/document-choices/receipts-en-1160.png`, `receipts-zh-740.png` in that directory, and its stage log.

### Reviewer and corrector saw the appropriate form version

On `RCV-001006`, the manager returned three units for a recount by clerk A. After A saved two units with the replacement, the reviewer still saw three units, the return comment and assignee, and submitted image 1 (`8d4a7f39b4c82759bbd41300d1b76e53d188ae1fa2ef8784413ac3888f2166bc`). A read two units and attachment version 2 (`1f36c371e8abf7d9db768709557d60fd138db5b9eb66c454fc27895d00f6abae`). Resubmission made the new two-unit form and replacement visible to the reviewer. Derby records event versions 2 (submit), 4 (save correction) and 5 (resubmit). The JUnit case `reviewerSeesTheReturnedSubmissionUntilTheAssignedClerkResubmits` separately checked current document version 4 against reviewer `formVersion=2`, both manager and administrator history/image restrictions, and `formVersion=5` after resubmission. Raw evidence includes `gui/inventory/document-choices/reviewer-submitted-form.png`, `junit/TEST-nz.ac.aut.pdc.p2.DocumentChoiceTest.xml` and `desk-ledger.log`.

### Other selectors and exact-number access

Recent opening and loss choices identified the registered business, date, tissue product and respective quantities of four and two packs. Clerk A’s recent transfer included its product and one pack. The foreign transfer was absent from that list and denied on exact lookup. The screenshots `opening-entries.png`, `loss-entries.png` and `my-transfers.png` are in `gui/inventory/document-choices/`.

Ordinary history showed A’s `SALE-001020` and withheld B’s `SALE-001019` on search and direct open. A’s reconciliation list displayed the posted +4.00, excluded B’s sale, and withheld an amount on an exact foreign lookup. A’s draft selector showed its status and already-obtained voucher summary. B could neither enumerate nor reopen A’s draft to disclose its lines. See `my-reconciliation.png`, `my-drafts.png` and `authorized-voucher-scope.png` in the same directory.

In the dedicated after-sales workflow the two independent reads of B’s sale produced these Derby events on draft `AS-001023`. Each authorized set was recorded before disclosure.

| Read | Request | Stored event | Disclosed original lines |
| --- | --- | --- | --- |
| Exact second line | `62a35bdb-2579-4348-88b1-bf047cbae421` | `EV-2a7cad77-d901-4fa7-b59a-394ecec2cdc9` | `SL-001018` |
| Exact original sale | `be1b3c96-0b20-41f3-8b0c-be6f20383aa7` | `EV-6a8e00c2-ff33-4811-8765-953de9728060` | `SL-001017`, `SL-001018` |

Clerk B had a priced, unsaved 8.00 return on `AS-001025` and tried to open A’s `AS-001023`. The selector restored B’s active number, retained B’s one unsaved return and its disposition, displayed the 8.00 quote and preserved B’s original grant for `SL-DEMO-01`. The refusal left these database facts unchanged: `{LAST_ORDINAL=20, MOVEMENTS=15, PAYMENTS=3, NET_MONEY=34.00, TRACES=3, RESULTS=20, EVENTS=20}`. A separate failed open of `LOSS-000000` restored the active loss `LOSS-001011`, kept the unsubmitted disposition editable, and left `{LAST_ORDINAL=13, MOVEMENTS=8, PAYMENTS=1, NET_MONEY=16.00, TRACES=0, RESULTS=13, EVENTS=13}` unchanged. See `gui/inventory/document-choices/denied-draft-original-form.png` and `unavailable-loss-original-form.png` in that directory.

## Finding branded goods and reading the quantities

The independent reviewer store kept the one-line `RCV-001032` and 24-line `RCV-001003` pending. All five supplier images in this fixture carried their registration date of 2026-12-06. The 24-line delivery included two brands of mango juice. The catalog search showed both names, and repeated “Mango juice” / “芒果汁” searches reached each in order. Brand and complete 14-digit barcode searches identified the exact physical product, retaining the leading zeroes. The Chinese and English checks at 1160 and 740 pixels compared the selected name, delivered amount and both stock values against Derby.

| English brand and product | Barcode | Delivered on this receipt | In warehouse | For sale on shelf |
| --- | --- | ---: | ---: | ---: |
| Clear Isle Mango juice | `00000082108005` | 6 bottles | 4 bottles | 2 bottles |
| Mistwood Foothills Growers Cooperative Mango juice | `00000082108014` | 105 bottles | 0 bottles | 0 bottles |

The product and barcode headings shared the text cells’ left edges, and the quantity heading shared the right edge of values with units. All 24 rendered rows, the long brand name, highlighted selection, stock captions and values were checked through both viewports. For example, the first wide Chinese capture logged header anchors of 6, 376 and 587 table pixels respectively. At the end of product lookup, language and width changes, image viewing and return, the long delivery was still PENDING_REVIEW, v2, D2 33, with stock-entry count 8 and payment-entry count 1. `gui/inventory/brand-review/brand-lines-wide-en.png`, `brand-lines-narrow-zh.png`, `brand-supplier-mango-note-zh.png` and `brand-return-to-item-zh.png` show the line, branded note and return.

## Short and long preview sizes

One through five lines use a compact 154-pixel preview. At six or more lines the wide layout uses the receipt-page height minus 202 pixels, bounded to 240–440. Below 880 pixels of receipt-page width, the long tier uses half of (page height minus 88), bounded to 200–282. The canvas takes the available image-card width. The fit preserves the original aspect ratio. Geometry below is in Swing frame pixels and will depend on window size. The image dimensions are the raster actually drawn inside the canvas.

| Window | Lines | Canvas (x, y, w, h) | Original action (x, y, w, h) | Fitted landscape | Fitted portrait |
| --- | --- | --- | --- | --- | --- |
| Wide | 1 | (695, 287, 410, 154) | (1011, 447, 94, 37) | 230 × 138 | 83 × 138 |
| Wide | 5 | (695, 287, 410, 154) | (1011, 447, 94, 37) | 230 × 138 | One image |
| Wide | 6 | (695, 272, 410, 437) | (1011, 715, 94, 37) | 394 × 236 | 253 × 421 |
| Wide | 24 | (695, 272, 410, 437) | (1011, 715, 94, 37) | 394 × 236 | 253 × 421 |
| Narrow | 1 | (41, 287, 645, 154) | (592, 447, 94, 37) | 230 × 138 | 83 × 138 |
| Narrow | 5 | (41, 276, 645, 154) | (592, 436, 94, 37) | 230 × 138 | One image |
| Narrow | 6 | (41, 276, 645, 230) | (592, 512, 94, 37) | 357 × 214 | 128 × 214 |
| Narrow | 24 | (41, 276, 645, 230) | (592, 512, 94, 37) | 357 × 214 | 128 × 214 |

On each 24-line form the 1000 × 600 and 200 × 120 images occupied the same landscape rectangle. The 600 × 1000 portrait was centered with all four colored corner marks visible. Page changes did not move the frame or the original-image action. The archive contains the actual 1-line / 24-line Chinese and English captures, including `gui/inventory/image-layout/receipt-image-wide-one-line-zh.png`, `receipt-image-wide-landscape-zh.png`, `receipt-image-narrow-small-zh.png` and `receipt-image-narrow-portrait-zh.png`.

### Review decisions at both window widths

| Lines | Window and language | Return (x, y, w, h) | Approve (x, y, w, h) | Placement |
| ---: | --- | --- | --- | --- |
| 1 | wide / ZH | (776, 532, 94, 45) | (878, 532, 147, 45) | Card center 900.0, group center 900.5, gap 33 |
| 1 | narrow / ZH | (31, 583, 94, 45) | (133, 583, 147, 45) | Inputs start at 31, next row gap 6 |
| 1 | wide / EN | (695, 532, 179, 45) | (882, 532, 224, 45) | Card center 900.0, group center 900.5, gap 33 |
| 1 | narrow / EN | (31, 583, 179, 45) | (218, 583, 224, 45) | Inputs start at 31, next row gap 6 |
| 24 | wide / ZH | (776, 673, 94, 45) | (878, 673, 147, 45) | Card center 900.0, group center 900.5, gap 33 |
| 24 | narrow / ZH | (31, 583, 94, 45) | (133, 583, 147, 45) | Inputs start at 31, next row gap 6 |
| 24 | wide / EN | (695, 673, 179, 45) | (882, 673, 224, 45) | Card center 900.0, group center 900.5, gap 33 |
| 24 | narrow / EN | (31, 583, 179, 45) | (218, 583, 224, 45) | Inputs start at 31, next row gap 6 |

Each pair was enabled, fully in view and its labels fit. Screen captures follow `gui/inventory/image-layout/receipt-review-{1,24}-{wide,narrow}-{en,zh}.png`.

## One original-image window

The page initially selected slot 2 on `RCV-001029` v2. In both window sizes the manager opened the viewer once, navigated 2 → 1 → 2 → 3 → 2, and checked the page number, enabled directions, picture identity and fit after every turn. Each source could be enlarged and reduced without resizing the window. The resizable window maximized and restored its prior bounds. Fit showed the complete source after a resize. At 100% the viewport reached all four original corners; the colored pixels were verified against the corresponding source. Each paging action performed its own authorized original read. The independent Derby byte checks for the long form are shown below.

| Slot | Original dimensions | Bytes | SHA-256 recalculated from the BLOB |
| ---: | --- | ---: | --- |
| 1 | 1000 × 600 | 80849 | `0389c35616a7afa55f2147a707b6d6558d8e56a3920148c07c6c604f6ac09763` |
| 2 | 200 × 120 | 7161 | `82587d0d0c84a6ce7cb8e3395cb96fa3b959198c34140a69b949f93bc9cdb100` |
| 3 | 600 × 1000 | 80718 | `91ebbca975a101f5a343ac8784fb3b7678ba5ddb6b911e7ca6b76a2fb66eafc9` |

Closing the viewer returned to the selected branded product on the same receipt. The measured prior table scroll was (0, 450) in the wide window and (0, 540) in the narrow window. Narrow close returned directly to the line tab; the second ticket remained selected when the image card was revisited. Before the separate revocation setup, the manager’s repeated viewing left the receipt pending at v2, D2 35, all grouped stock balances, payment rows and review count unchanged.

An image-free receipt disabled opening and a single-image viewer disabled both paging controls. An unassigned clerk could not open the assigned receipt’s image. In a separate correction round, clerk A opened the authorized original; the same round was then submitted through a second business connection. A’s next-page action rechecked access, closed the viewer, cleared the previously displayed preview and exposed no second image. The denial left the ledger, document version and ordinal unchanged. The later intentional correction commits in the terminal store are separate from the preceding read-only viewing interval.

The evidence under `gui/inventory/image-layout/` includes `receipt-viewer-wide-page-2.png`, `receipt-viewer-wide-page-1.png`, `receipt-viewer-wide-page-3.png`, `receipt-viewer-wide-back-to-2.png`, `receipt-viewer-narrow-fit-3.png`, `receipt-viewer-narrow-actual-3.png` and `receipt-viewer-return-narrow-zh.png`. The two post-change human reviews are recorded separately from these automated observations.

### Reproducing the readback

Using the JDK and packaged JAR recorded above, compile the archived source, then supply the launcher directory from the completed run, a fresh directory for the three immutable database copies, and the full tested commit. The reader rejects a different packaged hash, an unfinished stage or an open Derby lock file.

```powershell
javac -encoding UTF-8 -cp $jar -d $classes DeskLedgerReadback.java
java "-Dfile.encoding=UTF-8" -cp "$classes;$jar" DeskLedgerReadback $launcher $newOutput $commit
```
