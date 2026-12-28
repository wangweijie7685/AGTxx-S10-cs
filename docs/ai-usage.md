# S10 AI 使用记录

> 组号：AGTxx　日期：2026-12-26　范围：D1–D10 全周期
> 口径：如实记录「AI 做了什么、我们做了什么、哪些没让 AI 做」，不夸大也不隐瞒。

## 1. 使用的 AI 工具

| 工具 | 用途 | 使用方式 |
|---|---|---|
| AI 编程助手（对话式） | 代码骨架、文档排版、图表脚本、测试脚本、演示视频渲染脚本 | 本机对话，逐段产出后人工核对 + 实跑 |
| 检索式问答 | 查 jsoup Safelist / Spring STOMP 拦截器 API / @stomp/stompjs 用法 | 只查 API 用法，不粘贴业务代码 |

未使用：在线代码托管平台的 AI 审查、自动化攻防平台、任何付费扫描器。

## 2. 分工与核验（AI 产出 → 人核验）

| 阶段 | AI 产出 | 我方核验方式 |
|---|---|---|
| D1–D4 文档 | 四文档初稿、用例图/架构图/ER/类图/时序图/信任边界图的 drawio 与 PNG 脚本 | 逐条对照任务书 §3/§5/§7/§8 核对条目编号、CWE、错误码与原行号；图脚本产出的 PNG 逐张目检 |
| D3–D4 后端 | Spring Boot 3.3.5 骨架、9 张表 DDL、V1–V6 植入点、FixSwitch | 每个洞现场 `curl`/`stomp_client` 复现，vuln 命中 / fixed 拦截至 ERROR 帧（`capture_s10.json`） |
| D5 演示视频 | 配音版 mp4 的画面渲染与 TTS 旁白脚本 | 抽帧看首尾与字幕；旁白数据全部来自 `capture_s10.json` 实测值，无杜撰 |
| D6–D7 阶段二 | 基线补齐代码（限流/订阅上限/心跳/游标分页/审计 4 类/61 账号种子/8080-8081 端口/访客附件与评价）、前端两套页面（Vue3 + Vite + Element Plus + @stomp/stompjs） | 逐项写测试断言并真跑：`test_baseline.py` 25/25、`ui_check.py` 13/13，截图 6 张；V1–V6 复跑回归全绿 |
| D8–D10 修复与文档 | 修复报告、攻击记录、基线核查表、答辩 PPT 初稿 | 行号逐个 `grep` 核对；基线缺口（S1-2/S1-4/P1）要求 AI 如实列出，不许写成"已实现" |

## 3. 明确不让 AI 做的事

- 不让 AI 生成「假截图 / 假响应 / 假行号」：所有出现在文档里的 HTTP 状态码、STOMP 帧、行号、账号数量，必须来自本机实跑输出（`output/capture_*.json`）或 `grep -n` 结果。
- 不让 AI 在未运行的情况下宣称"已通过"：每次改完后端都重新 `mvn package` → 重启双实例 → 跑回归脚本，失败就改到过。
- 不让 AI 代写「互攻记录」里对方组的战果：互攻阶段由两组成员手工交换靶标与证据，记录按实际帧填写。

## 4. 踩坑与人工纠正记录（AI 方案被否决或返工）

| 问题 | AI 初版做法 | 实际问题 | 最终做法 |
|---|---|---|---|
| V2 拒绝不可观测 | 在 `@MessageMapping` 里抛异常 | 实测收不到 STOMP ERROR 帧，只断连接 | 前移到 `ChannelInterceptor.preSend` 抛 `MessagingException`，由 `StompSubProtocolErrorHandler` 回 ERROR 帧 |
| 限流同样不可观测 | 写在 `ChatController.send` | 同上，第 11 条被静默丢弃 | 同样上移到 `AuthChannelInterceptor.authorizeSend`，实测收到 `TOO_MANY_REQUESTS` |
| V3 白名单 | 允许 `img` 但禁止 `on*` | 富文本仍可外链跟踪像素 | 干脆不允许 `img`/`style`/`iframe`，只留文本与 `a[href]` |
| 种子主键冲突 | V3 直接插 1–61 号账号 | V2 已占 1–8，Flyway 报 `Duplicate entry '1'` | V3 只补 9–61，`INSERT` 前过滤 `id>8`，重跑迁移通过 |
| 心跳 | 只配 `setHeartbeatValue` | 简单代理无 TaskScheduler 会启动失败 | 增加独立 `ThreadPoolTaskScheduler` Bean 并传 `setTaskScheduler` |
| 端口 | 沿用 18085/18086 | 与任务书 8080/8081 不一致 | profile 内默认 `SERVER_PORT:8080/8081`，环境变量可覆盖 |

## 5. 时间投入（团队自评）

- AI 对话与生成：约 6 小时（集中在 D5 收尾与 D6–D10 补齐）
- 人工核对、实跑、返工：约 5 小时；返工 6 次（见上表）
- 结论：AI 把「写代码/写文档/写脚本」的机械耗时压下来了，但**每一个数字、每一句"已实现"都以本机实跑结果为准**，没跑过的不写。
