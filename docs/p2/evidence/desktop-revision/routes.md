# Independent account readbacks

Both route drivers and the separate JDBC reader used the packaged assembly identified in the [candidate index](README.md). The complete SQL results, command line and process logs are in the business-routes/ directory of the [raw archive](acceptance.zip).

| Store | Document | Request | Amount | Operator |
|---|---|---|---:|---|
| Workday | `SALE-W01` | `4b62ad43-6d46-479a-930c-8976f49e641c` | +8.00 | clerk.a |
| Continuous grading | `SALE-20261207-1006` | `33b36233-ed9f-4d3e-9b78-83fdd2b3d964` | +8.00 | clerk.a |
| Continuous grading | `AS-20261207-1010` | `0dd37b43-8cea-47d6-816f-1b8f31c2481e` | +2.00 | clerk.a |

The independent four-yuan product used barcode 0912736458. Workday and restart ran in JVMs 108408 and 68340. The product had five stock movements across the full journey. Its only sale contained SL-W01 and posted one payment. Attempts to transfer four and sell two more added no movements or payments. The read-only check kept D2 at 10.

The grading reader found cloth 6/0, tissues 10/3 and the travel cup 0/2. SL-DEMO-01 started with two units and 16.00. One unit and 8.00 were applied to the exchange, leaving one unit and 8.00. The additional receipt was +2.00. The reader verified that authorized English, Chinese and original identifiers resolved to the same documents and lines. D2 remained 8.

## Lost response on stock registration

The same-page query and fresh-process lookup returned the first successful receipt in each independent store. Local money entries did not change.

| Registration | Original document | Stable request | Source line | W/S before → after | D2 |
|---|---|---|---|---|---|
| opening | `OPEN-20261207-1006` | `947c8cc5-dd7e-4a75-9c7e-b3cf1dc92476` | `L-947c8cc5-dd7e-4a75-9c7e-b3cf1dc92476` | 10/5 → 13/5 | 4 |
| loss | `LOSS-20261207-1006` | `2e93bcd6-d7cd-4dc7-bf02-2ce97aa16ae3` | `L-2e93bcd6-d7cd-4dc7-bf02-2ce97aa16ae3` | 10/5 → 8/5 | 4 |
