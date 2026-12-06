# Inventory desktop acceptance

The original inventory acceptance covered seventeen Windows GUI process stages and eleven independent file-backed Derby databases. The tests opened the packaged `Desktop.main --db` in each JVM and operated the displayed Swing controls. Each log records its database, process ID, balance checks and the request or original line keys relevant to that stage. The follow-up below exercises a many-product delivery and receipts with different image shapes at 1160 × 780 and 740 × 690. The updated inventory database regression passed all ten tests. [JUnit result](InventoryWorkflowTest.txt)

| Scenario | Observed result | Evidence |
| --- | --- | --- |
| AC02, assigned clerk | The manager submitted 3/A. B's direct link was refused. A saved 2/B. A second process reopened the saved correction, discarded an unsaved quantity of 1 and resubmitted 2/B. Approval posted one W+2 at ordinal 11. The original and approved versions have different original byte streams. Cotton cleaning cloth finished at 7/0. | [Registration and recount](cloth/cloth-save.log), [restart, permission and approval](cloth/cloth-review.log) |
| AC02, original registrar | From an independent 5/0, the original manager added only the recount explanation to 3 units with an empty image manifest. Approval gave 8/0 and transfer of 2 gave 6/2. | [Image-free branch](no-image/cloth-no-image.log) |
| AC02, shortage, authorization and posting failures | From W=2 the clerk requested 3, reduced to 2 and cancelled. A source-detail lookup was refused. The manager found the original operator with no change in D2 or inventory. A separate formal submission rolled back without altering the saved BLOB or D2. A committed approval whose response was suppressed was retrieved by its original result. | [Source permissions](shortage/shortage.log), [submission and approval faults](receipt-faults/receipt-faults.log) |
| AC02, original image request after abrupt termination | For each of three independent starts, the Java process halted after durable preparation of a replacement. A separate process recovered the target. Reselection of the original bytes used the old key. Changed bytes required explicit confirmation and a replacement key linked to the retired request. A failed lookup disabled saving and added no ordinal. | [Same content](image-same/image-resume.log), [changed content and keys](image-changed/image-change.log), [failed lookup](image-unknown/image-unknown.log) |
| AC06, whole reversal | The second process located the later B/W−2 and refused the entire receipt. The authorized reversal of replenishment restored B to 5/0. The clerk had no authorization control and the independent direct service call was refused. Administrator reversal of the receipt left A and B at 0/0. | [Original receipt and transfer](reversal/reversal-start.log), [blocking and final reversal](reversal/reversal-reopen.log) |
| AC06, discrepancy | From W5/S5, transfer 5 and sale 2 produced W0/S8. Given a physical count of 7, the manager opened the two source records, checked the clerk and returned to the balance of 8. The ordinal stayed unchanged. | [Source and balances](discrepancy/discrepancy.log) |
| AC07, product | Two language switches preserved the literal input and session. One save registered the towel. An independent session changed the price to 5.00. The old name edit was refused without a successful ordinal. Reloading and saving retained the new price and name. Logout retained Chinese. The second JVM started in English. | [Form and conflict](product/product-language.log), [new-process read](product/product-reopen.log) |
| AC07, bilingual catalog | The seeded product changed between “Qinghe tissues / pack” and “青禾纸巾 / 包”. A new product with a Chinese-only name showed a prompt for its English name. After editing the English and Chinese descriptions, the English translation was searchable and the original input stayed intact. The English seed receipt showed “Qinghe cotton cloth” and “4 pieces”. | [Catalog sequence](catalog-labels/catalog-labels.log), [English](catalog-labels/english-catalog.png), [Chinese](catalog-labels/chinese-catalog.png), [seed receipt](catalog-labels/english-original-receipt.png) |

Run the inventory stages through the project [GUI acceptance launcher](../../../../../scripts/verify-p2-gui.ps1) with `-Suite Inventory`. Run `.\mvnw.cmd -B "-Dtest=InventoryWorkflowTest" test` for the separate database assertions.

## Long deliveries and supporting images

The two receiving probes run through the packaged Swing entry in independent Derby stores. To reproduce from a clean Windows project, run `.\mvnw.cmd -B --no-transfer-progress verify` followed by `.\scripts\verify-p2-gui.ps1 -Suite Inventory -SkipBuild`. The script creates new fixture paths on each run.

| Operator task | Observed in the GUI and the store |
| --- | --- |
| Compare many products | A manager added the 24th product to the draft, changed its delivery from 10 to 12 bottles and submitted the whole receipt. At 1160 × 780 the submission feedback, seven full rows and the selected balances remained visible. At 740 × 690 five full rows remained visible. The count showed which part of the receipt was on screen. Looking up a barcode, a Chinese or English name, or successive products containing “茶” kept the original order. [First lines](many-lines/receipt-24-wide-zh.png) · [Last product at narrow width](many-lines/receipt-24-narrow-zh.png) |
| Return from the original to the same line | On returning from the image, the manager still saw the highlighted jasmine tea, delivered quantity 12, warehouse 7 and available shelf 2. Read-only navigation left the success counter at 32. Approval posted 24 warehouse entries under 33, including +12 to the tea. Replaying the same approval kept its balance at 19/2 and its posting count at one. [Operation and Derby assertions](many-lines/receipt-many-lines.log) |
| Compare receipts and different scans | At each window size, switching between a one-line and 24-line pending receipt and between images left the preview and the original-image button in the same position. Both 1000 × 600 and 200 × 120 originals occupied 250 × 150 in the preview. A 600 × 1000 original occupied 90 × 150. Four colour marks verified all edges in each preview. The manager opened the three originals at both window sizes, scrolled to the corners at native dimensions and retrieved matching saved bytes. The success counter stayed at 31. [One-line receipt](image-layout/receipt-image-wide-one-line-zh.png) · [24 lines with landscape image](image-layout/receipt-image-wide-landscape-zh.png) · [Same receipt with portrait image](image-layout/receipt-image-wide-portrait-zh.png) · [Narrow image tab](image-layout/receipt-image-narrow-portrait-zh.png) · [Dimensions, coordinates and digests](image-layout/receipt-image-layout.log) |

The short and long forms now share a preview frame with a neutral background. Opening a saved attachment at full size reads the selected image version through the existing permission check. Scrolling through its pixels leaves the original bytes in Derby intact. [Receipt page](../../../../../src/main/java/nz/ac/aut/pdc/p2/ReceiptPage.java) · [Line navigation](../../../../../src/main/java/nz/ac/aut/pdc/p2/ReceiptLineNavigator.java) · [Image decoding](../../../../../src/main/java/nz/ac/aut/pdc/p2/ReceiptPictures.java)

## Receipt visual review

The reviewer asked for readable front-end data in both languages and later described the interface as dated. The catalog revision `f4e3d57` added optional translated product names and package units, preserving the original wording for editing. The receiving revision `4824f88` places delivered quantities and the review state on the receipt and separately shows warehouse and available shelf stock for the selected line. Reviewers can compare the saved original image with the delivery on a wide screen. The shared styling and language selector come from the desktop theme. [Original human feedback](../workplace/visual-review.md) · [Previous receipt layout](cloth/before-receipt-redesign.png)

The manager opened **RCV-001006**. The receipt showed two pieces delivered, review pending, warehouse stock of five and available shelf stock of zero. The original image showed delivery note B. At 740 pixels, the reviewer can switch between lines and images, retain the pending state in either view, and return to the selected line. The test checked the visible width of the status message after a first layout clipped it. Switching back brings the entire receipt card into view and keeps both stock numbers legible. The final width correction is `9cd2118`. The shared responsive header is `ddcd171`. [Wide review](cloth/ac02-review-wide.png) · [Narrow image](cloth/ac02-review-narrow-image.png) · [Narrow lines](cloth/ac02-review-narrow-lines.png) · [Restart and approval log](cloth/cloth-review.log)

The original inventory acceptance package had SHA-256 `9738018D5C1B504704E7518D2E148A8A42B57457340CCC757886B98CC8D412FA`. A subsequent narrow-layout run used `57F4963FC399B234AB248CA96DFD48D9FEA7E188B50FFAE7815D7048D4EFD9F5`. The current English and Chinese receipt images on this page were recaptured from the package below. Human follow-up on the latest revision is pending.

## Chinese-language receiving review

On 2026-12-06 the reviewer asked “能不能转换成中文，英文我看起来没有中文直观，所以感觉会有偏差”. A fresh store followed the same clerk-A recount using a delivery note originally written in Chinese. The saved BLOB matches the supplied PNG byte for byte. The previously captured English fixture has its own store and its original image. [Chinese original](cloth/zh/original-note-b.png) · [Registration and saved correction](cloth/zh/cloth-zh-save.log)

| 中文评审画面 | 图像 SHA-256 |
| --- | --- |
| [宽窗收货审核](cloth/zh/receipt-wide-zh.png) | `BE8852E5ADD81E0D19CA56D3DE6C626F11C0F349CF4F7902A8874DB318D22434` |
| [窄窗到货明细](cloth/zh/receipt-narrow-lines-zh.png) | `FACA7D0EE7E1139725898B2352214A66E8D5B05C1E9CF76DBC67C16E135415C4` |
| [窄窗票据原图](cloth/zh/receipt-narrow-image-zh.png) | `78D4B1FF42926BA14E5A4D9A230A6DA936F1F4F7183F508431D21BE980ED112E` |

All three Chinese screenshots and the [language-switch control with the original Chinese note](cloth/zh/ac02-review-wide.png) show pending version 5 of RCV-001006 in the same Derby store. JVM 96148 saved the clerk's correction. JVM 102140 reopened it. The manager selected line RL-001007, barcode 82000902, with two cleaning cloths, warehouse 5 and shelf 0. Switching languages and narrow tabs retained that line, the saved text and D2 at 10. The original image SHA-256 was `0F8E2EB7FB0930592929D16FE3FEC4710D374362E37DD70A367A24A0D99A48D9`. Approval posted W+2 once and finished at 7/0. The separate English sample used the clerk’s original “Recounted each piece. 2 received.” [Chinese second-process evidence](cloth/zh/cloth-zh-review.log) · [English correction and image](cloth/ac02-review-wide.png) · [English second-process evidence](cloth/cloth-review.log)

The Windows run used the clean `cd12a61` application JAR, SHA-256 `B13496AA9B4B4D395F896C4A31352EE60454CE5C18BF3BF5A7ED6F15490F36A7`. The Inventory suite passed all 19 stages on 13 independent file-backed Derby stores, followed by two Chinese stages on one further store. The inventory probe has Git blob `7994973472f38e452661be4c11be002c4882866f`. After a Wrapper package build, replay the two Chinese stages in PowerShell from the project root. [Inventory stage manifest](../../verified/receiving/inventory-stages.log)

```powershell
$cp = 'target/test-classes;target/supermarket-management-2.0.0-jar-with-dependencies.jar'
$trial = Join-Path 'target' ('receiving-zh-' + [guid]::NewGuid().ToString('N'))
foreach ($stage in 'cloth-zh-save','cloth-zh-review') {
    java '-Dfile.encoding=UTF-8' -cp $cp nz.ac.aut.pdc.p2.InventoryGuiProbe $stage (Join-Path $trial 'store') (Join-Path $trial 'evidence')
    if ($LASTEXITCODE) { throw "Failed GUI stage $stage" }
}
```

