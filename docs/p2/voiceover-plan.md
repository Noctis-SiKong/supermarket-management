# P2 配音录制与对齐方案

> 目标：两位成员分别录，按画面分段，不整片一口气录。先锁画面，再录声音，最后上字幕。

## 1. 录前准备

- 耳机：录音时听已剪好的画面，避免外放回声。
- 麦克风：USB 麦或手机均可，离嘴 15–20 cm，加防喷罩。
- 房间：小房间、关窗、关空调/风扇；先录 10 秒环境音。
- 格式：48 kHz / 24-bit WAV；不要 MP3。
- 每个 block 单独一个文件，开头留 1 秒静音，然后拍手一次或说 “Section X, take 1”，再开始。
- 不要用 AI 配音、变声或 TTS。

## 2. 先锁画面

先把 3.1–3.5 拼成一条 8:15–8:40 的无声时间线，确认：

- 3.1 黑场已填终端；
- 3.2 的 18.60、Check payments 已出现；
- 3.3 的 AS 提交/审核/退款已出现；
- 3.4 / 3.5 视频已插入；
- 所有镜头不再移动。

画面锁定后再录，否则配音要重对。

## 3. 分段录，不整片录

| Block | 时间 | 人 | 内容 |
|---|---|---|---|
| A | 0:00–0:12 | Lu | 标题卡 / 项目介绍 |
| B | 0:12–1:10 | Lu | 启动、登录、GenAI 证据、收银台对比 |
| C | 1:10–2:20 | Zhang | 登录、双语、检索、购物篮稳定 |
| D | 2:20–3:15 | Zhang | 18.60、收款、Check payments、S 8→7 |
| E | 3:15–4:05 | Zhang | 售后提交、Expected refund 8.00 |
| F | 4:05–5:25 | Zhang | 店长收货 24 行、History、审核 |
| G | 5:25–6:00 | Zhang | clerk 接办、Confirm refund paid、-8.00 |
| H | 6:00–6:40 | Zhang | 3.4 代码结构视频旁白 |
| I | 6:40–8:05 | Lu | 3.5 缺陷与验证视频旁白 |
| J | 8:05–8:15 | Both | 322/18 与收尾 |

每个 Block 录 2–3 条，选最自然的一条；不要在同一条里反复重来。

## 4. 对齐方法

### 方法 A：拍手对齐（最稳）

1. 每个 block 开头拍手一次；
2. 剪辑软件里看波形，把拍手峰值拖到该 block 的时间线起点；
3. 删掉拍手前的静音；
4. 用 `J/K/L` 播放检查第一句话是否在画面切换后 0.2–0.5 秒出现。

### 方法 B：按第一句话对齐

没有拍手时，把音频第一句的第一个字，对齐到该 block 的第一帧。  
例如：

```text
1:10 画面切到登录页
1:10.3 第一句 “This is the real Swing application.”
```

### 方法 C：按 SRT 对

把 `video-subtitles.srt` 导入剪辑软件，先按字幕时间放音频，再微调 ±0.3 秒。  
字幕只作参考，不要为了对字幕把语速压得很怪。

## 5. 3.4 / 3.5 的特殊对齐

### 3.4（40 秒，5 页）

| 画面 | 旁白 |
|---|---|
| 0:00 One write path | “One write path: UI, service, store, DAO, Derby.” |
| 0:04 Pages keep UI state | “Pages keep UI state only…” |
| 0:13 Store owns the transaction | “Store owns the transaction…” |
| 0:22 SQL stays in DAO / Sql | “SQL stays in DAO/Sql…” |
| 0:31 Five layers, one rule | “Pages never open JDBC.” |

每一页只配 1–2 句，页面切换时声音不要提前跨页。

### 3.5（95 秒，7 页）

| 画面 | 旁白 |
|---|---|
| 0:00 One defect, one fix | “This defect came from the AI-assisted implementation.” |
| 0:10 Before | “The owner check was missing before the request was reserved.” |
| 0:25 After | “The fix checks the owner before writing the intent.” |
| 0:40 The regression test | “The test signs in as a second clerk…” |
| 0:55 Actual run | “One test, zero failures.” |
| 1:10 Final verification | “322 JUnit tests and 18 GUI assertions.” |
| 1:25 What changed | “The owner check moved before the intent.” |

## 6. 混音

- 人声峰值约 `-6 dB`，不要削波；
- 整体响度约 `-16 LUFS`（如果剪辑软件有）；
- 高通 80 Hz，轻降噪，不要过度；
- 两位成员音量要接近；Lu/Zhang 分别归一化；
- 不加背景音乐，或压到 `-30 dB` 以下；
- 导出前听一遍耳机和外放。

## 7. 常见错误

- 整片一口气录：错一句就要重来；
- 先录配音再剪画面：时间轴一动就全废；
- 为了对字幕把语速压得很慢：听起来假；
- 两个人音量差太多；
- 在空房间录，混响重；
- 用 AI 配音或 TTS：不符合课程要求。
