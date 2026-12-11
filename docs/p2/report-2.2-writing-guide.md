# 报告 2.2 撰写建议（学生本人自写）

> 对象：`P25_..._P2_中文审阅稿_v4.docx` 的 `2.2 GenAI 与设计模式落地反思`。
>
> 注意：本节最终必须由学生本人用自己的语言写，不能由 AI 生成、代写或 AI 润色/翻译。下面只给结构、事实和问题清单，不提供可直接粘贴的成稿。

## 1. 模板到底在问什么

2.2 不是“我们用了哪些设计模式”的清单，而是三个问题：

1. **引入这些设计模式时，是否借助了 GenAI？**
2. **在 AI 生成的代码里发现了哪些问题？**
   - 只挂了模式名，没有真正解耦；
   - 过度设计；
   - 违背事务边界；
   - 其他具体问题。
3. **这些问题是怎么修正的？**

所以每一段最好都回答“AI 做了什么 / 问题是什么 / 人工怎么改 / 证据是什么”。

## 2. 当前 v4 稿的判断

当前 `2.2` 已有三段草稿，方向不是完全错，但结构需要调整：

### 可以保留的

- 承认后台设计借助了 AI；
- 强调 Spec → PRD → ERD → 共享规范 → 代码 → 测试的结构化流程；
- 提到 MVC 前后端边界、Facade/事务、重复入账和恢复问题；
- 有“设计模式克制”的意识。

### 需要调整的

1. **第一段“过期提醒”更像 2.1 的需求取舍**
   - 它主要说明“不要为了覆盖场景而加功能”，不是设计模式落地问题。
   - 可以保留一小段作为“AI 建议加模块，但我们拒绝”的例子，但不要占 2.2 的主线。
   - 2.2 的主线应是 DAO / MVC / Facade / Static Factory 这些模式在 AI 代码里是否真的落地。

2. **第二段和 1.2 重复太多**
   - 1.2 已经详细讲了按钮对齐、前端字段、空输入卡死。
   - 2.2 应聚焦“边界/分层”而不是再次讲 UI 细节。
   - 可以写“如 1.2 所述，前端字段暴露问题在架构上对应 MVC 边界”，然后直接进入模式层。

3. **第三段有口语/笔误**
   - 例如“的的”“Façade”“我们不能把代码写死”等；
   - 最终英文稿要简单、准确，不要保留中文口语直译。

4. **没有明确回答“仅挂模式名、未真正解耦”**
   - 模板举例里的这个问题，最好正面回应：
     - AI 可能生成了 `Dao`/`Facade` 类名，但页面仍直接持有 SQL/Connection；
     - 或者 Service 仍依赖 Swing 组件；
     - 或事务边界只在部分入口生效。
   - 如果你没有发现“只挂名”的具体例子，就诚实写“没有发现仅挂名，但发现了 X”，不要编。

## 3. 建议的 2.2 结构（4 段，约 500–700 英文词）

### 第 1 段：AI 参与方式与人的边界

回答：

- 设计模式不是 AI 独立决定的；
- AI 参与生成/建议，人工按冻结四件套审查；
- 你们的判断标准：是否真正解耦、是否必要、是否守住事务边界；
- 一句话点出后面要讲的三类问题。

可引用：

- `docs/p2/Project_Spec.md`、`Project_PRD.md`、`Project_ERD.md`、`Shared_Boundaries_and_Interface_Spec.md`
- 报告 2.1 的设计模式表

不要写：

- “AI 帮我们设计了架构”这种把人的决定让给 AI 的表述。

### 第 2 段：DAO + MVC：AI 代码的边界问题

回答：

- AI 初版是否让 Swing 页面直接接触 SQL/Derby 字段/Connection？
- 是否把后端字段直接显示给前端？
- 空输入/查无记录时是否被当成后端异常？
- 你们怎么改：
  - SQL 收进 `InventoryDao` / `SalesDao` / `Sql`；
  - 页面只调用 Service/Facade；
  - 查询前做空值和边界校验；
  - 前端过滤后端字段。

可引用证据：

| 证据 | 用途 |
|---|---|
| `InventoryDao`、`SalesDao`、`Sql` | SQL/DAO 边界 |
| `Desktop`、`CheckoutPage`、`AfterSalePage`、`RecoveryPage` | Swing 页面不直接写 SQL |
| `Sales.quote` / `Sales.confirm` / `Store.write` | 页面→Service→Facade |
| 提交 `d9a8c39`、`9146568` | 收银/边界/字段显示修正 |
| `SalesDatabaseTest`、`GuiPaymentLookup` | 脱离 GUI 的数据库测试 / 查询护栏 |

这段的重点不是“按钮放哪里”，而是“页面是否越过后端边界”。

### 第 3 段：Facade + 事务：AI 初版只覆盖了部分入口

回答：

- AI 初版是否只在销售/售后做了恢复，漏了期初/报损/转账？
- 出错后是否可能重复记账？
- 你们怎么改：
  - 所有写入统一走 `Store.read/write/transaction`；
  - 记录 `op_intent` / `op_result`，用 `request_key` 防重复；
  - 区分“未提交 / 已提交但响应丢失 / 可恢复”；
  - 对期初、报损、转账等入口补测试。

可引用证据：

| 证据 | 用途 |
|---|---|
| `Store.read/write/transaction` | 统一事务门面 |
| `op_intent` / `op_result` / `request_key` | 幂等与恢复 |
| 提交 `195c057` | 期初/报损按原始请求对账 |
| 提交 `be46616` | 中断/重试恢复缺口 |
| `FinancialRecoveryTest`、`StockRegistrationRecoveryTest`、`TransferTransactionTest` | 丢响应、重复入账、转账事务 |

这里要正面写“事务边界”而不是只说“我们加了 Facade”。

### 第 4 段：模式克制与最终判断

回答：

- 哪些模式真正落地：DAO、MVC、Facade、Static Factory；
- 哪些 AI 建议被拒绝/缩小：例如资格策略类、`BusinessTransaction` 继承、过期提醒；
- 为什么：避免“为了模式而模式”、避免过度设计、避免把不同事务硬塞进一个继承层次；
- 最后承认代价：接口/分层增加适配工作，不是“有接口就一定可扩展”。

可引用：

- `Store.open` / `ShopAfterSaleNotes.forStore` / `Receipt.Slot.selected`（Static Factory）
- 报告中 2.1 的模式表
- 视频/代码结构段

## 4. 推荐的事实对照表

写之前先填这张表，再写英文段落；表格本身不必放进报告。

| 模式 | AI 初版的问题 | 人工修正 | 代码/提交/测试 |
|---|---|---|---|
| DAO | 页面/服务直接碰 SQL 或 Derby 字段；前端显示后端字段 | SQL 收进 DAO；页面通过 Service；前端过滤 | `InventoryDao`、`SalesDao`、`Sql`；`d9a8c39`、`9146568` |
| MVC | 空输入/查无记录被当成异常；页面卡死；页面知道后端字段 | 输入边界校验；查询护栏；页面只做展示 | `CheckoutPage`、`AfterSalePage`、`RecoveryPage`；`GuiPaymentLookup` |
| Facade/事务 | 恢复只覆盖销售/售后，期初/报损可能重复记账 | 统一 `Store.write`；intent/result；request_key | `Store`；`195c057`；`FinancialRecoveryTest`、`StockRegistrationRecoveryTest` |
| Static Factory | 启动/库升级/配置校验散落 | 统一 `Store.open`、`ShopAfterSaleNotes.forStore` | `Store`、`ShopAfterSaleNotes`、`Receipt.Slot` |
| 过度设计 | AI 建议加策略类/模板基类/过期提醒 | 拒绝不必要的抽象和模块 | 报告 2.1；设计评审记录 |

## 5. 可直接使用的英文句型（自己填内容）

不要整段套用，只选需要的：

- `GenAI generated the first version of ___, but the human decision was ___`
- `The problem was not that the class was missing; the problem was that ___`
- `At first, the page/service still ___. This broke the ___ boundary.`
- `We fixed it by moving ___ into ___, so that ___`
- `We rejected the suggestion to ___, because it would add ___ without solving ___.`
- `The regression test ___ proves that ___`
- `This pattern was useful, but it also increased ___.`

## 6. 不要写的内容

- 不要把 1.2 的按钮对齐、字号、颜色再讲一遍；
- 不要把“我们用了 MVC/DAO/Facade”当结论，要有“AI 初版错在哪”；
- 不要声称所有 AI 代码都有问题，也不要声称 AI 独立完成了架构；
- 不要编造不存在的测试/提交；
- 不要用 AI 生成或润色最终英文；写简单句即可；
- 不要把“模式数量”当质量，重点是模式是否真的解耦、是否守住事务边界。

## 7. 最低完成标准

如果时间紧，至少保证：

1. 明确回答“AI 是否参与”；
2. 给出 **2 个具体问题**（建议 DAO/MVC 边界 + Facade 事务）；
3. 每个问题都有 **代码/提交/测试证据**；
4. 写清 **人工如何修正**；
5. 用简单英文、第一人称，500 词左右即可。

这比堆 5 个模式名更像“反思”，也更符合模板要求。
