# Shop practice cases

Start **run-demo.cmd** from the project root. The window title identifies the shop practice database. On first launch the store takes the business date in Asia/Shanghai. In the numbers below replace `DAY` with that date as eight digits. Search for the short reference or use the exact reference in either interface language. Reopening the same directory continues the same business. Each new practice directory starts its own 30-day voucher window. All files in this index are also bundled in the executable.

| Account | Password | Where to begin |
| --- | --- | --- |
| manager.demo | DemoManager26 | Inventory → Goods receipts, Promotions, or After-sales → Review and counter |
| clerk.a | DemoClerkA26 | My corrections, After-sales, and personal payment lookup. Owns the six practice sales and the completed refund |
| clerk.b | DemoClerkB26 | Personal payments, including the original seeded sale of two Qingwan cups |
| clerk.trial | DemoTrial26 | Personal payments initially empty. Available in the shop practice store |
| admin.demo | DemoAdmin26 | Product/category configuration and storewide history |

## Goods receipts

| Exact reference | Account and first action | Initial contents |
| --- | --- | --- |
| RCV-DAY-6101 | Manager, open draft and add a delivery image | 1 line, no images, Riverleaf pocket tissues ×3 |
| RCV-DAY-6102 | Manager, open pending review, select another line and read the three sheets | 24 products. Quantities follow sheets [1](receiving/long-1.png), [2](receiving/long-2.png), [3](receiving/long-3.png) |
| RCV-DAY-6103 | A, open My corrections, count two packs, replace original, save, then submit | Returned to A, 3 packs on the [original slip](receiving/packing.png). Choose the [two-pack recount](receiving/recount.png) |
| RCV-DAY-6104 | Manager, check the resubmission | Same document, A's note and two-pack slip, awaiting approval |
| RCV-DAY-6105 | Manager, read the approved receipt in history | 3 packs, original slip and warehouse entry |
| RCV-DAY-6106 | Manager, open pending review | 1 line, 3 packs, no image |

The original retail packaging names, units, barcodes, and opening stock for the 26 extra products are in the [catalog](catalog.tsv). Receiving and completed transactions affect some of those opening balances. Images in submitted versions can be viewed from the database after moving the input files.

## After-sales at the counter

Every row starts with a separate sale of two Pebble Cove stoneware cups at 8.00 each. The product barcode is `00183023`. The travel tumbler is `00183024` at 10.00. The picnic cup is `00183025` at 6.00. Use the personal receipt or the stable original line exactly as written.

| Sale | Original line | Application at initialization | Image |
| --- | --- | --- | --- |
| SALE-DAY-6201 | SL-SHOP-01 | AS-DAY-6301, refund submitted, awaiting manager | [First return](after-sales/refund-pending.png) |
| SALE-DAY-6202 | SL-SHOP-02 | AS-DAY-6302, exchange approved, awaiting clerk A | [Approved exchange](after-sales/swap-approved.png) |
| SALE-DAY-6203 | SL-SHOP-03 | AS-DAY-6303, refund completed by A, −8.00 | [Completed return](after-sales/refund-completed.png) |
| SALE-DAY-6204 | SL-SHOP-04 | AS-DAY-6304, exchange completed by A, +2.00 | [Completed exchange](after-sales/swap-completed.png) |
| SALE-DAY-6205 | SL-SHOP-05 | Unused voucher for a new refund | [Return to upload](after-sales/refund-new.png) |
| SALE-DAY-6206 | SL-SHOP-06 | Unused voucher for a new exchange | [Exchange to upload](after-sales/swap-new.png) |

1. As A, start a case, read the exact voucher, enter one unopened item and the actual destination, select the indicated image, preview and submit.
2. As the manager, open the submitted version, inspect the evidence and estimate, then approve or give a decline reason. The original line should still have 2 units and 16.00 available.
3. As A, open the approved case and begin the counter handover. For the refund, hand back 8.00 then confirm the actual refund. For the exchange, use one travel tumbler, take the 2.00 difference, then confirm the physical exchange. Initially three travel tumblers are on the shelf. Complete the fresh example before settling the previously approved exchange if comparing 3 → 2.
4. Reopen the original case and original line. The expected remaining entitlement is 1 unit and 8.00. Check the signed payment, clerk, approval, outgoing shelf movement and recorded destination. Use a separate fresh store for a cheaper replacement or a same-item quality exchange.

## Checkout, activities and financial history

* Search for pocket tissues in Chinese, English, full pinyin (`zhijin`), initials (`zj`), or use `00183001`, `00183002`, `00183003` for exact scans. Try the keyboard and the mouse, then change the search with an existing basket line.
* At initialization HOUSEHOLD90 applies to Household, NEXT-STORE90 begins on day +31 and PAST-SNACK80 ended on day −2. In a fresh store use Riverleaf pocket tissues (4.00), Riverleaf dish soap (10.00) and Orchard Bay mango juice (6.00). With one each the expected amount is 18.60. Change activities on independent practice copies to compare dynamic snack, drink and whole-store scopes.
* As A, look up an original sale and the completed refund. As B, use `SALE-DEMO-01` to review the 16.00 payment. As trial clerk, refresh, enter a blank, unknown or other clerk's number, then open Checkout. Exercise genuine interrupted payments separately.

These are sample definitions and observations to verify in the authorized test phase.
