# 1.2 / 2.2 英文反思核对意见

> 只做核对，不提供可粘贴成稿。请按“问题”自己改英文。

## 总评

- 30 个意思单元，29 个已写英文，1 个仍空。
- 约 777 词，51 句；6 句 ≥26 词，最长 38 词。
- 内容方向是对的，能看出是本人写的；主要问题是漏意思、拼写/时态和小句拼接。

## 必须补的内容（优先级最高）

### 1. 1.2 Case 1 / 第 3 个单元

你写了舞弊风险，但漏了原文的：

> 排队时还会增加操作步骤，降低效率。

请补一句“多一次点击会拖慢排队时的收银速度”，不要只写 fraud。

### 2. 1.2 Case 4 / 第 2 个单元

你写成了：

> AI built the page from the backend structure.

这漏掉了原文最关键的区分：

- 后端分开的功能，前端不一定要分开；
- 后端同级的控件，前端也不一定同级。

请把这两层意思补回来，否则这一段就只剩“AI 按后端拼页面”，说服力不够。

### 3. 2.2 “过度设计” / 第 4 个单元

英文栏现在只有：

> We decided not to build it.  /

请补完整：

- 不做这个功能；
- 也不为了“模式数量”增加不必要的模块。

### 4. 2.2 Facade / 第 4 个单元

开头是：

> ll writes now go through Store.read/write/transaction.

`ll` 应为 `All`；另外建议写清楚这是“所有写操作”，不是“所有操作”。

## 语言问题

| 位置 | 你写的 | 问题 | 怎么改 |
|---|---|---|---|
| 1.2 Case 1 U1 | `the original UI ask cashier check...` | 动词形式、缺冠词 | 用过去时；`ask the cashier to ...` |
| 1.2 Case 1 U2 | `This doesn’t like the ture process` | `doesn't like` 不是“不符合”；`ture` 拼写 | 改成“did not match the real process”这类表达 |
| 1.2 Case 1 U3 | `think the reason about management` | 中式搭配 | 改成“From a management point of view”这类开头 |
| 1.2 Case 2 U1 | `“Approved and Inbound”` | 不是真实按钮文案 | 用界面真实的 `Approve into warehouse` |
| 1.2 Case 3 U1 | `and appear chinese product names` | 缺主语/动词、大小写 | 改成“Chinese product names also appeared...” |
| 1.2 Case 3 U2 | `A good ststem should make using easily` | 拼写、搭配 | `system`；`easy to use` |
| 1.2 Case 3 U4 | `Change the language switch...` | 和其他过去时句子不一致 | 改成过去时叙述 |
| 1.2 Case 4 U2 | `AI built the page from the backend structure.` | 漏掉前后端层级区分 | 补两句：backend split ≠ frontend split；same backend level ≠ same frontend level |
| 1.2 Case 4 U4 | `We repeated this about ten times. Because ... and copied ...` | 第二句是残句 | 把 `Because` 并回上一句，或改成完整句 |
| 2.2 开头 U1 | `We used AI for the backend design. but ...` | 句号后小写 `but` | 用逗号连接，或 `However, ...` |
| 2.2 开头 U2 | `Although AI is good at suggesting... Whether we take...` | 第一句是残句 | `Although ... , ...` 合并成完整句 |
| 2.2 MVC U3 | `Staff also look at ... when they restock.` | 漏了“系统提醒可能只是增加打扰和流程” | 补上这个转折，否则读者不知道为什么不做 |
| 2.2 Facade U4 | `ll writes` | 拼写 | `All writes` |

## 写得好的地方（不要过度改）

- 1.2 Case 2 的 U3、U4 已经比较自然；
- 1.2 Case 3 的 U3 很清楚；
- 1.2 Case 4 的 U1、U3 很好；
- 2.2 Facade 的 U1–U3 逻辑完整；
- 2.2 MVC 的 U1、U3 已经能说明边界问题。

## 句子长度

有 6 句 ≥26 词，最长 38 词。最典型的是 Case 2 U2：

> However, these two buttons make the final decision for the entire inbound order, not a local operation on a specific input field; placing them next to an input field would make it unclear which operation they belong to.

建议拆成 2–3 句：

1. 这两个按钮是整张入库单的最终决定；
2. 它们不是某个输入框的局部操作；
3. 放在输入框旁边会让归属不清楚。

## 最后检查

- [ ] 1.2 Case 1 U3 补“排队/效率”
- [ ] 1.2 Case 4 U2 补“前后端层级不等同”
- [ ] 2.2 过度设计 U4 补完整
- [ ] `Approved and Inbound` 改成真实按钮 `Approve into warehouse`
- [ ] 全部拼写/时态过一遍
- [ ] 长句拆到 20–25 词以内
