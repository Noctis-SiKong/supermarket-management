# Desktop visual review

The reviewer saw the running Chinese checkout before and after a two-pack tissue sale. Both original screens are retained below. The desktop recorded CNY 8.00. The reviewer commented on the payment interaction, alignment and receipt details.

| Original evidence | File |
| --- | --- |
| Before payment | [Original checkout](visual-review/first-preview.png) |
| Completed transaction | [Original completion](visual-review/first-completion.png) |

## First feedback, in the reviewer's own words

> 首先已收到顾客款项是应该系统确认然后完成提示收营员的，你现在放了一个选择框在这个的左边，那么是不是给人一种要我自己打勾的感觉？
>
> 其次第一张的查找和加入购物框没有对齐，他往上飘了
>
> 然后图二下面那一串乱码其实是后台数据吧，我们直接暴露出来好吗？我们前端绝对不能这样暴露出来
>
> 所以这牵扯出一个问题，前端我们绝对不能暴露出后端数据必须让一个小学毕业的识字的人都能阅读，然后记得加入中英文开关，具备双语言功能默认英语可以调整为中文，乃至货物啊什么的也要这样，我关注到你有些截图界面是en，但是货物是中文，这并不好

The revised checkout uses one amount-specific action. The operator confirms receipt of CNY 8.00. A successful database posting changes the displayed state to Completed and gives the amount received and a short receipt number. Find, the selected product, quantity and Add to basket share a baseline. The English view shows “Qinghe tissues” and “2 packs”. The Chinese view of the same basket shows “青禾纸巾” and “2 包”. [Checkout form](../../../../../src/main/java/nz/ac/aut/pdc/p2/CheckoutPage.java)

The history view now selects receipt fields staff can read, including products, price, discount, amount paid, stock changes, dates and operators. The payment lookup accepts a receipt or draft number. Staff select the relevant payment when they need to recheck a result. The audit joins, original requests and database keys can still be checked in the developer evidence. [Document history](../../../../../src/main/java/nz/ac/aut/pdc/p2/HistoryPage.java) · [Payment checks](../../../../../src/main/java/nz/ac/aut/pdc/p2/RecoveryPage.java)

## Second feedback, in the reviewer's own words

> 我关注到你加入了中英文双译，但是你这个有点难受啊，中文界面右上边放一个en，英文界面右上角放一个中文，这个我觉得视觉上不太统一。

The revised sign-in screen and signed-in header keep **English** and **中文** side by side in the same position and order. The selected language has a light background. The standard Swing toggle controls support keyboard focus and activation. Switching the language updates the current view and retains form values and the signed-in account. [Shared desktop header](../../../../../src/main/java/nz/ac/aut/pdc/p2/Desktop.java)

| Revised view displayed for follow-up | Actual capture |
| --- | --- |
| English and Chinese sign-in | [English](visual-review/login-english.png) · [中文](visual-review/login-chinese.png) |
| English checkout with translated product and unit | [English basket](visual-review/checkout-before-payment-en.png) |
| Chinese checkout, immediately before confirmation | [Basket before payment](visual-review/checkout-before-payment.png) |
| Same transaction after confirmation | [Completed receipt](visual-review/checkout-completed.png) |
| English after switching to Chinese and back, at 1160 × 780 | [Full-width Find and Add to basket labels](visual-review/english-after-two-switches.png) |

The revised checkout pair is from receipt **SALE-001005**. Clerk A confirmed two packs for CNY 8.00. The running form showed the amount and receipt number, and the new process retrieved the same sale and one CNY 8.00 collection. The three-item checkout retained its basket and payable CNY 20.00 after two language changes. The screenshot check examined visible labels, rendered cells and combo selections for exposed UUIDs, SQL and raw JSON. [Desktop route](../../../../../src/test/java/nz/ac/aut/pdc/p2/GuiWorkdayRoutes.java) · [Visible text check](../../../../../src/test/java/nz/ac/aut/pdc/p2/GuiDriver.java)

## Human follow-up

The two comments above are the reviewer's initial observations. The revised pair has been presented for another look. The reviewer’s answers to the guided amount and receipt-number questions and a follow-up verdict on the revised views are pending. For that session, show the two Chinese checkout images in order and invite the reviewer to describe what they notice before asking them to identify the due amount, completed receipt number and amount received. On receiving, ask them to find the delivered quantity, pending review status, W/S and original image, then return to the same delivery line at narrow width. Record their actual remarks, any further change and the outcome of a repeat check. [Wide receiving page](../inventory/cloth/ac02-review-wide.png) · [Narrow delivery lines](../inventory/cloth/ac02-review-narrow-lines.png) · [Narrow original image](../inventory/cloth/ac02-review-narrow-image.png)
