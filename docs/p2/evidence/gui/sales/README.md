# Cash desk and voucher acceptance

The packaged Swing entry point ran five stages on Windows with four fresh Derby file databases. The two AC05 stages opened the same path from separate JVMs. The [execution record](execution.log) identifies the tested JAR by SHA-256. This development run used a separate source copy to keep other Maven builds from replacing its classes. Checkout, voucher and reconciliation code corresponds to local commits `8c44c4b` and `8f787ac`. The test harness is in `1f44ac6` and `8f787ac`.

| Scenario | Operator action and observed Derby facts |
| --- | --- |
| [AC03 offers](ac03-offers.log) | Management saved both offers. Clerk A compared 27.00 with 20.00, collected 20.00 once and retrieved the sale. By ascending line ID the discounts were 3.34, 3.33 and 3.33. See the [checkout screen](ac03-offer-comparison.png) and [saved history](ac03-offer-history.png). |
| [AC03 exchange then refund](ac03-exchange-first.log) and [refund then exchange](ac03-refund-first.log) | Independent original lines started at 3 units and 10.00. Both entry orders consumed an exchange credit of 3.33, refunded 6.67 and left zero units and zero money. Each confirmation issued one replacement, recorded both actual dispositions and advanced the commit ordinal once. A further claim was refused. |
| [AC05 operations](ac05.log) | Clerk A could retrieve their own ordinary sale. B’s three-line sale required a voucher. The line voucher disclosed only the second row. The sale voucher disclosed three rows. Independent reads produced separate traces and replays reused the original event. A trace-write failure left the projection empty. Cancellation retained traced drafts and deleted an empty untraced draft. Manager and administrator history included both clerks’ sales. |
| [AC05 new process](ac05-reopen.log) | The first process lost a response after the trace had committed. The second process reopened the saved draft, rechecked A’s identity and disclosed the original second row. One trace remained. The general operation receipt contained the draft number and operation status. |

The logs include stable target and request IDs, the stored event scope, actors, exact settlements and commit ordinals. The pictures show the live application rendered by Swing. They support a later human review.

The supporting `SalesDatabaseTest` suite passed 14 JUnit 4 tests in this run. The tests included interrupted JVMs before the intent commit, during business writes and after a committed result. Two connections also competed for the last shelf unit and the remaining original entitlement, with the first writer committing and rolling back in separate cases. The test checked Derby’s lock table for an actual waiting transaction.

From the project root, the following command builds the current sources and repeats these five GUI stages. The script prints the fresh database and evidence locations.

```powershell
.\scripts\verify-p2-gui.ps1 -Suite Sales
```
