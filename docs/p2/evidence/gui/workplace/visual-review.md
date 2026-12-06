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

## Third feedback, after the payment and language changes

> 你提出的问题都没有 唯一的问题就是我觉得这个ui有种20年前的感觉，还记得prd我们是怎么写的嘛？现在的ios和鸿蒙的ui绝对不会这样

The reviewer reported that the earlier readability issues were resolved and asked for a more contemporary design. The revised desktop uses flat controls, a compact navigation bar and a fixed language selector with a deep green selected state. Checkout now places the basket beside a payment summary. The main amount and confirmation action sit together before payment. Once the sale succeeds, the same card shows the completed state, actual amount received and receipt number together. The basket keeps the purchased goods visible. Below the wide-screen breakpoint the summary moves beneath the basket. [Desktop](../../../../../src/main/java/nz/ac/aut/pdc/p2/Desktop.java) · [Common form controls](../../../../../src/main/java/nz/ac/aut/pdc/p2/DeskForm.java) · [Checkout](../../../../../src/main/java/nz/ac/aut/pdc/p2/CheckoutPage.java)

| Revised view | Actual capture |
| --- | --- |
| Two packs, immediately before payment | [Amount due and confirmation](visual-review/modern/checkout-before-payment.png) |
| Same purchase, after payment | [Completed receipt SALE-001005 and CNY 8.00 received](visual-review/modern/checkout-completed.png) |
| The same basket in English | [English checkout](visual-review/modern/checkout-before-payment-en.png) |
| Sign-in, both language choices and selected state | [English](visual-review/modern/login-english.png) · [中文](visual-review/modern/login-chinese.png) |

The desktop route confirmed two packs of tissues for CNY 8.00. After process restart, clerk A retrieved the original receipt and its single collection from the same Derby database. At 1160 × 780, the automated capture also checked that the complete text fits both language selectors and the main checkout actions. [GUI route](../../../../../src/test/java/nz/ac/aut/pdc/p2/GuiWorkdayRoutes.java) · [Rendered control checks](../../../../../src/test/java/nz/ac/aut/pdc/p2/GuiDriver.java)

## Human follow-up

After seeing the contemporary checkout pair, the reviewer accepted the revision and asked that it be retained as the comparison point for another design demonstration.

> 本次修改我觉得是优质修改，解决了很多，记录一下这个ui，然后你可以使用oil-ui这个skill做一个demo，这个要记录哪些文件修改了，如果我觉得不如这个你就回退到现在

The retained desktop theme is in commit `fd4a470`, the revised checkout and capture checks are in `322edc4`, and the reviewed images are in `a33b256`. The confirmed layout and images above identify the working version the reviewer requested.

After the A/B comparison the reviewer selected the two-column version for delivery.

> 保留 A，两栏版继续作为正式界面

The reviewer gave an overall verdict on checkout. Their individual answers to the guided amount and receipt-number questions were not recorded.

## Receiving feedback

> 能不能转换成中文，英文我看起来没有中文直观，所以感觉会有偏差

> 提一嘴你的窄窗明细里面下面’已逐渐复点‘这个是中文，可你明明是en版本啊

The English review fixture had supplied Chinese text for the clerk’s recount. The two review fixtures now enter the explanation in the language being assessed. Reopening the receipt checks the exact text originally entered. [English recount](../inventory/cloth/ac02-review-wide.png) · [Chinese recount](../inventory/cloth/zh/receipt-wide-zh.png)

> 到货明细那里，我觉得是不是有点挤了？当你进货种类很多时候呢？你这里看着好像只能放下3个种类，如果大于3种你应该怎么搞？，这块需要优化

The previous table had a fixed 98-pixel preferred height. The new review exercise uses one delivery with 24 distinct products. The reviewer can follow the visible line range, locate a product by name or barcode, read its delivered quantity and stock, and return to it after checking the original. Human follow-up on this revision is pending. [Chinese wide receipt](../inventory/many-lines/receipt-24-wide-zh.png) · [Last line in the Chinese narrow window](../inventory/many-lines/receipt-24-narrow-zh.png)

> 那么你这个收获票据拉伸了，如果每次收货不一样，你这个图片也一会大一会小，这对观感来说是不是一种烦恼？

The former wide layout stretched the image card to match the height of the lines. Its thumbnail also left low-resolution scans at their smaller natural dimensions. The new review compares landscape, portrait and lower-resolution originals on short and long deliveries at the same window size. The image stays centred in a fixed preview, and the original opens at its own pixel dimensions for inspecting small print. [Wide landscape](../inventory/image-layout/receipt-image-wide-landscape-zh.png) · [Same window, portrait](../inventory/image-layout/receipt-image-wide-portrait-zh.png) · [Measurements and original-image checks](../inventory/image-layout/receipt-image-layout.log)
