# Cash desk and voucher acceptance

## Settlement preview under the new desktop theme

At 1160 × 780, the first preview showed the refund total while the items table exposed only its header. The reviewer of these captures was the development assistant. The corrected view displays the exchange, refund and replacement in separate rows and shows their amounts above the confirmation control. [Before the correction](modern/before-aftersale-preview.png) · [Corrected preview](modern/repaired-aftersale-preview.png)

In the focused desktop check, clerk A settled draft `AS-001010` against B’s original line `SL-THREE`. The preview showed a credit of 3.33 and a refund of 6.67. Confirmation wrote one −6.67 entry, recorded both dispositions, exhausted the original allowance and advanced the database ordinal from 11 to 12. The executable built during repair had SHA-256 `1785FB19741C9CC8B3CB0549BB2779B78F64F45B557D31C429ECB8EA70E843EF`. The viewport check is in `dedd0f1` and the Swing fix is in `a803796`. [Focused run with database, process and request identifiers](modern/repair-check.log)

Clerk A also reopened the refund-first preview using **Edit items**. All three rows stayed on the form. The confirmation button became available again after the next preview, with the same refund and no change to the database ordinal. This check used the same executable and the test in `1324eb9`. [Edit and preview run](modern/edit-and-preview.log)

## Earlier executable and upgrade evidence

The packaged Swing entry point ran five stages on Windows with four fresh Derby file databases. The two AC05 stages opened the same path from separate JVMs. The [execution record](execution.log) identifies the tested JAR by SHA-256. This development run used a separate source copy to keep other Maven builds from replacing its classes. Checkout, voucher and reconciliation code was developed in `8c44c4b` and `8f787ac`. Commit `5dab3de` verifies competition over the final 1 unit and 8.00 of original entitlement. Commit `68ccf54` adds the bilingual snapshots, legacy recovery probe and language assertions.

| Scenario | Operator action and observed Derby facts |
| --- | --- |
| [AC03 offers](ac03-offers.log) | Management saved both offers. Clerk A compared 27.00 with 20.00, collected 20.00 once and retrieved the sale. By ascending line ID the discounts were 3.34, 3.33 and 3.33. See the [checkout screen](ac03-offer-comparison.png) and [saved history](ac03-offer-history.png). |
| [AC03 exchange then refund](ac03-exchange-first.log) and [refund then exchange](ac03-refund-first.log) | Independent original lines started at 3 units and 10.00. Both entry orders consumed an exchange credit of 3.33, refunded 6.67 and left zero units and zero money. Each confirmation issued one replacement, recorded both actual dispositions and advanced the commit ordinal once. A further claim was refused. |
| [AC05 operations](ac05.log) | Clerk A could retrieve their own ordinary sale. B’s three-line sale required a voucher. The line voucher disclosed only the second row. The sale voucher disclosed three rows. Independent reads produced separate traces and replays reused the original event. A trace-write failure left the projection empty. Cancellation retained traced drafts and deleted an empty untraced draft. Manager and administrator history included both clerks’ sales. |
| [AC05 new process](ac05-reopen.log) | The first process lost a response after the trace had committed. The second process reopened the saved draft, rechecked A’s identity and disclosed the original second row. One trace remained. The general operation receipt contained the draft number and operation status. |

The logs include stable target and request IDs, the stored event scope, actors, exact settlements and commit ordinals. The pictures show the live application rendered by Swing. They support a later human review.

The reviewer requested English product and package names on English pages and readable business references. The revised checkout loads both languages from the same product and keeps the accepted basket on a language switch. During the assistant’s first recapture after switching English → Chinese → English, the Find and Add to basket labels clipped. The assistant inspected the revised rendering at the same 1160-pixel width and saw both labels in full. The new screen also shows one payment button with the amount. This follow-up was an automated desktop run and assistant inspection. [Clipped controls before repair](ac03-switch-clipped-before.png) · [Retested checkout](ac03-offer-comparison.png)

**A genuine version-one database opened with version two.** A schema-v1 executable created a new database in process 101872. Clerk A’s simulated +2.00 cup exchange reached a durable intent and then rolled back during its business transaction. The process closed its connections and exited. Process 62772 opened that same Derby path using the schema-v2 executable, rechecked the stored key and unposted state, and posted the original content. The receipt showed one +2.00 entry for `AS-PREP`. Shelf stock fell from 3 to 2. Original line `SL-DEMO-01` fell from 2 units / 16.00 to 1 unit / 8.00. Both processes observed the same original input hash and key `00000000-0000-4000-a001-000000000001`. The [two-process record](schema-upgrade.log) gives both complete executable hashes, the database path and recorded facts. [Reproducible probe](../../../../../src/test/java/nz/ac/aut/pdc/p2/SalesUpgradeProbe.java)

The supporting `SalesDatabaseTest` suite passed 14 JUnit 4 tests, and `SalesLanguageTest` passed its historical-label and payment-basis check. The tests included interrupted JVMs before the intent commit, during business writes and after a committed result. Two connections also competed for the last shelf unit and the remaining original entitlement, with the first writer committing and rolling back in separate cases. The test checked Derby’s lock table for an actual waiting transaction.

From the project root, the following command builds the current sources and repeats these five GUI stages. The script prints the fresh database and evidence locations.

```powershell
.\scripts\verify-p2-gui.ps1 -Suite Sales
```
