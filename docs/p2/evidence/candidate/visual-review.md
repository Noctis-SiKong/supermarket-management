# Receiving desk visual re-review

**收货页人工复评待完成。** The human re-review date and the user's verdict are pending as of 6 December 2026.

## What the reviewer asked to change

The user selected the two-column checkout for delivery on 6 December 2026. The retained decision was “保留 A，两栏版继续作为正式界面”. The observations below concern the receiving desk. [Earlier checkout decision and receiving feedback](../gui/workplace/visual-review.md)

> 能不能转换成中文，英文我看起来没有中文直观，所以感觉会有偏差
>
> 提一嘴你的窄窗明细里面下面’已逐渐复点‘这个是中文，可你明明是en版本啊
>
> 到货明细那里，我觉得是不是有点挤了？当你进货种类很多时候呢？你这里看着好像只能放下3个种类，如果大于3种你应该怎么搞？，这块需要优化
>
> 那么你这个收获票据拉伸了，如果每次收货不一样，你这个图片也一会大一会小，这对观感来说是不是一种烦恼？

## Candidate technical observations

The Windows run on 6 December 2026 used commit `74dac244bb6ede9ff629a63e6fa83148d61aa0c8` and executable SHA-256 `54624575269958379799C0A3186544BBD016524D6BA8335C610DCECE908050B2`. The Chinese grading checkout retained the two-column layout. The first capture shows two tissue packs on the left and the amount due, CNY 8.00, on the right. The second shows the same purchase, amount received CNY 8.00 and receipt SALE-001005. Both captures are under `gui/workplace/grading/checkout-before-payment.png` and `gui/workplace/grading/checkout-completed.png` in the [candidate archive](acceptance.zip).

The English and Chinese recounts each reopened their saved staff entry in a new JVM. The English entry read “Recounted each piece. 2 received.” and the Chinese entry read “已逐件复点，实到 2 件”. The Chinese store retained receipt RCV-001006, line RL-001007, submitted version 5 and the saved original image. The corresponding screenshots are `gui/inventory/cloth/ac02-review-wide.png` and `gui/inventory/cloth-zh/receipt-wide-zh.png` in the [candidate archive](acceptance.zip).

Receipt RCV-001004 contained 24 distinct drinks. The wide table initially showed seven complete rows, and the narrow table showed five. Searching selected and highlighted the last row, jasmine tea (茉莉花茶), barcode 82108024. It showed 12 bottles delivered, 7 in the warehouse and 2 on the shelf. The manager opened the stored original image and closed it. The same receipt, product and delivered quantity were still selected. Finding products, changing language and opening the image left the successful commit sequence at 32. The manager then reached the full approval button and approved all 24 lines. The warehouse balance for jasmine tea rose to 19 and the shelf balance stayed at 2. Replay and lookup returned commit 33 and the same 24 postings. The 27 GUI assertions and approval key are in `gui/inventory/many-lines/receipt-many-lines.log` in the [candidate archive](acceptance.zip).

The image check compared one-line receipt RCV-001029 with 24-line receipt RCV-001030. At both window sizes, switching receipts and image slots preserved the preview frame and the position of the button that opens the original. The 1000 × 600 and 200 × 120 landscape images each occupied 250 × 150 pixels. The 600 × 1000 portrait occupied 90 × 150 pixels. The manager opened each of the three originals in both windows, reached all four corners at original size and verified the stored bytes by SHA-256. The successful commit sequence stayed at 31. The 28 GUI assertions and measurements are in `gui/inventory/image-layout/receipt-image-layout.log` in the [candidate archive](acceptance.zip).

| Window size (pixels) | Preview frame, x/y and width × height | Open original button, x/y and width × height |
| --- | --- | --- |
| 1160 × 780 | 750/369, 290 × 168 | 1003/543, 94 × 37 |
| 740 × 690 | 218/358, 290 × 168 | 584/532, 94 × 37 |

## Procedure for human re-review

Show the reviewer the Chinese wide and narrow receipts first. Let them describe what they saw first and where they hesitated. Then ask them to find the 24th product, read its delivered quantity and warehouse and shelf balances, open the original delivery image, return to that product and find the approval action. Show the one-line receipt and the three image shapes at the same window size. Record their date and words after they have examined the candidate.

| Chinese review images | Wide window | Narrow window |
| --- | --- | --- |
| One-line delivery | [Landscape note](visual/receipt-image-wide-one-line-zh.png) | [Landscape note](visual/receipt-image-narrow-one-line-zh.png) |
| 24-line delivery, landscape note | [Landscape](visual/receipt-image-wide-landscape-zh.png) | [Landscape](visual/receipt-image-narrow-landscape-zh.png) |
| Same delivery, lower-resolution landscape note | [Small landscape](visual/receipt-image-wide-small-zh.png) | [Small landscape](visual/receipt-image-narrow-small-zh.png) |
| Same delivery, portrait note | [Portrait](visual/receipt-image-wide-portrait-zh.png) | [Portrait](visual/receipt-image-narrow-portrait-zh.png) |
| Locate a delivery line | [First rows](visual/receipt-24-wide-zh.png) | [Selected final row](visual/receipt-24-narrow-zh.png) |

Use the [approval action](visual/receipt-24-approval-zh.png) after the reviewer has returned from the original image.
