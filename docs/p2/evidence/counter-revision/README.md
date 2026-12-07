# Windows counter revision verification

Windows local review candidate, 7 December 2026. Source and test drivers `927fe44677118e5582705a175f0b171beb1a1976`. Packaged desktop `supermarket-management-2.0.0-jar-with-dependencies.jar`, SHA-256 `EE9933F45CC36B75D31298F997560831DB04C0099D3FC24276187371D0326C6D`. All 33 GUI process logs printed the SHA-256 above. Both local review launchers check the file against it before opening. The operator's local review is pending.

The worktree started at `188296df5c379c2f65eccae034034447a54bbf69`. The shop-practice changes already present were recorded separately at `70e658ccf1531755f0b446c6a710d4a74d82e390`. The previously reviewed JAR hash was `041E345EDEC9974FD4B4AFEEACDD1860F5FA1F1C29D4CA4F8C33AB10798CCDF6`. The four earlier concerns came from code inspection. The observations below come from the revised executable.

| Windows GUI exercise | Independent stores | JVM stages | Passing checks | Failed stages |
| --- | ---: | ---: | ---: | ---: |
| Contending counter claims | 8 | 9 | 180 | 0 |
| Financial evidence and physical handover | 7 | 14 | 121 | 0 |
| Live checkout search and stock | 7 | 7 | 87 | 0 |
| Saving a whole draft photo set | 1 | 3 | 98 | 0 |

The Windows 11 build used Microsoft JDK 17.0.8, Maven Wrapper 3.3.4, Maven 3.9.11 and embedded Derby 10.16.1.1. The Wrapper ran 314 JUnit cases (228 P1 and 86 P2). Failures, errors and skipped cases were all zero. The GUI used 33 fresh JVM stages, 23 independent stores and 486 passing checks. The two-counter contention cases open two signed-in desktops with separate Store handles and actual JDBC connections in the same embedded Derby JVM. Setup and other-counter stock changes use the normal application services. Each checkpoint reads the file store through a separate JDBC connection. A second operating-system process opens the same store only after its previous process closes. The final export includes the original request, actor, version, target, response and global commit ordinal for each fixture. [Stage list](stages.csv) · [JUnit by class](junit.csv) · [Original evidence](windows-results.zip)

## 1. Two counters before any money or goods change hands

Both clerks opened their own approved version 2. In the ordered cases, the first clerk double-clicked before the claim returned. In the simultaneous cases the two buttons started independent background workers and both reached a gate before either entered the claim transaction. The GUI recorded both desks at that instant, then recorded the settlement separately.

| Independent starting point | Before either clerk handed anything over | After the winner confirmed |
| --- | --- | --- |
| Same original line `SL-COUNTER-A`, one unit / 8.00 remaining | One clerk could actually refund 8.00. The other saw the specific original-line shortage. Book entitlement remained one unit / 8.00. | One −8.00, one unit redeemed, one disposition, one receipt. Remaining entitlement 0 / 0.00. No warehouse or shelf return. |
| Two original lines, one replacement on shelf, barcode `03062002` | One clerk could collect 2.00 and issue the item. The other saw the shelf shortage. Book shelf 1, reserved 1, available 0. Checkout could not use it. | One +2.00, one shelf −1, one redemption and one receipt. The other original line remained at 1 / 8.00. |
| A multi-line claim, two admissible claims, explicit release and process restart | An insufficient second item left no partial holds. Two fully supported cases could both enter handover. Explicit release admitted the other clerk. Closing the window retained the claim across restart. | Claims cleared as a group on release or settlement. Replaying the settlement returned the original receipt with unchanged ledgers and D2. |

At the pre-handover checkpoint, payment, booked stock, redeemed entitlement, posted disposal and settlement receipts each had a zero increment. The counter tab hides unrelated draft controls, and its handover notice identifies the active application. The two screen captures below show both desks before settlement in the same simultaneous shelf case. Ordered quota settlement: AS-COUNTER-A, clerk.a, key `de38e2f6-a6bb-4ed4-9dd9-cea11b566d4b`, receipt #130. Simultaneous shelf settlement: AS-COUNTER-B, clerk.b, key `c231dfdb-149e-43ca-8e71-b8243de51db9`, receipt #131. [Desk A](screens/counter-a.png) · [Desk B](screens/counter-b.png) · [Cashier availability](screens/available-zero.png) · [Claims and ledger checkpoints](competition.csv)

## 2. Checking the original settlement and the physical handover

The original approved difference was 2.00. A second manager session changed the replacement price from 10.00 to 11.00. The application checked the original request without re-pricing the earlier handover. With reliable evidence and the original clerk's explicit no-handover declaration, both the never-started and rolled-back cases released all holds without posting business effects. A persisted, released payment key stayed traceable and could no longer settle. The revised version required approval at +3.00.

A lost response returned the one original +2.00 receipt after reopening. Goods already handed over could be recorded once at +2.00 without repeating the exchange, including interruption before preparation and after a durable intent. A recorded declaration of delivery survived a failed recovery write and excluded release. A failed evidence read offered another lookup. A different clerk could not release the case. Opposing decisions from two sessions and a stale release from an earlier claim were also exercised. Actual concurrent result: release=true, confirm prior handoff=false. Original keys, versions, cash, retained holds, receipt ordinals and post-restart outcomes appear by case. [Seven release and recovery cases](release-results.csv)

## 3. Current stock and new products on the open checkout page

For non-promoted barcode `00073451`, the first search showed W/S 3/0. The manager transferred three units. The original checkout page's suggestion list and Find then showed W/S 0/3 and quoted one unit at 3.50. Browsing and quoting changed no ledgers. A separate completion left shelf 2 and posted one +3.50 and one shelf issue (sale `SALE-20261207-1006`, request `6316096b-792b-40f6-9a80-7b05c0d0668a`, receipt #7).

After a peer took the last unit, selecting it again showed zero. Confirmation of the earlier quote reported a shelf shortage and added no sale, money or movement. With one unit still on the shelf but reserved, checkout showed both shelf 1 and available 0. A product created and stocked after the page opened was available by its full leading-zero barcode and Chinese or English name. In both interface languages, Chinese text, pinyin, full barcode, deletion, browsing and Esc preserved the explicit choice and prior basket line of two. Accepting another item cleared the provisional quantity. Search used actual Windows keyboard and mouse events; composition inside a specific installed IME was outside this four-item exercise. [Checkout ledger observations](checkout-ledgers.csv)

## 4. Saving all draft images and details

Clerk A used original line `SL-SHOP-05` and draft `AS-20261207-1093`. The previous saved version without image rows opened normally. Selecting two originals left version 2 unchanged; saving the image-only edit twice produced one saved version 3. Both upload copies were moved. The next JVM reopened the two originals in order. Removing A and saving left B in version 4. A forced rollback during a combined reason and multi-image change preserved the entire preceding saved version. Loss of the success response plus an unavailable first lookup offered the original save lookup. Recovery found version 5 with B/C. The manager read B/C in submitted version 6. A later submission contained B/A in version 9. Version 6 still returned B/C with its original hashes. Selection, save, reopen and submission each had zero increments to the case's cash, redemption, stock, disposal and settlement receipts.

| Input file | Input SHA-256, also computed independently from the reopened BLOB |
| --- | --- |
| A, refund-new.png | `6B9571E7ECA597CD8C43794F383C8DE03837ED3AF7AC854DA4C5BF3DD086F058` |
| B, swap-new.png | `6AB8D68F37147D56F6FF60ADCE19461E1065513DEF1FE38F559708443FBCD2C1` |
| C, refund-pending.png | `347C2EEA56E71732FBB5743241EA2C97D6CC0DF54ADAF8BD9B4EFEA16D81D5F6` |

The manifest identifies 90 desktop screenshots and 3 distinct upload originals. Working copies moved or reopened by the driver are listed separately. The screenshots linked here repeat files from the archive. [Selected before save](screens/draft-pending.png) · [Original reopened](screens/draft-reopen.png) · [Input and BLOB hashes by version and slot](draft-image-comparison.csv) · [Image manifest](image-manifest.csv)

## Reopening stores created with the reviewed schema-5 JAR

A separate compatibility run opened fresh copies of genuine schema-5 stores created by the previously reviewed executable. With no financial intent and with a durable rolled-back intent, the original clerk could explicitly release an undelivered handover or record the already completed exchange exactly once at +2.00. A legitimately replaced financial key remained usable for the already declared delivery. A deliberately inconsistent key offered only further lookup and retained the hold. Migration changed no business ordinal. The old image-less draft reopened, and both the original and replacement cup retained their English and Chinese product names and units. The six independent branches passed 72 assertions. The process logs, probe sources and old fixture records are under `migration/` in the original evidence archive.

## Reproduce on Windows

Use JDK 17 and the repository Wrapper with its normal dependency cache. From the recorded source and test commit:

```powershell
.\mvnw.cmd -B --no-transfer-progress --offline verify
.\scripts\verify-counter-revision.ps1 -ExpectedHash 'EE9933F45CC36B75D31298F997560831DB04C0099D3FC24276187371D0326C6D' -OutputDirectory D:\Temp\p2-counter-recheck
```

The second command checks the actual executable bytes and requires a new output directory. To test a rebuilt JAR, calculate its own hash and record it as a distinct build. The file named `run/jdbc-requests.jsonl` inside the evidence archive contains the separate post-run export from all closed GUI stores. Each case's decision-point readings, including rejected requests, are in its individual stage log. Windows launcher evidence shows two login windows, with the second surviving closure of the first.

The first integration build (source `f00e13d04898bd7ff7b31073a82ad3b9dc7470ab`) had one failure and one error among 310 JUnit cases. One fixture attempted to consume protected shelf stock; three invalid quality-pair cases also shared quota that now legitimately remains held after a refusal. The current tests keep distinct starting stores, check the refusal, and verify that contradictory stored evidence allows only another lookup. Development-only shop bootstrap and schema-5 recovery findings were corrected before taking these results. A subsequent screenshot on 9641c13c showed an unrelated draft heading and an old payment notice beside the correct claim. The final code names the current claim, with explicit GUI assertions for that header and notice. The local review launcher was also exercised through its actual Windows entry point after replacing an unavailable PowerShell hashing command with the .NET SHA-256 reader. The historical freeze remains `p2/windows-freeze-20261207`. No remote publication occurred.
