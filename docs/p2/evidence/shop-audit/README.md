# Shop Lists & Payment Lookup Audit Screenshots

Key Windows GUI captures from the independent audit of candidate JAR `672B942AEC079ECD4C4B0FF9ABC62B6E88755E383B8DA1AE176C0C6AA5E3C529` (see [`docs/p2/Delivery.md`](../../Delivery.md)):

| Screenshot | What it shows |
| --- | --- |
| [manager-payments.png](manager-payments.png) | Manager personal payment desk (`SALE-20261207-1196`, `+3.00` CNY, receipt `#119`, Chinese UI) |
| [manager-movements.png](manager-movements.png) | `History → Product movements` first-visit auto-load (latest 50 rows, Chinese UI) |
| [empty-zh.png](empty-zh.png) | Empty personal payment desk & blank-number guidance (Chinese UI) |
| [empty-en.png](empty-en.png) | Empty personal payment desk & blank-number guidance (English UI) |
| [missing-number.png](missing-number.png) | Unknown after-sales reference neutral feedback with zero pending rows |
| [seed-sale-original-payment.png](seed-sale-original-payment.png) | Clerk B lookup of seeded `SALE-DEMO-01` (`+16.00` CNY, settled) |
| [original-refund-posted.png](original-refund-posted.png) | `AS-20261207-1005` (`-8.00` CNY) resolved as single posted refund after lost `AFTER_COMMIT` feedback |
| [other-payment-under-guard.png](other-payment-under-guard.png) | Another unposted sale locked against reposting while an in-flight `PENDING` confirmation is active |
