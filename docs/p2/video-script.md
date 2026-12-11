# P2 演示视频制作方案与逐镜头讲稿（v3 · 启动顺序修正版）

> 目标：≤10 分钟（目标 8:15–8:40），覆盖模板四项，真实 UI 操作优先。
>
> 本版按独立评审意见重排：**标题卡 → run.cmd 启动 → 应用登录 → GenAI 证据 → 实机演示**。不再先放登录页再倒回启动。
>
> 基线：录制提交以 `git rev-parse --short HEAD` 为准；验证基线为 `920b50d`（322 JUnit + 18 GUI assertions）。

## 0. 硬约束

1. 成片 ≤10 分钟，目标 8:15–8:40。
2. 两位成员都出声：
   - **Lu Xinquan**：0:00–1:10、6:40–8:15；
   - **Zhang Jiaming**：1:10–6:40；
   - **Both**：8:05–8:15。
3. 覆盖四项：
   - AI 使用与提示词工程；
   - 系统核心功能实机演示；
   - 整体代码结构；
   - 一个 AI 辅助引入、人工发现并修复的缺陷（展示 commit 与测试）。
4. 概念画面只允许出现在 **0:00–0:12 标题卡**；之后全部是真实 UI/真实文件。
5. 不出现密码、微信、私人聊天、Word 最近文件、test-cases 的密码表。项目路径可以保留；`C:\Users\<name>` 和个人目录如介意再遮。
6. MP4，H.264 + AAC，1920×1080，30 fps；英文旁白 + 英文字幕。

## 1. 制作方法

### 1.1 录制前

```powershell
cd "D:\dsh-work\外方课\PDC\teamwork\supermarket-management"

git rev-parse --short HEAD
git log -n 3 --oneline

.\mvnw.cmd -B --no-transfer-progress -DskipTests package

.\run.cmd --demo --db ".\data\video-run-20261211"
```

- 删除 `data/video-run-20261211` 后重新启动，保证首次数据一致；录完再删。
- 提前构建，避免录到 Maven 等待。
- 窗口 1600×900 或最大化；缩放 100%；关闭通知、微信、OneDrive、输入法候选窗。
- OBS 用**窗口采集**，不要全屏采集。

### 1.2 OBS 场景

建三个 Scene，设热键：

| Scene | 采集对象 | 用途 |
|---|---|---|
| `App` | Window Capture：`Supermarket · Shop practice` | 所有真实 UI |
| `Term` | Window Capture：Windows Terminal / PowerShell | 终端**之后补录**，不在本轮 3.1 录制 |
| `Docs` | Window Capture：同一个阅读器/浏览器窗口 | Tab 1 = A.1/A.2 PDF；Tab 2 = `ai-sessions/README.md` 的 Markdown 预览 |
| `Code` | Window Capture：IntelliJ IDEA | 3.4 代码结构；不用 VS Code |
| `Cards` | OBS Image Source：`01-genai.png` / `05-genai-flow.png` | 章节卡与流程图 |
| `Compare` | OBS Image Source：`checkout-before-after.png` | 收银台前后对比 |

`Term` 的路径可以保留；如果介意，只遮 `C:\Users\<name>` 和个人目录。`D:\...\supermarket-management` 和 `Opening database: ...video-run-20261211` 反而是项目真实位置与独立库的证据。  
`run.cmd` 只打印 `[info] Using Java`；`P2 desktop | ... SHA-256`、`Opening database`、`Store purpose` 是 Java 应用打印的，不要归因给 launcher。

### 1.3 录制策略

- 每个操作停 1–2 秒；先出现证据，再下结论。
- 登录压到 3 次：`clerk.a` → `manager.demo` → `clerk.a`。
- 不拍“退出→登录”之间的空镜；用剪切保留必要登录，其他用“已登录”镜头衔接。
- 代码只展示 4 个关键类，不逐行念。
- 关键数字/按钮真实上屏后再念；不要提前说。

## 2. 演示数据与真实标识

| 账号 | 密码 | 用途 |
|---|---|---|
| `clerk.a` | `DemoClerkA26` | 收银、售后提交、柜台接办 |
| `manager.demo` | `DemoManager26` | 收货、售后审核、History |

关键事实：

- 促销 `HOUSEHOLD90`：`4.00 + 10.00 = 14.00 × 90% = 12.60`，加 DRINKS `6.00`，应付 **18.60 CNY**。
- `00183001` 的干净 SHOP 初始库存是 **W15 / S8**（catalog 的 W12/S8，加上种子收货 RCV 的 3 件 W）。卖出一件后是 **W15 / S7**；如果打开就是 15/7，说明这个库已经有一次销售，不是干净库。
- 收货单：`RCV-<date>-6102`（24 行、3 张图）；`<date>` 是录制当天 8 位日期，不是 `DAY`。
- 售后凭证：`SL-SHOP-05`；提交后生成 `AS-<date>-63xx`。
- 审核只记录，**不入账**；柜台接办后确认才入账。
- `Expected refund ¥8.00` → `Actually refunded ¥8.00` / `Remaining 1 / ¥8.00`；`-8.00` 在 Check payments。
- 不要使用 `82000004` 或 `available-zero.png`：那是 GRADING 样例的换货预留，不是 SHOP 退款场景。
- History 首次空白条码加载 **latest 50**；`GuiShopLists` 的 18 是 **GUI assertions**，不是 18 个用例。

## 3. 逐镜头脚本

### 3.1 开场、启动与 GenAI（0:00–1:10，Lu）

| 时间 | 画面/操作 | 屏幕文字（overlay） | 英文字幕/旁白 | 证据 |
|---|---|---|---|---|
| 0:00–0:12 | **概念标题卡**：`docs/p2/video-assets/title-card.png`；深色真实截图背景；不出现可点击 UI | — | We are Lu Xinquan and Zhang Jiaming. This is our P2 single-store supermarket system. | 开场 |
| 0:12–0:24 | 真实 `run.cmd` 终端：显示命令和 `[info] Using Java`；路径遮挡；然后切 App。若录“双击启动”，双击 `run-video.cmd`（等价于 `--demo --db .\data\video-run-20261211`） | — | We start the packaged app against an isolated demo database, so the recording never touches the practice store. | 运行说明 |
| 0:24–0:30 | App 窗口**刚出现**的登录页，停 3 秒 | — | The application is now at the sign-in screen. | 启动→登录 |
| 0:30–0:38 | 报告 A.1 工具表（干净阅读视图） | — | We used three tool families: Codex, Antigravity and DeepSeek. | A.1 |
| 0:38–0:50 | A.2 一条提示词（建议 #3 设计模式或 #4 收银台） | — | Each prompt included scope, constraints and acceptance criteria. AI produced a draft; humans reviewed or rejected it. | A.2 |
| 0:50–1:00 | 同一个窗口切到 Tab 2：`docs/p2/evidence/ai-sessions/README.md` 的 Markdown 预览，展示角色/会话清单 | — | The sessions are archived in the repository. DeepSeek was used for local checks and has no complete standalone session log. | ai-sessions |
| 1:00–1:10 | 收银台 `03`→`04` 前后对比，标注 sample store | — | The first checkout was a single-column Metal form. We rebuilt it with a separate payment panel. | 1.1 |

> 概念内容只占 12 秒；之后必须出现真实启动和真实登录。

**3.1 分段录制方式（不用全屏采集）：**

终端片段之后补录，不参与本轮窗口录制。实际录制顺序：

1. `Title`：标题卡 12 秒；
2. `App`：应用先启动到登录页，录 6 秒；
3. `Card01`：2 秒；
4. `PDF`：A.1 工具表 6 秒；
5. `CardFlow`：3 秒；
6. `PDF`：A.2 一条 prompt 9 秒；
7. `Docs`：同一个窗口，Tab 1 的 A.2 9 秒；Tab 2 的 `ai-sessions/README.md` Markdown 预览 10 秒；
8. `Compare`：收银台前后对比 10 秒。

剪辑顺序仍是：标题 → **终端补录 12 秒** → 登录页 → 章节卡/报告页。终端补录用 Window Capture 单独拍，不需要显示器采集。

这一段可直接用：

- 标题卡：`docs/p2/video-assets/title-card.png`
- GenAI 章节卡：`docs/p2/video-assets/cards/01-genai.png`
- 工作流图：`docs/p2/video-assets/cards/05-genai-flow.png`
- A.1/A.2：`docs/p2/report/P25_26368429_26367354_P2_English_draft.pdf` 第 5 页
- 收银台前后对比：`docs/p2/video-assets/checkout-before-after.png`
- 角色/会话：`docs/p2/evidence/ai-sessions/README.md` 的 Markdown 预览（与 PDF 放在同一个窗口的两个 Tab）

> 同一个窗口：Tab 1 放 A.1/A.2 PDF，Tab 2 放 `ai-sessions/README.md` 的 Markdown 预览；F11 全屏，录制时 `Ctrl+Tab` 切换。不要另开 VS Code 或第二个阅读器。

> 章节卡是 2–3 秒切出，插在 A.1/A.2 之前，不改变旁白轴。

### 3.2 收银：登录、双语、检索、促销（1:10–3:15，Zhang）

| 时间 | 画面/操作 | 屏幕文字（overlay） | 英文字幕/旁白 | 证据 |
|---|---|---|---|---|
| 1:10–1:20 | 登录 `clerk.a`（密码点状）→ Sign in | — | This is the real Swing application. We sign in as a clerk. | 登录 |
| 1:20–1:30 | 打开 Checkout；顶栏 English→中文→English | — | The language switch is live; it does not restart the app. | 双语 |
| 1:30–1:40 | 在搜索框输入 `00183001`，切中文，输入仍在；清空 | — | Switching language keeps the current input. | 双语 |
| 1:40–2:10 | 依次搜 `pocket tissues` → `纸巾` → `zhijin` → `zj` → `00183001` | — | Search accepts English, Chinese, full pinyin, initials and leading-zero barcodes. | Case A1 |
| 2:10–2:20 | 加入 `00183001`；再搜 `00183002`，篮子行仍在 | — | A new search does not clear the existing basket line. | Case A1 |
| 2:20–2:55 | 加 `00183004`、`00183016`；指右侧小计/优惠/合计 | 18.60 CNY | Only HOUSEHOLD90 applies: HOME items are discounted, DRINKS is not. The payable is 18.60. | Case A2 |
| 2:55–3:15 | 确认收款；Check payments 显示 `+18.60`；重搜 `00183001` 指 S 8→7（干净 SHOP 初始为 W15/S8） | — | One payment is posted, and shelf stock drops by one. | Case A2 |

### 3.3 售后：提交 → 审核 → 接办（3:15–6:00，Zhang）

| 时间 | 画面/操作 | 屏幕文字（overlay） | 英文字幕/旁白 | 证据 |
|---|---|---|---|---|
| 3:15–4:05 | After-sales → Process with voucher → `SL-SHOP-05` → 加载原单 → Return 1 → 原因/去向 → Add photo → Preview `Expected refund ¥8.00` → `Submit for manager review`；记 `AS-<date>-63xx` | Expected refund ¥8.00 | The clerk submits a return with a photo. This step creates an application; it moves no money. | Case C2 |
| 4:05–4:15 | Sign out → 登录 `manager.demo` | — | We switch to the store manager. | 登录 |
| 4:15–4:50 | Inventory → Goods receipts → Pending review → `RCV-<date>-6102`；指 `Lines … of 24`；按 End；打开第 1 张图，翻到第 2 张 | — | This receipt has 24 lines and three delivery sheets. The viewer supports paging. | Case B1 |
| 4:50–5:10 | History → Product movements（latest 50）→ `00183021` → `Trace movements` → 2 行 → `-1` → `Open source` → `3.00` | — | Product movements defaults to the latest 50. The exact barcode traces the opening and the sale; Open source opens the original. | Case D1 |
| 5:10–5:25 | After-sales → Review and counter → Awaiting review → 打开 AS；看照片；`Expected refund ¥8.00`；`Approve this version` | — | The manager approves the application. Approval alone posts no money. | Case C2 |
| 5:25–5:35 | Sign out → 登录 `clerk.a` | — | Only the original clerk can continue the counter handover. | 登录 |
| 5:35–6:00 | 打开 AS → `Check amounts and take this case` → `Ready for physical handover` → `Confirm refund paid`；重开 AS：`Actually refunded ¥8.00` / `Remaining 1 / ¥8.00`；Check payments `-8.00`，指同一 AS 号 | Expected → Actual · ¥8.00 | Only the counter confirmation posts the refund. This is why approval and handover are separate. | Case C2 |

### 3.4 代码结构（6:00–6:40，Zhang）

| 时间 | 画面/操作 | 屏幕文字（overlay） | 英文字幕/旁白 | 证据 |
|---|---|---|---|---|
| 6:00–6:40 | 直接播放已生成的 `docs/p2/video-assets/3.4-code-structure.mp4`（40 秒，静音）；按下方旁白配音 | — | Pages keep UI state. Services own business rules. Store owns the transaction and idempotency records. SQL stays in DAO/Sql; pages never open JDBC. | 代码结构 |

> 3.4 已做成 5 页可视化片段：`3.4-code-structure.mp4`，1920×1080、30 fps、40 秒、无音轨。直接把这条视频放在 6:00–6:40，后期配 Zhang 的旁白即可，不必再翻 IntelliJ。
>
> 如果老师要求“真实 IDE 操作”，再用下面的 IntelliJ 备用方案；否则用视频更稳、节奏更好。

**3.4 备用实拍方案（OBS `Code` 场景）：**

1. 6:00–6:02：`cards/03-code.png`（2 秒）；
2. 6:02–6:05：`cards/06-write-path.png`（3 秒）；
3. 6:05–6:15：IntelliJ `CheckoutPage.java` 第 11/282/350 行 + `Desktop.java`；
4. 6:15–6:26：`Sales.java` 第 91/155 行 + `Store.java` 第 156/159/191 行；
5. 6:26–6:36：`InventoryDao.java` 第 15 行 + `Sql.java` 第 10 行；
6. 6:36–6:40：停在项目树/`06-write-path` 图，收尾。

> 使用 IntelliJ IDEA，不用 VS Code；字体 18–20，隐藏 Run/Git/通知，只留 Project 树和编辑器。

> 不要说“所有 SQL 都在 DAO”；`Store`、`Finance` 也有 SQL。准确说法是“页面不碰 JDBC，SQL 收在 DAO/Sql 辅助类，事务在 Store”。

### 3.5 AI 缺陷与验证（6:40–8:15，Lu）

| 时间 | 画面/操作 | 屏幕文字（overlay） | 英文字幕/旁白 | 证据 |
|---|---|---|---|---|
| 6:40–7:00 | 终端 `git log -1 094f37e` + `git show --stat cc50394`；说明 AI-assisted 引入、人工发现 | 094f37e → cc50394 | This defect came from the AI-assisted implementation. The owner check was missing before a financial request was reserved. | 094f37e / cc50394 |
| 7:00–7:25 | `git show cc50394` 高亮 diff：先校验 draft owner，再写 op_intent | `owner check before op_intent` | The fix checks the draft owner before writing the intent. Another clerk can no longer reserve somebody else's draft. | cc50394 |
| 7:25–7:50 | 运行测试；显示 `Tests run: 1, Failures: 0, Errors: 0` | `1/1 passes` | The regression test signs in as a second clerk and asserts no intent is created. It passes. | FinancialRecoveryTest |
| 7:50–8:05 | 切 `verify.log` 的 `Tests run: 322` 行；切 `gui-shop-lists.log` 的 `GUI assertions passed: 18` 行 | 322/322 JUnit · 18/18 GUI assertions | The verified source has 322 JUnit tests and 18 GUI assertions. | final-verify |
| 8:05–8:15 | 两人画面/声音收尾；App 背景 | — | Lu: The app and evidence are in the repository. Zhang: Thanks for watching. | 收尾 |

## 4. 屏幕文字：只保留 6 个

不要在每一行都加标签。全片只保留：

1. `18.60 CNY`
2. `Expected refund ¥8.00`
3. `Expected → Actual · ¥8.00`
4. `UI → Service → Store → DAO → Derby`
5. `094f37e → cc50394`
6. `322/322 JUnit · 18/18 GUI assertions`

标题卡上的文字已经烘焙进 `title-card.png`，不算 overlay。  
其他信息交给旁白和字幕；不要加“live language switch”“basket line stays”这类说明性标签。

### 4.1 视觉插入（参考视频的节奏）

这些是**画面铺满成片的切出**，不是“显示器全屏采集”；每个 2–4 秒，插在章节边界，不改变旁白时间轴。

| 插入点 | 素材 | 时长 | 用途 |
|---|---|---|---|
| 0:30 | `cards/01-genai.png` | 2s | 进入 GenAI 段 |
| 0:38 | `cards/05-genai-flow.png` | 3s | Prompt → draft → human review |
| 3:15 | `cards/02-live.png` | 2s | 进入真实 UI 段 |
| 6:00 | `cards/03-code.png` | 2s | 进入代码结构 |
| 6:03 | `cards/06-write-path.png` | 3s | UI → Service → Store → DAO → Derby |
| 6:40 | `cards/04-defect.png` | 2s | 进入缺陷与测试 |

> 参考视频的做法是“章节卡 + 图示 + 真实 UI 交替”。不要每段都加卡，也不要把 UI 操作换成卡；卡只负责换气和定位。

## 5. 必须遵守的 UI/事实

- 真实按钮：
  - `Submit for manager review`
  - `Approve this version`
  - `Approve into warehouse`
  - `Check amounts and take this case`
  - `Confirm refund paid`
  - `Trace movements`
  - `View original`
- 不要使用：
  - `RCV-DAY-...`（这是手册占位符）
  - `82000004` / `available-zero.png`（GRADING 样例）
  - “Begin handover”（没有这个按钮）
  - “18 GUI checks”（应为 18 GUI assertions）
- 终端/日志路径可以保留；如介意，只遮 `C:\Users\<name>` 和个人目录；不要悬停数据库标签（tooltip 是绝对路径）。
- `18.60`、`8.00`、`-8.00`、`322/322`、`18/18` 必须真实上屏后再念。

## 6. 字幕与音画同步

- SRT 见 [video-subtitles.srt](video-subtitles.srt)。
- 每个镜头先出画面证据，再出对应旁白；不要提前说。
- 字幕一行不超过约 42 字符，最多两行。
- 报告页停留 ≤8 秒；日志页 5–8 秒；代码文件 8–10 秒。
- 说话人必须与 `出镜/旁白` 列一致；两人都必须有真实出声段落。

## 7. 录制检查表

- [ ] 开头是标题卡 → `run.cmd` → 登录页，不是登录→启动
- [ ] 登录只出现 3 次：clerk.a → manager.demo → clerk.a
- [ ] 收银 `18.60`、S 8→7 真实上屏（干净 SHOP 初始 W15/S8）
- [ ] 收货用 `Lines … of 24` 导航，只开 1 张图 + 页码
- [ ] 售后使用 Expected/Actual + Remaining，未用 available-zero
- [ ] History 用 latest 50 overlay + 日志，不强行数 50 行
- [ ] 代码只展示 4 组类
- [ ] 缺陷展示 094f37e + cc50394 + 1/1 测试
- [ ] 322/18 先切日志再念
- [ ] 两位成员都出声
- [ ] 成片 8:15–8:40，≤10 分钟
- [ ] 无密码、无微信/通知；项目路径可保留

## 8. 不要做的事

- 不要先给结果再补过程。
- 不要用 GRADING 截图冒充 SHOP 场景。
- 不要用“概念画面”替代真实 UI 操作。
- 不要伪造按钮、单号、测试结果或 commit。
- 不要超过 10 分钟；宁可删次要镜头。
