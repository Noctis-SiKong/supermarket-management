# Windows desktop revision and review

The tested source and test drivers are at `5294b52bc7d1f5c9e9f74003f847fcef03d9efc6` on `p2/development`. The Windows executable assembled from the clean checkout has SHA-256 `7E9C1F7844A8E1FF3106C6180B4DF61DE1B77BEAD39F4945522B05299192622A`. All current results below use that executable. The previous executable was `DB8E782ABDB6D8AF00AE59137A24BFE27AAF5ECA553A7870930508E1A819FBD2` from `1eaf7d26051159aefd0522f0419564fd8dacbf0a`. The intervening commits `30019ea8` and `b18fc2e1` archived evidence and review feedback. [Previous candidate](../correction-current/README.md)

## Eight desktop changes

| # | What staff could see before | Operation and observed candidate result |
|---|---|---|
| 1 | Label-plus-input groups centered adjacent buttons above the input. The wide navigation also sat above the logo center. | At 125% scaling the wide receipt quantity and action centers changed from an 11 logical pixel offset (about 14 physical pixels) to the same center. The wide navigation offset changed from 5 to 0. The packaged role walkthrough records both input and button bounds, wrapped actions, focus and pressed states. The original-image action shares the preview caption, with the image status beside it. Its disabled, newly selected, saved and paged states are recorded. |
| 2 | Narrow inventory forms required horizontal scrolling or cut off the rightmost actions. | Dragging 1160 × 780 → 740 × 690 → 1160 × 780 switched shelving, opening, loss and reversal fields between columns and a vertical stack. The forms retained the entered facts, selection and valid preview. The inventory probe visited controls by scrolling vertically and checked the accounting before and after. The product catalog and expanded translation fields use the same available-width behavior. |
| 3 | Empty previews consumed space needed for recent operations. | In the paired wide shelving sample the gap between the action and recent selector fell from 78 to 34 pixels. A total of 35 of the selector's 35 pixels were visible after the change, versus 6 before it. The opening sample fell from 223 to 34. Valid previews show W/S. A shortage or edited quantity disables the old confirmation. Clearing either form removes the result area. |
| 4 | The first authorized list candidate could appear in the number box on a desk with empty cards. | Browsing the list, changing its filter and switching tabs kept the unopened desk empty. Explicitly opening a receipt bound its number, lines, ticket version and actions. Register delivery opened a distinct unsaved form. Independent JDBC observations compare documents, images, movements, payments and D2. |
| 5 | A compact sequence conveyed little information when spoken or handed to another operator. | The public number uses the localized business type, Shanghai registration date in YYYYMMDD and a store-unique sequence. An administrator opened a document chosen by a manager using only its copied number. History, a movement source and a new JVM resolved the same stable line. Previously issued originals, aliases and demo vouchers remain usable. The final number handoff log names both same-day deliveries, the copied number and original line. JUnit covers concurrent and year-boundary allocation, migration, replay and scope. |
| 6 | The narrow unselected status was 14 pt on the lines tab and 13 pt on the ticket tab. | Both empty states use matching font, insets, fill, foreground and centered text. Microsoft YaHei UI covered both languages on the tested Windows installation. HarmonyOS Sans was absent. The style context requests Microsoft YaHei UI and Java supplies its logical font fallback. No external font installation is required. The closed English receipt queue and after-sales type selector were also measured after switching from Chinese. The option text is visible at both widths. Dense after-sales, history and reconciliation tables reserve space for the actual translated headings. Staff can scroll the table to the last entitlement column or hover to read an authorized clipped value while the surrounding form stays put. System-generated notices retain both renderings of the public number across a language switch. The Chinese pending badge retained 14 pt and 63 × 27. |
| 7 | The Swing file chooser's system-generated places and shortened location names were difficult to distinguish. | The chooser labels the current folder, common places and drive roots and obtains locations from the running system. Staff can paste a complete path or use the mouse across directories. JPG and JPEG adds, PNG replacement, invalid input and cancel were exercised. The controls follow the application's language. A successful selection is marked as awaiting save. Restart and BLOB readback establish which original was actually saved. |
| 8 | Clicking New promotion on an empty form gave little visible feedback. A dirty form could lose changes. | The editor now shows the new, unsaved state and identifies the promotion code as its first field. Keep editing preserves the draft. Explicit discard clears it. The Derby sequence remained at 3 until the two independent saves advanced it to 4 and 5. A new JVM loaded both saved offers. The existing stale-configuration and original sale snapshot tests also ran. |

[Same-size before/after captures](comparison/index.html) · [Comparison paths and digests](comparisons.csv) · [Actual page and dialog walkthrough](page-walkthrough.csv) · [Control measurements](geometry.csv) · [Raw stage logs and screens](acceptance.zip)

## Packaged business and layout regression

| Route | Observed result | Raw stage or account |
|---|---|---|
| AC01 and continuous grading | Approved demo cloth reached 6/0. Two packs posted one +8.00 payment. The new JVM opened the same sale and clerk, tissue stock was 10/3, and four packs were refused. | `workplace/grading` |
| AC02 | Independent corrected-quantity and note-only stores preserved 5/0 until approval. Corrected receipt reached 7/0 once, note-only reached 8/0 and shelving two produced 6/2. | `inventory/cloth`, `inventory/no-image`, `corrections/` |
| AC03 | Applied the better of 20.00 and 27.00 and allocated 3.34/3.33/3.33. Both entry orders used exchange credit first, followed by the refund, with no additional effect after the allowance was exhausted. | `sales/ac03-*` |
| AC04 | The prepared, rolled-back, committed-with-lost-reply and temporarily unverifiable cases reconciled under the original request rules. The grading cup exchange collected +2.00 once. Its original line retained 1 unit / 8.00 and the replacement cup had 2 on the shelf. | `workplace/no-intent`, `rollback`, `lost`, `pending`, `changed`, `grading` |
| AC05 | Exact-line and whole-sale vouchers, distinct reads, same-key replay, failed logging and draft cancellation retained the authorized scope. | `sales/ac05`, `workplace/audit-cancellation` |
| AC06 | A later warehouse deduction blocked the whole receipt after restart. The clerk lacked authorization. Reversing the shelf transfer and then the receipt returned both products to 0/0 with paired movements. | `inventory/reversal` |
| AC07 | Language switches preserved the form and operator. A new process started in English. Stale product and promotion forms were rejected as a whole. History retained the original transaction price and offer. | `workplace/language`, `workplace/offer-conflict`, `inventory/product` |
| Independent workday | 0/0 → 2/0 → 2/0 → 6/0 → 3/3 → 3/1, with exactly five movements and one +8.00 payment. The next transfer of four and sale of two were refused without accounting changes. | `business-routes/` |
| Opening and loss response recovery | The initial post, same-page lookup and new process agreed on the original and its successful receipt. Opening remained 13/5 and loss 8/5, with one respective +3 or −2 and no payment increment. | `stock-recovery/opening-lost`, `stock-recovery/loss-lost` |
| Protected correction | Refresh, unavailable target, current-number lookup, language and width changes preserved the same slot, unsaved B, note and raw input 0017. Applied row was 2. An independent connection still read v3/3/A. Save produced v4/2/B. Resubmission kept 5/0. Approval and replay left 7/0 with one movement and no new payment. Version change, revoked permission and failed verification were separately exercised. The [independent observations](receipt-ledger.csv) identify the exact original line, returned/saved BLOB digests, money rows and commit sequence at each step. | `desktop/receipt-picker`, `corrections/` |
| Protected layout | The 6-line threshold, 30-pixel long rows, 2/8 footer gaps, 317/176/139 narrow Chinese columns and status badge were checked. The checkout stayed in two columns. Wide approval actions remained centered beneath the image card. Narrow actions remained left aligned below the fields. Original-image paging, zoom, fit, 100% and returning to the selected item also passed. | `desktop/receipt-layout`, `inventory/image-layout`, `inventory/brand-review` |

## Counts and reproduction

The Wrapper exited 0. Surefire ran **291 tests** (228 P1 and 63 P2), all of which passed. Failures, errors and skips were zero. The packaged runner exited 0. The corrected historical total is **3,858 named checks** across **123 stages** on **93 file databases**. Of these stages, 122 exited 0. The injected termination before financial intent persistence returned the expected native exit 43. Its new-process reconciliation passed. The independent business store and readbacks are listed separately.

The offline recount read the native execution manifest and every stage log from the original ZIP (SHA-256 `D8E183AFB5E86909D5019714005915211EAC584274446F54E0C6B4EFA1CFA1F4`). In CSV lines 119, 121 and 123 the three `image-prepare` processes each recorded three checks: sign-in, product save and absence of a committed replacement v2. Each also printed two receipt-request rows containing `REQUEST_KEY`. Those rows remain in the raw logs as accounting evidence. Excluding them reduces the historical total by six. The interrupted `fault-no-intent` stage recorded four named checks, including its asserted database snapshot.

From the project root, this command reads the archived logs and prints the counts and native exits. To write the seven-column stage index to a separate file, append `--csv <output.csv>`. The script uses the driver's recorded total where available and recognizes the individual assertion messages emitted before an interrupted stage. [Recount script](../../../../scripts/summarize-p2-gui.py)

```powershell
python scripts/summarize-p2-gui.py docs/p2/evidence/desktop-revision/acceptance.zip
```

The final GUI image index contains **504 screen captures** and **105 input receipt images**. Intentionally invalid inputs are counted separately (1). The walkthrough identifies the observed frame or dialog for each of its 504 captures. The historical comparison images and copies in the gallery are outside those counts.

[Individual JUnit results](junit-cases.csv) · [GUI stages, fixture, PID and native exit](gui-stages.csv) · [Image files, use and SHA-256](image-manifest.csv) · [Windows environment](environment.log) · [Independent business accounts](routes.md)

The raw archive contains the Surefire XML/text, build and GUI command logs, pre-revision Windows captures, intermediate diagnosis and the final GUI evidence. Its `gui/` directories correspond to the stages above. Inputs for the receipt tests are inventoried separately from interface captures. The comparison gallery references copies for convenient viewing. The role walks and special operations used the identified JAR. Developer observations from inspecting the actual captured screens are recorded in `walkthrough/developer-observations.md` inside the raw archive. The narrow inline notice may abbreviate a long message. The number field and receipt heading expose the complete identifier.

In a clean Windows checkout with Java 17 and the populated Maven repository, run the following from the project root with the existing Wrapper. The environment file identifies the exact JDK, Maven, Derby and cache location.

```powershell
.\mvnw.cmd -B --no-transfer-progress --offline verify
.\scripts\verify-p2.ps1 -Offline -Gui -LauncherOnly
.\run.cmd --db "target\new-designer-review\store"
```

For an isolated repetition of the newly added desktop stages use `scripts/verify-p2-gui.ps1 -Suite Desktop -Offline -SkipBuild` after verify. The independent business runner, its second JVM and the independent readback commands are in `business-routes/` inside the archive. Roles and grading credentials are in [PRD §2.1](../../Project_PRD.md).

## Review status

The previous overall human assessment belongs to the December 7 review of the earlier executable. The candidate is ready for the chief designer to reopen the recorded problem states at 1160 × 780 and 740 × 690 on Windows at 125%. The consolidated user review follows that check. Neither review has been attributed to this package without a reviewer's own observations.

