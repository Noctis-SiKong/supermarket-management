# P2 演示视频制作方案与逐镜头讲稿（v2 · 音画文联动版）

> 目标：≤10 分钟（建议 8:50–9:20），覆盖模板四项内容，真实 UI 操作优先。
>
> 基线：`p2/development @ 920b50d` 或录制时最新提交；测试证据见 `docs/p2/evidence/final-verify/`。
>
> v2 改动：每个镜头都写明「画面操作 / 屏幕文字 / 英文字幕 / 旁白」，并提供配套 SRT 草稿 [video-subtitles.srt](video-subtitles.srt)。录制时按表中的时间码和文字走，避免“旁白说一套、画面是另一套”。

## 0. 硬约束

1. 成片 **≤10 分钟**，建议 9 分钟左右。
2. 两位成员都必须出声，且各有明确段落。
3. 覆盖四项：
   - AI 使用与提示词工程；
   - 系统核心功能实机演示；
   - 整体代码结构；
   - 一个 AI 生成缺陷，展示 commit 与测试。
4. 真实 Swing UI 交互优先；概念画面只用于标题、代码结构，不替代操作。
5. 不出现密码、微信、私人聊天、本机绝对路径。
6. MP4，H.264 + AAC，1920×1080，30 fps；英文旁白 + 英文字幕。

## 1. 制作方法

### 1.1 录制前

```powershell
cd "D:\dsh-work\外方课\PDC\teamwork\supermarket-management"

git rev-parse --short HEAD
git log -n 3 --oneline

.\mvnw.cmd -B --no-transfer-progress -DskipTests package

# 独立测试库，避免污染 data/p2-shop
.\run.cmd --demo --db ".\data\video-run-20261211"
```

- 录制前删除 `data/video-run-20261211`，保证首次启动数据一致；录完再删。
- 窗口 1600×900 或 1920×1080，缩放 100%，关闭通知、微信和无关浏览器。
- OBS Studio 或 Windows Game Bar；鼠标点击加高亮。
- 旁白单独录，后期对齐；不要 TTS/变声/AI 配音。
- 先完整录一条，再按镜头补录。

### 1.2 录制策略

- 每个操作停 1–2 秒，让评审看清结果。
- 画面先出现证据，旁白再下结论：先显示 `18.60`，再说 “The final payable is 18.60”。
- 关键数字、状态、单号用屏幕右下角小字固定 3–5 秒，字幕同步。
- 保留一次真实错误/护栏，不全是成功路径。
- 代码只展示关键类和方法，不逐行念。

### 1.3 后期

- 剪掉等待、输入法候选框、无关窗口。
- 英文旁白 + 英文字幕；字幕最多两行，每行不超过约 42 个字符。
- 章节标题、数字标注、代码高亮必须与旁白同拍出现。
- 导出前检查：无密码、无个人信息、无本地路径、无通知弹窗。

## 2. 演示数据

| 账号 | 密码 | 用途 |
|---|---|---|
| `clerk.a` | `DemoClerkA26` | 收银、售后提交、柜台交接 |
| `manager.demo` | `DemoManager26` | 审核收货/售后、历史、促销、冲销 |
| `admin.demo` | `DemoAdmin26` | 管理员维护/整单冲销 |
| `clerk.b` | `DemoClerkB26` | 跨人凭证 `SL-DEMO-01` |

关键演示单：

- 促销 `HOUSEHOLD90`：应收 **18.60 CNY**
- 收货 `RCV-DAY-6102`：24 行 + 3 张图
- 售后 `SL-SHOP-05`：新退款，预计 `-8.00`
- 历史 `00183021`：2 条流水 + Open source
- 缺陷 `cc50394` + `FinancialRecoveryTest#anotherClerkCannotReserveSomebodyElsesDraftWithAnIntent`

## 3. 逐镜头联动脚本

> 列说明：**画面**是实际点击/镜头；**屏幕文字**是要打在画面上的小字或标题；**字幕/旁白**是英文口播；**证据**用于报告/答辩对应。

| 时间 | 出镜/旁白 | 画面 / 操作 | 屏幕文字（overlay） | 英文字幕 / 旁白 | 证据 |
|---|---|---|---|---|---|
| 0:00–0:10 | Lu | 真实程序登录窗口，标题栏可见 | `P2 · Single-Store Supermarket` / `Lu Xinquan · Zhang Jiaming` | We are Lu Xinquan and Zhang Jiaming. This is our P2 supermarket system. | 开场 |
| 0:10–0:25 | Lu | 切到 `run.cmd` 启动窗口 2 秒：显示命令和 `[info] Using Java`，然后切回已打开的 GUI | `Isolated DB: data/video-run-20261211` / `Commit: <short HEAD>` | We start the packaged app against an isolated demo database, so the recording never touches the practice store. | 运行说明 |
| 0:25–0:50 | Lu | 打开 `docs/p2/evidence/ai-sessions/README.md`，滚动三行角色 | `3 roles: Chief Designer / Code Glove / Docs Glove` | We used GenAI in three separated roles: design, implementation, and documentation. | A.1 + ai-sessions |
| 0:50–1:20 | Lu | 打开 `03_checkout_metal_before_en.png`，再切 `04_checkout_flatlaf_modern_en.png` | `Checkout: single column → two columns` | The first checkout was a single-column Metal form. We rebuilt it as a two-column layout with a separate payment panel. | 1.1 / 1.2 |
| 1:20–1:50 | Lu | 打开 `14_receipt_upload_buttons_before.png`，再切 `15_receipt_upload_buttons_after_en.png` | `Receipt actions: regrouped + View original` | The receipt image actions were regrouped, and View original was added so the manager can inspect the exact uploaded sheet. | 1.1 / 1.2 |
| 1:50–2:05 | Lu | 打开报告 Appendix A.1 表 | `Appendix A.1 — GenAI tools` | The tools and models are listed here; the sanitized sessions are in the repository. | Appendix A.1 |
| 2:05–2:25 | Zhang | 登录 `clerk.a`；语言 English → 中文 → English；打开 Checkout | `Live language switch` / `clerk.a · Clerk` | This is the real Swing application. The language switch is live and keeps the form state. | 功能 |
| 2:25–3:00 | Zhang | 搜索 `pocket tissues` → `纸巾` → `zhijin` → `zj` → `00183001` | `EN / 中文 / pinyin / initials / leading zero` | Search accepts English, Chinese, full pinyin, initials and leading-zero barcodes. | Case A1 |
| 3:00–3:35 | Zhang | 加 `00183001`、`00183004`、`00183016`；指向右侧合计 | `HOUSEHOLD90 · HOME only` / `18.60 CNY` | Only HOUSEHOLD90 applies: HOME items are discounted, the DRINKS item is not. The payable is 18.60. | Case A2 |
| 3:35–3:55 | Zhang | 确认收款；打开 Check payments | `+18.60 CNY posted` | One payment is posted to clerk.a, and the shelf stock is reduced for the three items. | Case A2 |
| 3:55–4:20 | Zhang | 退出，登录 `manager.demo`；Inventory → Goods receipts → `RCV-DAY-6102`；滚动 24 行；打开 3 张原图 | `RCV-DAY-6102 · 24 lines · 3 sheets` | This pending receipt has 24 lines and three delivery sheets; zoom and paging work in the original viewer. | Case B1 |
| 4:20–4:45 | Zhang | 登录 `clerk.a`；After-sales → `SL-SHOP-05`；Return 1；上传 `refund-new.png`；预览 | `SL-SHOP-05 · Return 1 · estimate -8.00` | The clerk loads the original voucher, submits a return with a photo, and previews an 8.00 refund. | Case C2 |
| 4:45–5:10 | Zhang | 提交；退出，登录 `manager.demo`；Review and counter → Approve | `Approval ≠ money posted` | The manager approves, but approval alone posts no money. | Case C2 |
| 5:10–5:30 | Zhang | 退出，登录 `clerk.a`；打开 approved case；Begin handover；确认；打开 Check payments | `Handover posts -8.00 only now` | Only the counter handover posts the refund; it appears as -8.00 in Check payments. | Case C2 |
| 5:30–5:50 | Zhang | 打开 `available-zero.png` 或实时 Checkout 搜索 `82000004` | `Shelf 1 · Available 0 · reserved` | One unit is on the shelf, but it is reserved for handover, so checkout cannot sell it. | counter-revision |
| 5:50–6:05 | Zhang | 登录 `manager.demo`；History → Product movements；`00183021`；Open source | `50 rows · 00183021 · Open source` | Product movements defaults to the latest 50 rows; the exact barcode traces the opening and the sale. | Case D1 |
| 6:05–6:55 | Zhang | `README.md` 目录；`FEATURES.md`；IDE 打开 `Desktop`、`CheckoutPage`、`Sales`、`Store`、`InventoryDao`、`Sql` | `View → Service → Store Facade → DAO → Derby` | Pages only keep UI state; services own the business rules; Store owns the Derby transaction; SQL stays in DAO classes. | 代码结构 |
| 6:55–8:05 | Lu | 终端 `git show cc50394`，高亮 owner check；再跑回归测试 | `Bug: owner check moved before reserve` / `1/1 test passes` | The early AI code checked the draft but not the owner before reserving. Another clerk could reserve somebody else’s draft. The fix checks the owner first; the regression test passes. | commit `cc50394` + test |
| 8:05–8:25 | Both | 回到真实主界面或 Check payments | `322/322 JUnit` / `18/18 GUI` | The final verification recorded 322 JUnit tests and 18 GUI checks. | final-verify |
| 8:25–8:45 | Both | 两人画面/声音收尾 | `Thank you` | Lu: The app and evidence are in the repository. Zhang: Thanks for watching. | 收尾 |

**人员对应汇总：**

- **Lu Xinquan**：0:00–2:05（开场、AI 使用、设计修正）、6:55–8:05（AI 缺陷与回归测试）
- **Zhang Jiaming**：2:05–6:55（真实 UI 功能、代码结构）
- **Both**：8:05–8:45（验证数字与收尾）

> 如果 Lu 不方便录 6:55–8:05，可与 Zhang 交换该段；但两人的总出镜/出声段落必须保留，不能由一人包办。

## 4. 音画文联动规则

1. **先证据后结论**：数字/状态先出现，旁白再说；不要先说“18.60”再找数字。
2. **一个镜头只讲一件事**：每个镜头最多一个核心结论，避免“边点边说三个功能”。
3. **字幕短句**：一句字幕只保留一个主谓宾；长句拆成两条字幕。
4. **屏幕标注与旁白同词**：旁白说 `HOUSEHOLD90`，画面就标 `HOUSEHOLD90`；不要用同义词。
5. **代码段高亮**：`git show` 只高亮 owner check 的 hunk；测试输出高亮 `Tests run: 1, Failures: 0`。
6. **报告页不超过 8 秒**：Appendix A.1 只扫三行工具，随后切回 UI。
7. **不用生成式图片替代操作**：前后对比图是真实截图，但只作为证据；主要操作必须在运行程序里完成。
8. **字幕与口播同步**：SRT 草稿见 `video-subtitles.srt`；录制后按实际语速微调 ±0.3 秒，不要改内容。

## 5. 字幕轨（SRT）

已提供：[video-subtitles.srt](video-subtitles.srt)

- 英文优先；如课程允许中英双语，可在英文下加一行中文，但不要遮挡 UI。
- 每条字幕最多两行；数字、单号、类名保持原样，不要翻译。
- 录制后导入剪映/Premiere，按实际旁白对齐。

## 6. 录制检查表

- [ ] 最新 `p2/development`，记录 `git rev-parse --short HEAD`
- [ ] 使用独立 `--db ".\data\video-run-20261211"`，未污染 `data/p2-shop`
- [ ] 登录、双语、检索、加购、促销、收款均为真实操作
- [ ] 收货 24 行 + 原图查看器真实打开
- [ ] 售后包含真实的提交 → 审核 → 交接（或完整已完成状态）
- [ ] `available-zero` 或实时预留库存可解释
- [ ] History 50 行 / `00183021` / Open source 真实打开
- [ ] 代码结构页显示真实类名，不是纯概念图
- [ ] `cc50394` + 回归测试真实运行，显示 1/1 通过
- [ ] 两位成员都出声，各自有段落
- [ ] 成片 ≤10 分钟，字幕与画面同步
- [ ] 画面中无密码、微信、个人路径、聊天窗口

## 7. 不要做的事

- 不要用 PPT/生成式画面代替真实 UI 操作。
- 不要先念结论再补画面；证据应先出现。
- 不要伪造测试结果、commit 或截图。
- 不要用 AI 配音或 AI 生成旁白。
- 不要超过 10 分钟；宁可少演示一个次要页面。
