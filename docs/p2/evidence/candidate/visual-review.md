# Receiving desk visual re-review

On 6 December 2026 the reviewer examined candidate 74dac244 and reported the following issue in the approval area.

> 退回补正和审核通过并入仓你没有对齐啊，他是飘着的

In the 1160 × 780 one-line capture, the visible vertical outlines spanned y=629–663 for the opinion field, 630–662 for the assignee, 618–652 for Return and 614–656 for Approve (inclusive pixel rows). The two review actions were centered beside the label-and-input stacks. The secondary and primary buttons also had different heights. The [original one-line receipt](visual/before-alignment-wide-74dac244.png) and the [original 24-line approval area](visual/before-alignment-approval-74dac244.png) retain the visible issue. The reviewer did not give a separate verdict on ticket scaling or line navigation.

At 740 × 690 in Chinese, the earlier layout also separated the two actions. Return sat beside the fields at (550, 519) and Approve wrapped to a new row at (39, 571). In English both buttons fit on the second row, but their heights were 37 and 47 pixels. The scroll position in this targeted reproduction differs from the first one-line capture. Frame coordinates and viewport bounds for all four combinations are in `alignment-74dac244/cloth-zh-review.log` in the [earlier runs](earlier-attempts.zip). [Earlier narrow Chinese layout](visual/before-alignment-narrow-74dac244.png)

## Review of the aligned actions

On 6 December 2026 the user reviewed the aligned controls produced by e40fa5a, before the actions were moved to the right.

> 对齐了，但是我觉得是不是可以右移？因为这个审计负责本模块的全部审计，你放在这里感觉有点怪怪的

The alignment was accepted. The next revision places the two actions at the trailing edge of the complete receipt so that their position conveys which document they affect. [Aligned wide layout before moving the group](visual/aligned-before-moving-wide-zh.png) · [Aligned narrow layout before moving the group](visual/aligned-before-moving-narrow-zh.png)

In the targeted reproduction on 2d523db6 all four controls were 45 pixels tall. In the Chinese layout the approval button ended at x=799 in the wide window and x=288 in the narrow window. The right side of the review area was at x=1108 and x=688 respectively. The same check measured x=961 and x=450 for the English approval button. The four earlier measurements and images are under `right-edge-2d523db6/` in the [earlier runs](earlier-attempts.zip).

## Placement under the delivery image

The 6 December review of the next pair of Chinese screenshots identified separate preferences for the two window widths.

> 我觉得宽窗应该放在收获票据正下方居中，然后水平对齐，现在水平已经对齐，然后窄屏感觉不如刚刚那一版

The reviewed trial placed both actions against the right edge of the entire page. For the wide window, the reviewer requested the centerline of the delivery-image card as the horizontal reference. For the narrow window, the reference is the previous layout, with both controls on the second row starting at the opinion field's left edge. [Right-aligned wide trial](visual/right-aligned-before-review-wide-zh.png) · [Right-aligned narrow trial](visual/right-aligned-before-review-narrow-zh.png)

On 6 December 2026 the reviewer examined the revised wide and narrow Chinese screenshots. The wide screenshot placed both decisions under the delivery-image card, and the narrow screenshot returned them to the left under the opinion field. The reviewer accepted the placement in both windows.

> 符合，保留这版

The Chinese screenshots that the reviewer opened in `receipt-centered-pass2/evidence/` matched the corresponding full-run candidate PNGs byte for byte. Their SHA-256 values are listed below.

| Reviewed screenshot from the final build | SHA-256 |
| --- | --- |
| [Wide Chinese review](visual/receipt-review-actions-wide-zh.png) | `32E4FB220D97ED4B780C534A2946113D0B36D78131C163F0DD003DF56F05BF04` |
| [Narrow Chinese review](visual/receipt-review-actions-narrow-zh.png) | `010FB6C0B3A4B9DA24703968B4BEDAD948DBD9F0B03125DDA0F1A2D62F690513` |

This decision covers the review controls. The independent human re-review of ticket scaling and long-receipt navigation remains pending.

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

The Windows run on 6 December 2026 used commit `aa7cbcf8fe8d7227816f3e4aa6038996c8eabb77` and executable SHA-256 `E5242B0643D95AD9344A6A9AF4654900298A24F0882EC5510D9A430F4F88323C`. The Chinese grading checkout retained the two-column layout. The first capture shows two tissue packs on the left and the amount due, CNY 8.00, on the right. The second shows the same purchase, amount received CNY 8.00 and receipt SALE-001005. Both captures are under `gui/workplace/grading/checkout-before-payment.png` and `gui/workplace/grading/checkout-completed.png` in the [candidate archive](acceptance.zip).

The English and Chinese recounts each reopened their saved staff entry in a new JVM. The English entry read “Recounted each piece. 2 received.” and the Chinese entry read “已逐件复点，实到 2 件”. The Chinese store retained receipt RCV-001006, line RL-001007, submitted version 5 and the saved original image. The corresponding screenshots are `gui/inventory/cloth/ac02-review-wide.png` and `gui/inventory/cloth-zh/receipt-wide-zh.png` in the [candidate archive](acceptance.zip).

On the same pending receipt, the candidate tested the opinion field, assignee, Return and Approve in four views. Each control measured 45 pixels high. The buttons remained 8 pixels apart and their complete captions were visible. The coordinates below are relative to the window. In the wide views the card spans x=676 to x=1115, so its center is x=895.5. In the narrow views the fields occupy y=522–566 and the decisions start at y=573. See `gui/inventory/cloth-zh/cloth-zh-review.log` in the [candidate archive](acceptance.zip).

| Window and language | Decision group top-left (x, y) | Width × height | Alignment measurement |
| --- | --- | --- | --- |
| 1160 × 780, Chinese | (771, 675) | 249 × 45 | Card and group centers both x=895.5. Inputs start at y=675. |
| 1160 × 780, English | (690, 675) | 411 × 45 | Card and group centers both x=895.5. Inputs start at y=675. |
| 740 × 690, Chinese | (39, 573) | 249 × 45 | Opinion field and decisions both start at x=39. |
| 740 × 690, English | (39, 573) | 411 × 45 | Opinion field and decisions both start at x=39. |

Receipt RCV-001004 contained 24 distinct drinks. The wide table initially showed seven complete rows, and the narrow table showed five. Searching selected and highlighted the last row, jasmine tea (茉莉花茶), barcode 82108024. It showed 12 bottles delivered, 7 in the warehouse and 2 on the shelf. The manager opened the stored original image and closed it. The same receipt, product and delivered quantity were still selected. Finding products, changing language and opening the image left the successful commit sequence at 32. The manager then reached the full approval button and approved all 24 lines. The warehouse balance for jasmine tea rose to 19 and the shelf balance stayed at 2. Replay of key `b9202152-5692-4a07-a031-f8dc21a8f73b` and lookup returned commit 33 and the same 24 postings. The 27 GUI assertions are in `gui/inventory/many-lines/receipt-many-lines.log` in the [candidate archive](acceptance.zip).

The image check compared one-line receipt RCV-001029 with 24-line receipt RCV-001030. At both window sizes, switching receipts and image slots preserved the preview frame and the position of the button that opens the original. The 1000 × 600 and 200 × 120 landscape images each occupied 250 × 150 pixels. The 600 × 1000 portrait occupied 90 × 150 pixels. The manager opened each of the three originals in both windows, reached all four corners at original size and verified the stored bytes by SHA-256. The successful commit sequence stayed at 31. The 28 GUI assertions and measurements are in `gui/inventory/image-layout/receipt-image-layout.log` in the [candidate archive](acceptance.zip).

| Window size (pixels) | Preview frame, x/y and width × height | Open original button, x/y and width × height |
| --- | --- | --- |
| 1160 × 780 | 750/369, 290 × 168 | 1003/543, 94 × 37 |
| 740 × 690 | 218/358, 290 × 168 | 584/532, 94 × 37 |

## Review images and remaining human checks

The first table shows the decision area discussed above. For the remaining receiving checks, show the Chinese one-line and 24-line receipts in the second table. Let the reviewer describe what they see first and where they hesitate. Then ask them to find the 24th product, read its delivered quantity and warehouse and shelf balances, open the original delivery image, return to the selected product and find the approval action. Show the three image shapes at the same window size. Record the review date and the reviewer's own words.

| Review decision area | Wide window | Narrow window |
| --- | --- | --- |
| Earlier Chinese layout | [Fields and buttons](visual/before-alignment-wide-74dac244.png) | [Two actions split across rows](visual/before-alignment-narrow-74dac244.png) |
| Accepted placement in Chinese | [Centered under the delivery image](visual/receipt-review-actions-wide-zh.png) | [Below the fields, aligned left](visual/receipt-review-actions-narrow-zh.png) |
| Same controls in English | [Centered under the delivery image](visual/receipt-review-actions-wide-en.png) | [Below the fields, aligned left](visual/receipt-review-actions-narrow-en.png) |

| Chinese review images | Wide window | Narrow window |
| --- | --- | --- |
| One-line delivery | [Landscape note](visual/receipt-image-wide-one-line-zh.png) | [Landscape note](visual/receipt-image-narrow-one-line-zh.png) |
| 24-line delivery, landscape note | [Landscape](visual/receipt-image-wide-landscape-zh.png) | [Landscape](visual/receipt-image-narrow-landscape-zh.png) |
| Same delivery, lower-resolution landscape note | [Small landscape](visual/receipt-image-wide-small-zh.png) | [Small landscape](visual/receipt-image-narrow-small-zh.png) |
| Same delivery, portrait note | [Portrait](visual/receipt-image-wide-portrait-zh.png) | [Portrait](visual/receipt-image-narrow-portrait-zh.png) |
| Locate a delivery line | [First rows](visual/receipt-24-wide-zh.png) | [Selected final row](visual/receipt-24-narrow-zh.png) |

Use the [approval action](visual/receipt-24-approval-zh.png) after the reviewer has returned from the original image.
