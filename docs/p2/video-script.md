# P2 演示视频制作方案与文字讲稿

> 目标：≤10 分钟（建议成片 8:50–9:20），覆盖模板要求的四项内容，**以真实 Swing UI 操作为主**，概念性画面只用于开场标题和代码结构，不替代实际交互。
>
> 当前基线：`p2/development @ 920b50d`（或录制时最新提交）；报告为 `P25_..._P2_中文审阅稿_v4`；测试日志为 `docs/p2/evidence/final-verify/`。

## 0. 硬约束

1. **时长 ≤10 分钟**，超过会扣分；建议 9 分钟左右。
2. **两位成员都必须出声**，不能只由一人旁白。
3. 覆盖四项：
   - AI 使用与提示词工程；
   - 系统功能演示；
   - 代码结构；
   - AI 生成代码的问题与修正。
4. 真实 UI 交互优先：登录、检索、加购、促销、售后、收货、查询、重启持久化都要在真实运行的程序里完成。
5. 不出现真实个人信息、密码、聊天记录、微信路径、本机绝对路径。
6. 视频为 MP4，H.264 + AAC，1920×1080，30 fps 即可；英文旁白 + 英文字幕。

## 1. 推荐制作方法

### 1.1 录制前准备

```powershell
cd "D:\dsh-work\外方课\PDC\teamwork\supermarket-management"

# 确认最新提交
git rev-parse --short HEAD
git log -n 3 --oneline

# 构建可执行 JAR
.\mvnw.cmd -B --no-transfer-progress -DskipTests package

# 用独立测试库录制，避免污染 data/p2-shop
.\run.cmd --demo --db ".\data\video-run-20261211"
```

- 先删除 `data/video-run-20261211`（仅测试库）后重新启动，保证首次启动的初始数据一致。
- 录完后再删除该测试库；不要动 `data/p2-shop`。
- 窗口固定 1600×900 或 1920×1080，缩放 100%，关闭通知、微信、浏览器无关页面。
- 使用 OBS Studio 或 Windows Game Bar（`Win+G`）录屏；鼠标点击加高亮。
- 旁白单独用麦克风录，后期对齐；不要用 TTS、变声或 AI 配音。
- 先录一条完整流程作为备份，再按段落补录。

### 1.2 录制策略

- **真实操作**：所有业务结果都来自真实点击；不要用 PPT 假装点击。
- **少量概念画面**：只允许开场标题、架构示意、代码结构页；系统功能部分必须全屏真实 UI。
- **操作节奏**：每一步停 1–2 秒，让评审看清点击和结果；不要快速连点。
- **失败/异常不要剪掉全部**：至少保留一次“护栏/错误提示”或“前后对比”，体现真实测试。
- **代码段**：用 IDE 或资源管理器打开真实文件，只展示关键类/方法，不逐行念代码。

### 1.3 后期

- 剪掉等待、输入法候选框、无关窗口。
- 加英文字幕；中文只作为小声提示或不上字幕。
- 关键数字用右下角小字标注：`18.60 CNY`、`-8.00`、`322/322`、`18/18`。
- 导出前检查：无个人信息、无密码、无本地绝对路径、无微信/QQ 弹窗。

## 2. 演示数据与账号

使用 SHOP 演示库：

| 账号 | 密码 | 用途 |
|---|---|---|
| `clerk.a` | `DemoClerkA26` | 收银、发起售后、柜台交接 |
| `manager.demo` | `DemoManager26` | 审核收货/售后、历史、促销、冲销 |
| `admin.demo` | `DemoAdmin26` | 管理员维护/整单冲销 |
| `clerk.b` | `DemoClerkB26` | 跨人凭证 `SL-DEMO-01` |

关键演示单：

- 促销：`HOUSEHOLD90`，应收 **18.60 CNY**
- 收货：`RCV-DAY-6102`（24 行 + 3 张图）
- 售后：`SL-SHOP-05`（新退款）；`AS-DAY-6301`–`6304`（四种状态）
- 历史：`00183021`（2 条流水、Open source）
- 缺陷演示：`cc50394` + `FinancialRecoveryTest#anotherClerkCannotReserveSomebodyElsesDraftWithAnIntent`

> 视频里不要展示真实密码以外的账号；这些是 fictional demo 数据，报告中也已说明。

## 3. 时间轴与逐段讲稿

### 0:00–0:20 开场（Lu Xinquan）

**画面**：真实程序登录窗口或主界面，左上角显示项目名；两人小窗/声音。不要用纯概念大图。

**English voiceover**

> We are Lu Xinquan and Zhang Jiaming. This is our P2 single-store supermarket management system. In the next nine minutes we will show the real desktop application, how we used GenAI, the code structure, and one concrete defect we found and fixed.

**操作**：显示 `run.cmd` 启动后的命令行窗口 2 秒，能看到 JAR、数据库路径、store purpose，然后切换到登录界面。

### 0:20–2:00 AI 使用与提示词工程（Lu Xinquan）

**画面**：
1. 真实程序登录界面切换 English / 中文（实际 UI，不要概念图）。
2. 打开 `docs/p2/evidence/ai-sessions/README.md`，滚动展示 GPT/Codex 与 Antigravity 的职责分离和脱敏日志。
3. 打开 `docs/p2/evidence/design-revision/screens/` 中的真实前后对比图：
   - `03_checkout_metal_before_en.png` → `04_checkout_flatlaf_modern_en.png`（收银台单栏 → 两栏）；
   - `14_receipt_upload_buttons_before.png` → `15_receipt_upload_buttons_after_en.png`（入库审核图片按钮组，含新增 View original）。
   
   `docs/p2/evidence/counter-revision/screens/` 是柜台并发/草稿照片的运行证据，不要当作 UI 设计前后对比图。
4. 打开报告 Appendix A 的 AI 工具表（真实文档页面）。

**English voiceover**

> We used GenAI in three separated roles: a chief designer for requirements and architecture, a code glove for implementation, and a docs glove for specifications and delivery records. The prompts and sanitized sessions are archived in the repository.
>
> The human decision was not “accept everything”. For example, the first checkout page had a cash-confirmation checkbox that did not match the real workflow. We removed it and rebuilt the checkout as a two-column layout. The receipt review buttons were also moved from floating above the input fields to the bottom of the whole document, because the button is the final decision for the entire receipt, not a field-level action.
>
> We kept the four-document baseline: Spec, PRD, ERD and shared boundaries. That baseline limited what GenAI could add, and every AI suggestion had to be reviewed against the requirements.

**操作提示**：展示截图时鼠标指向“before/after”标签；不要只放概念渲染图。

### 2:00–5:20 系统功能演示（Zhang Jiaming）

#### 2:00–2:30 登录与双语

**操作**：
1. 登录 `clerk.a / DemoClerkA26`。
2. 点击语言切换 English → 中文 → English，展示同一页面文字变化。
3. 打开 Checkout。

**English voiceover**

> This is the real Swing application, not a mock-up. The language switch is live and does not reset the current form. We sign in as a clerk and open the checkout workspace.

#### 2:30–3:35 收银检索与动态促销

**操作**：
1. 在搜索框输入 `pocket tissues`，再输入 `纸巾`、`zhijin`、`zj`，展示同一组商品。
2. 输入 `00183001`，选中；加入购物车。
3. 输入 `00183004`，加入；输入 `00183016`，加入。
4. 展示右侧合计：`18.60 CNY`，并指出 `HOUSEHOLD90` 只作用于 HOME 行。
5. 点击确认收款。
6. 打开 Check payments，展示 `+18.60`。

**English voiceover**

> Search accepts English, Chinese, full pinyin, initials and leading-zero barcodes. The basket keeps stable lines while the search text changes. Here the HOME items are discounted by HOUSEHOLD90, while the DRINKS item is not. The final payable is 18.60 CNY. After confirmation, the payment appears in the clerk’s Check payments page.

#### 3:35–4:20 收货与原始图片

**操作**：
1. 退出，登录 `manager.demo / DemoManager26`。
2. Inventory → Goods receipts → 打开 `RCV-DAY-6102`。
3. 滚动 24 行，选择不同行；打开 3 张 delivery sheets 的原图查看器，缩放/翻页。
4. 打开无图的 `RCV-DAY-6106`，展示零图片也能查看。

**English voiceover**

> This is the 24-line pending receipt. Each line can be selected, and the original delivery sheets open in the image viewer with zoom and paging. A receipt without an image is still reviewable; the image is evidence, not a hard gate.

#### 4:20–5:20 售后与柜台交接

**操作**：
1. 退出，登录 `clerk.a`。
2. After-sales → 输入 `SL-SHOP-05`，加载原销售。
3. Return 1，填写原因/去向，上传 `test-cases/after-sales/refund-new.png`，预览 `-8.00`，Submit。
4. 退出，登录 `manager.demo`；After-sales → Review and counter，打开刚生成的 `AS-DAY-*`，Approve。
5. 退出，登录 `clerk.a`；打开 approved case，Begin handover，确认退 `8.00`。
6. 打开 Check payments，展示 `-8.00`。

**English voiceover**

> After-sales starts from a voucher, not from a free-text customer name. The clerk loads the original sale, submits a return with a photo, and the manager reviews it. Approval alone posts no money. The clerk then performs the counter handover, and only that confirmation posts the refund. This separation is the control that prevents approval from silently moving cash.

> 如果时间不够，这一段可只做到 Approve，再直接打开已完成的 `AS-DAY-6303` 展示 `-8.00`；但必须保留至少一次真实的“提交 → 审核 → 交接”操作。

### 5:20–6:30 代码结构（Zhang Jiaming）

**画面**：
1. 打开 `README.md` 目录结构。
2. 打开 `FEATURES.md` 角色权限表，滚动 5 秒。
3. IDE 打开关键类：`Desktop`、`CheckoutPage`、`Sales`、`Store`、`InventoryDao`、`Sql`。
4. 用一张简单分层图（真实 README/代码结构截图，不用生成式概念画）标出：
   - View：`Desktop` / `*Page`
   - Service：`Sales` / `AfterSale` / `Inventory` / `Receipt` / `Finance`
   - Facade：`Store.read/write/transaction`
   - DAO：`InventoryDao` / `SalesDao` / `Sql`
   - DB：Derby Embedded

**English voiceover**

> The UI is separated from the business services. A page only keeps bilingual state and input; pricing, stock, after-sales and money go through service classes. All writes go through the Store facade, which owns the Derby transaction, commit ordinal and idempotency records. SQL stays in DAO classes, not in Swing pages. This is the MVC + Facade + DAO structure we actually use.

**操作提示**：只展示类名和 1–2 个方法签名；不要逐行读代码。

### 6:30–8:30 AI 缺陷与修正（Lu Xinquan）

**画面**：
1. 终端：
   ```powershell
   git show --stat cc50394
   git show cc50394
   ```
   高亮关键 diff：先检查 draft owner，再 reserve financial request。
2. 讲解 bug：另一个 clerk 可能抢占别人的草稿并留下 intent。
3. 运行回归测试：
   ```powershell
   .\mvnw.cmd -Dtest=FinancialRecoveryTest#anotherClerkCannotReserveSomebodyElsesDraftWithAnIntent test
   ```
4. 展示 `Tests run: 1, Failures: 0, Errors: 0` 和 `BUILD SUCCESS`。
5. 打开测试方法所在行，指出断言：未授权者不产生 intent、不改变状态。

**English voiceover**

> This is one concrete AI-generated defect. The early flow checked whether a draft existed, but did not check that the current clerk owned it before reserving a financial request. Another clerk could reserve somebody else’s draft and leave an intent behind.
>
> The fix moved the ownership check before the reservation. The regression test signs in as a second clerk, attempts the operation, and asserts that no intent is created and the original state is unchanged. This is the kind of problem that a normal happy-path click will not reveal.

**操作提示**：终端字号放大；`git show` 只滚动关键 hunk，不要展示整页 diff。

### 8:30–8:55 收尾（两人）

**画面**：回到真实主界面或 Check payments；右下角小字显示 `322/322 JUnit`、`18/18 GUI checks`。

**English voiceover (both)**

> Lu Xinquan: The final verification recorded 322 JUnit tests and 18 GUI assertions.
>
> Zhang Jiaming: The application, the sanitized AI logs, the test manual and the delivery evidence are all in the repository.
>
> Both: Thank you for watching.

## 4. 录制检查表

- [ ] 已在 `p2/development` 最新提交（录制时记录 `git rev-parse --short HEAD`）
- [ ] 使用独立 `--db ".\data\video-run-20261211"`，没有污染 `data/p2-shop`
- [ ] 登录、检索、加购、促销、确认收款均为真实操作
- [ ] 售后包含至少一次提交/审核/交接；或展示已完成状态并解释流程
- [ ] 收货 24 行 + 原图查看器真实打开
- [ ] History 50 行 / 00183021 / Open source 真实打开
- [ ] 代码结构页显示真实类名，不是纯概念图
- [ ] `cc50394` 缺陷 + 回归测试真实运行
- [ ] 两位成员都出声，且各自有明确段落
- [ ] 成片 ≤10 分钟，MP4 可播放，字幕无错别字
- [ ] 画面中无密码、微信、个人路径、聊天窗口

## 5. 不要做的事

- 不要用 PPT/生成式画面代替真实 UI 操作。
- 不要伪造测试结果、commit 或截图。
- 不要用 AI 配音或 AI 生成旁白。
- 不要把 `data/`、真实账号密码、私人聊天记录录进视频。
- 不要超过 10 分钟；宁可少演示一个次要页面，也不要超时。
