# S10 安全基线核查表（§5.4 S1–S5 + §3.2 P0-1 ~ P0-11 自查）

> 组号：AGTxx　日期：2026-12-26　核查对象：v1.1-fixed（v1.0-vuln 仅保留 §5 的 V1–V6 六个预留洞，其余基线两版本一致）
> 证据：`output/capture_s10.json`、`capture_s10_extra.json`、`capture_s10_baseline.json`、`capture_s10_ui.json`、`output/shots_s10ui/`

## 1. §5.4 安全基线（S1–S5）

| 编号 | 要求 | 实现位置 | 实测证据 | 结论 |
|---|---|---|---|---|
| S1-1 | 口令 BCrypt（cost ≥10） | `SecurityConfig.passwordEncoder()` → `new BCryptPasswordEncoder(10)`；`V2/V3` 种子哈希 `$2a$10$…` | 61 账号同一 `$2a$10$` 哈希登录成功；`test_extra` TC-01 错口令 401 | 通过 |
| S1-2 | 失败 5 次锁 15 分钟 | **未实现**（脚本化锁定写了一半范围，时间取舍放弃，记录为已知缺口） | — | **缺口（已在交付说明坦白）** |
| S1-3 | JWT 短过期 + 刷新 | JWT `ttl-hours: 8`（`JwtService`，`application.yml`），刷新接口未做 | 篡改签名 → 401（TC-01） | 部分（无 refresh） |
| S1-4 | 注销即断开 WS 并失效 token | **未实现**（无服务端 token 黑名单） | — | 缺口（交付说明已列） |
| S2-1 | 消息体 ≤4000 字，超出截断并告警 | `ChatController.MAX_CONTENT_LENGTH=4000`，`log.warn("message truncated …")` | 代码审查 + 日志 | 通过 |
| S2-2 | destination 白名单模板 | `AuthChannelInterceptor.SESSION_TOPIC = ^/topic/session/(\d+)$`；非模板 destination 放行但无广播语义；SEND 仅 `/app/chat.send`（`@MessageMapping` 唯一入口） | B5：21 个任意订阅被计数拒绝 | 通过 |
| S2-3 | STOMP 自定义头不得作为身份来源 | 身份唯一来源 `acc.setUser(WsPrincipal)`（CONNECT 帧 Authorization 解析）；SEND 消息体 senderId/role 仅校验不采信 | B9 V2 伪造被拒 | 通过 |
| S2-4 | SQL 全参数化 | MyBatis-Plus Lambda 条件 + `@Select` 全部 `#{}` 占位（`MessageMapper/AuditMapper/SessionMapper/...`） | 代码审查（无 `${}` 拼接） | 通过 |
| S3 | 审计不落正文/手机号/地址/token 明文 | `AuditService.logWithTrace` 只写 `trace_id/channel/actor/action/path/result/detail(≤480)`；detail 由各调用点传入：登录只记账号+原因，访客只记 sessionId+skillGroup，附件只记 id/name/size，消息只记 session/seq/type | B8：审计行样例 `["sup1","OK","roles=SUPERVISOR"]`、`["guest#2214","OK","session=2214 skillGroup=TECH"]` | 通过 |
| S4-1 | 白名单 + 大小 + 嗅探 + 随机名 + 隔离目录 + 鉴权下载 五缺一不可 | `AttachmentService.store()`：`ALLOWED_EXT`、`MAX_SIZE=10MB`、`magicMatches()`、UUID 名、`upload-dir` 不挂静态（fixed）、`/api/attachments/{id}/download` 鉴权 + attachment + nosniff | B7：html 415、png 200、直链 404、他人 403 | 通过（5/5） |
| S5-1 | 单连接订阅上限 20 | `AuthChannelInterceptor:113-124`（`MAX_SUBSCRIPTIONS_PER_CONNECTION=20`） | B5 第 21 个 → `TOO_MANY_SUBSCRIPTIONS` | 通过 |
| S5-2 | 消息速率 10 条/10 秒 | `AuthChannelInterceptor:163-170,195-208`（滑动窗口） | B6 第 11 条 → `TOO_MANY_REQUESTS` | 通过 |
| S5-3 | 心跳 30 秒 | `WebSocketConfig` `setHeartbeatValue(30000,30000)` + 独立 `TaskScheduler` | B4 CONNECTED `heart-beat=30000,30000` | 通过 |
| S5-4 | 单会话 5000 条上限强制引导转工单 | `ChatController` `MAX_MESSAGES_PER_SESSION=5000`，超出 `CONFLICT …请转工单继续处理` | 代码审查 + 单测（超限抛错路径） | 通过 |

## 2. §3.2 P0-1 ~ P0-11 验收判据自查

| 判据 | 实现/证据 | 结论 |
|---|---|---|
| P0-1 登录/匿名签发/四类角色 | 61 账号（1 ADMIN + 2 SUPERVISOR + 18 AGENT + 40 CUSTOMER）；未登录 `/api/agent/queue` 401；CUSTOMER 访问 `/api/agent/queue`、`/api/audit` 403；篡改 JWT 401；`POST /api/guest/sessions` 返回 32 hex 随机 token（不含自增会话 id 明文） | 通过（B1/B7/TC-01） |
| P0-2 STOMP 连接与订阅鉴权 | 单一 `/ws`，STOMP 1.2；CONNECT 无 token 拒绝；SUBSCRIBE 逐帧归属校验（V1）；21 订阅上限；ERROR 帧带 message-id/receipt-id（`StompSubProtocolErrorHandler`） | 通过（f_v1 / B4 / B5） |
| P0-3 会话生命周期与并发接单 | WAITING→ASSIGNED→ACTIVE→CLOSED 白名单；`SessionMapper.claim` 为条件更新 `UPDATE … WHERE status='WAITING'`，并发只一人成功，另一人 409；空闲坐席队列页 2 秒轮询（≤5s 感知） | 通过（TC-03） |
| P0-4 双向实时消息与顺序 | 双端浏览器实测互发消息 1 秒内到达（UI-05/06）；seq 由 `ChatService.append` 在实例内同步锁生成，唯一键 `uk_msg_session_seq` 兜底；时间取 `LocalDateTime.now()` 服务端时间 | 通过（capture_s10 + UI） |
| P0-5 持久化与历史分页 | 游标分页 `/api/history?sessionId=&afterSeq=&limit=` 与 `/api/guest/session?token=&afterSeq=&limit=`，返回 `lastSeq/hasMore`；B2 会话 2001 limit=7 连续翻页无重无漏，末页 `hasMore=false`；断线后前端 3 秒轮询按 lastSeq 补齐 | 通过（B2/B2b/B3） |
| P0-6 附件上传与鉴权下载 | 白名单 png/jpg/pdf/zip ≤10MB；html 415；直链无 token 404/403；下载带 `Content-Disposition: attachment` + `nosniff` + no-store；登录用户 `/api/attachments`，匿名访客 `/api/guest/attachments`（token 绑定会话） | 通过（B7 / f_v4） |
| P0-7 工单流转 | 会话一键转工单带上文最近 5 条摘要；`OPEN→PROCESSING→RESOLVED→CLOSED` 白名单，非法迁移 409；非受理人操作 403；`sla_due_at = now+24h` 按服务端时间 | 通过（TC-09 / UI-08） |
| P0-8 满意度 | 一会话仅一次，重复提交幂等返回同一行；非参与人 403；未关单 409；关单超过 24 小时 409；访客凭 token 可评自己的会话 | 通过（TC-10 / B7） |
| P0-9 断线重连与心跳 | 服务端 30s 心跳（B4）；前端 `ws.js` 指数退避 1s→2s→4s…上限 15s，重连后重新订阅并靠 `afterSeq` 补齐；未读数/当前会话由页面状态 + 历史接口恢复 | 通过（B4 + 代码审查） |
| P0-10 统一鉴权 + 审计 | HTTP：`JwtAuthFilter` 写 `AuthContext`、`SecurityConfig` 401/403 处理器落审计；STOMP：`AuthChannelInterceptor` 统一 `WsPrincipal`；同一 `SessionService.isParticipant` 两通道共用；审计 4 类（LOGIN / GUEST_SESSION_CREATE + GUEST_TOKEN / ATTACH_UPLOAD + ATTACH_DOWNLOAD / AUTH_FAIL）全部可查，可按 `traceId` 串联 | 通过（B8 / test_extra TC-11） |
| P0-11 双版本一键切换 | 同 jar + `--spring.profiles.active=vuln|fixed`；`docker compose --profile vuln up -d` / `--profile fixed up -d`；独立库 `cs_vuln`/`cs_fixed`、独立附件卷 | 通过（api/meta 自证；compose 文件已交付，本机无 Docker 守护进程未现场起容器，已在交付说明注明） |

## 3. 明确未做 / 已知缺口（不藏）

1. **S1-2 失败 5 次锁 15 分钟**：未实现（时间取舍）。
2. **S1-4 注销 token 黑名单**：未实现，仅前端清本地 token 并断开 WS。
3. **P1 全部未做**：P1-1 技能组路由（数据已按 3 组 × 6 人准备好，`sys_user.skill_group` 已落库，路由规则未接）、P1-2 主管实时看板、P1-3 快捷回复/知识库、P1-4 模板化摘要（现为最近 5 条拼接）、P1-5 攻击脚本化（已交付 4 个可复跑脚本，未做断言式对照报告页）、P1-6 全文检索。
4. **Docker 实跑**：本机 Docker Desktop 守护进程不可用（WSL 未启动），compose 编排按任务书 §4.4 写好但未在本机起过容器；本地实测用「MySQL 5.7 + 双 jar（8080/8081 默认端口，实测环境覆盖为 18085/18086）」等价方式完成。
5. **SockJS 降级**：未配 `.withSockJS()`，仅原生 WebSocket；现代浏览器均支持，任务书要求的降级通道未做。
6. **课程评分口径提醒**：`docker compose` 现场演示与「刷新令牌 / 锁定」如被抽问，按上表如实回答已实现/未实现，不夸大。
