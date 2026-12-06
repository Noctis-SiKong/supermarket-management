# Inventory desktop acceptance

Seventeen Windows GUI process stages passed against eleven independent file-backed Derby databases. The tests opened the packaged `Desktop.main --db` in each JVM and operated the displayed Swing controls. The products and transaction fixtures use fictitious grading data. Each log records its database, process ID, balance checks and the request or original line keys relevant to that stage. The developer inspected captures at 1160 × 780 and 740 × 690. The separate Windows database regression passed all nine tests. [JUnit result](InventoryWorkflowTest.txt)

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

## Receipt visual review

The reviewer asked for readable front-end data in both languages and later described the interface as dated. The catalog revision `f4e3d57` added optional translated product names and package units, preserving the original wording for editing. The receiving revision `4824f88` places delivered quantities and the review state on the receipt and separately shows warehouse and available shelf stock for the selected line. Reviewers can compare the saved original image with the delivery on a wide screen. The shared styling and language selector come from the desktop theme. [Original human feedback](../workplace/visual-review.md) · [Previous receipt layout](cloth/before-receipt-redesign.png)

The manager opened **RCV-001006**. The receipt showed two pieces delivered, review pending, warehouse stock of five and available shelf stock of zero. The original image showed delivery note B. At 740 pixels, the reviewer can switch between lines and images, retain the pending state in either view, and return to the selected line. The test checked the visible width of the status message after a first layout clipped it. Switching back brings the entire receipt card into view and keeps both stock numbers legible. The final width correction is `9cd2118`. The shared responsive header is `ddcd171`. [Wide review](cloth/ac02-review-wide.png) · [Narrow image](cloth/ac02-review-narrow-image.png) · [Narrow lines](cloth/ac02-review-narrow-lines.png) · [Restart and approval log](cloth/cloth-review.log)

The inventory test package had SHA-256 `9738018D5C1B504704E7518D2E148A8A42B57457340CCC757886B98CC8D412FA`. The manager-and-clerk receipt route was then rerun from the package containing the responsive header and narrow receipt layout, SHA-256 `57F4963FC399B234AB248CA96DFD48D9FEA7E188B50FFAE7815D7048D4EFD9F5`. The delivered screenshots are developer-verified. Human follow-up on the redesigned receipt is pending.

## Chinese-language receiving review

On 2026-12-06 the reviewer asked “能不能转换成中文，英文我看起来没有中文直观，所以感觉会有偏差”. A fresh store followed the same clerk-A recount using a delivery note originally written in Chinese. The saved BLOB matches the supplied PNG byte for byte. The previously captured English fixture has its own store and its original image. [Chinese original](cloth/zh/original-note-b.png) · [Registration and saved correction](cloth/zh/cloth-zh-save.log)

| 中文评审画面 | 图像 SHA-256 |
| --- | --- |
| [宽窗收货审核](cloth/zh/receipt-wide-zh.png) | `B6797F57F8FA001D2850FA7399B1201813BE6A5E729F6342F74FD9370B9BEE3C` |
| [窄窗到货明细](cloth/zh/receipt-narrow-lines-zh.png) | `8730FC2237173E0AB609693B781B2D3BB9191933E8C82231663C4B26FDE0C653` |
| [窄窗票据原图](cloth/zh/receipt-narrow-image-zh.png) | `749489A51877FB903CD64831D40B4006971FB95667A4C1DCC435CA870E25F921` |

All three Chinese screenshots and the [English wide control](cloth/zh/ac02-review-wide.png) show the same pending version 5 of RCV-001006 in one Derby store. JVM 49196 saved the clerk's correction. JVM 106864 reopened it. The manager selected line RL-001007, barcode 82000902, with two cleaning cloths, warehouse 5 and shelf 0. Switching languages and narrow tabs left that line selected, the document and note unchanged, and D2 at 10. The original image SHA-256 was `0F8E2EB7FB0930592929D16FE3FEC4710D374362E37DD70A367A24A0D99A48D9`. Approval posted W+2 once and finished at 7/0. [Second-process evidence](cloth/zh/cloth-zh-review.log)

The Windows run used the clean `bd81d11` application JAR, SHA-256 `73DFE8101699D7471C88CF7523370F2563A2549B69D157851CA3C55988945922`. The updated GUI probe source has Git blob `2428de5fd44bb518180c099802b6d87fede40579`. After a Wrapper package build with this probe, replay in PowerShell from the project root.

```powershell
$cp = 'target/test-classes;target/supermarket-management-2.0.0-jar-with-dependencies.jar'
$trial = Join-Path 'target' ('receiving-zh-' + [guid]::NewGuid().ToString('N'))
foreach ($stage in 'cloth-zh-save','cloth-zh-review') {
    java '-Dfile.encoding=UTF-8' -cp $cp nz.ac.aut.pdc.p2.InventoryGuiProbe $stage (Join-Path $trial 'store') (Join-Path $trial 'evidence')
    if ($LASTEXITCODE) { throw "Failed GUI stage $stage" }
}
```

