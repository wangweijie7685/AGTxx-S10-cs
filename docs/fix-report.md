# S10 修复报告（v1.0-vuln → v1.1-fixed）

> 组号：AGTxx　题号：S10 在线客服与工单系统　阶段：D6–D10（阶段二）　日期：2026-12-26
> 证据来源：`output/capture_s10.json`（V1–V6 双版本对照）、`output/capture_s10_extra.json`（25 条边界/权限）、`output/capture_s10_baseline.json`（25 条基线自检）、`output/capture_s10_ui.json`（13 条双端页面端到端）
> 修复原则：**不动架子、只补判定**——六个洞都在「一个赋值 / 一条校验」的粒度上修，vuln 与 fixed 共用同一 jar，差异只在 `FixSwitch` 的 6 个开关（`security/fix/v1..v6`，`application-vuln.yml` 全 false、`application-fixed.yml` 全 true）。

---

## 0. 总览

| 编号 | CWE | 修复点（file:line，fixed 分支） | 修复动作 | fixed 回归表现 |
|---|---|---|---|---|
| V1 订阅越权 | CWE-639 | `security/AuthChannelInterceptor.java:132-149` | SUBSCRIBE 逐帧调用 `sessionService.isParticipant()` 反查归属，非参与者抛 `FORBIDDEN` → ERROR 帧 | `ERROR FORBIDDEN 无权订阅该会话` + 落 `AUTH_FAIL` 审计 |
| V2 消息伪造 | CWE-290 | `security/AuthChannelInterceptor.java:160-190` + `module/chat/controller/ChatController.java:86-99` | 拦截器 preSend 与控制器双处校验「消息体 senderId/role 必须等于 Principal」，不一致直接拒绝；发送者身份只取 Principal | `ERROR FORBIDDEN 消息体身份与连接主体不一致` |
| V3 存储型 XSS | CWE-79 | `module/chat/controller/ChatController.java:106-110` + `module/chat/service/ChatService.java:17-21` | 入库前 `Jsoup.clean` 白名单（p/br/b/strong/i/em/ul/ol/li/a[href=http(s)]），原文不落库 | `<img onerror>` 被剥成 `<b>好评</b>`，广播帧中无 `onerror` |
| V4 附件上传缺陷 | CWE-434 | `module/attachment/service/AttachmentService.java:104-146` + `config/WebConfig.java:27-36` | 扩展名白名单 + 魔数嗅探 + 10MB 上限 + UUID 随机名 + 目录不挂 `/upload/**` + 鉴权下载 | 上传 html → `415 不支持的附件类型：html`；直链 `/upload/x.html` → `404` |
| V5 历史记录越权 | CWE-639 | `module/session/service/SessionService.java:135-146` | 先 `get(sessionId)` 再 `canAccess(s,u)`，非参与者 `403`，并落 `AUTH_FAIL` | cust01 读 cust02 的 2002 → `403 无权查看该会话历史` |
| V6 匿名会话劫持 | CWE-384 | `module/session/service/GuestService.java:96-106,116-123` | 128 位 CSPRNG 随机 token（32 hex），库中只存 SHA-256，按哈希查库并校验有效期 | 伪造 `Base64("1002:ts")` → `401 访客凭据无效或已过期`；随机 token 32 位不可推 |

---

## 1. V1 订阅越权（CWE-639）

- **根因**：`authorizeSubscribe` 在 v1.0 只解析 `/topic/session/(\d+)` 取到 id 就 `return`，把 CONNECT 时的 token 校验当成了一次性准入；SUBSCRIBE 不反查会话归属，任一登录主体可订任意会话的广播目的地，实时窃听他人对话。
- **修复点**：`security/AuthChannelInterceptor.java:132-149`（FIX-V1 分支）。逐帧校验，取 `acc.getUser()`（CONNECT 写入的 `WsPrincipal`），`sessionService.isParticipant(s, principal)` 为假则 `auditService.log("STOMP",...,"AUTH_FAIL",...)` 并抛 `MessagingException("FORBIDDEN 无权订阅该会话")`，由 `StompSubProtocolErrorHandler` 转成带 message 的 ERROR 帧。
- **为什么是根因修复而不是加黑名单**：判定收口在服务端唯一归属函数 `SessionService.isParticipant`（`SessionService.java:103-119`），HTTP 的 `/api/sessions/{id}`、`/api/history` 与 STOMP 的 SUBSCRIBE/SEND 共用同一函数——这也是任务书 §4.1「HTTP 与 STOMP 共用同一套身份解析与权限判定组件」的落点。
- **同类排查（2 处相似写法）**：
  1. `ChatController.send()` 的 `isParticipant` 校验在 vuln/fixed 都存在（V2 只改身份来源，没动归属校验），确认无遗漏；
  2. 新增的 `/api/guest/**` 系列（访客上传/下载/评价）统一先 `guestService.resolveSessionId(token)` 再比对 `sessionId`，不信任请求参数里的会话 id。
- **回归证据**：`capture_s10.json` → `f_v1 = ERROR FORBIDDEN 无权订阅该会话`；`f_v1_audit` 能在 `/api/audit?action=AUTH_FAIL` 查到 `SUBSCRIBE /topic/session/1002 DENY 非会话参与者`。
- **残余风险**：单实例 `SimpleBroker` 的心跳/订阅统计在内存，集群化需换 Redis/relay（任务书 Out of Scope 已声明不做集群）。

## 2. V2 消息伪造（CWE-290）

- **根因**：v1.0 的 `ChatController.send()` 把 `ChatSendPayload` 里的 `senderId/role/displayName` 直接当发送者写入库并广播；STOMP 只校验「连接有效」，不校验「消息体身份与连接主体一致」，攻击者可持普通客户 token 伪造 `role=AGENT` 的退款链接消息。
- **修复点**：
  - 拦截器层 `AuthChannelInterceptor.authorizeSend()`（`AuthChannelInterceptor.java:160-190`）：preSend 阶段解析 SEND 帧 JSON，`senderId` 或 `role` 与 Principal 不一致 → 记 `AUTH_FAIL` 审计并抛 `FORBIDDEN 消息体身份与连接主体不一致`（**放 preSend 才能回可观测 ERROR 帧**；@MessageMapping 里抛异常不会回 ERROR，这是实测踩过的坑）；
  - 控制器层 `ChatController.send()`（`ChatController.java:86-99`）：`senderType/senderId/senderName` 一律取自 Principal；`guest` 取 `guestSessionId`，登录用户取 `userId`。
- **同类排查**：`TicketService` / `SessionService.claim/close/toTicket/rate` 的「操作人」全部取 `AuthContext.current()`（过滤器从 JWT 解析），不接受请求体里的用户 id；附件上传的 `uploaderType/uploaderId` 也取自上下文。
- **回归证据**：`capture_s10.json` → `f_v2 = ERROR FORBIDDEN 消息体身份与连接主体不一致`；`capture_s10_baseline.json` B9 复测同一 payload 仍被拒；fixed 正常消息 `f_normal_frame` 身份为 `CUSTOMER/6/cust01` 未被污染。

## 3. V3 存储型 XSS（CWE-79）

- **根因**：消息正文原样入库、原样广播，前端用 `v-html` 渲染富文本，`<img src=x onerror=...>` 会打坐席浏览器；且「存进去的脏数据」会被历史接口反复带出，属存储型。
- **修复点**：`ChatController.java:106-110`（`if (fix.on("V3")) content = chatService.sanitizeHtml(content);`）+ `ChatService.java:17-21`（jsoup `Safelist.none().addTags("p","br","b","strong","i","em","ul","ol","li","a").addAttributes("a","href").addProtocols("a","href","http","https")`）。无 `style`、无 `on*`、无 `img`、无 `iframe`、无 `script`；链接带 `rel=nofollow`。
- **同类排查**：工单摘要 `toTicket()` 的拼接内容来自已入库消息（入库前已净化）；`comment` 评价文本仅入库不经 `v-html` 渲染（前端纯文本插值）；过滤 「消息截断 4000 字」在净化之前执行，避免超长串绕过。
- **回归证据**：`f_v3_frame` 广播帧 content 从 `<img src=x onerror=alert(document.cookie)>好评` 变为 `<b>好评</b>`；vuln 版 `v3_xss_frame` 原样保留 `onerror`，前端 `v-html` 渲染复现弹窗（vuln 页面实测）。
- **残余风险**：白名单允许 `http(s)` 链接， phishing 链接仍需业务侧提示（不在本题范围）。

## 4. V4 附件上传缺陷（CWE-434）

- **根因**：v1.0 上传不校验扩展名/内容/大小，按原文件名写入 `webroot/upload` 并被 `WebConfig` 挂到 `/upload/**` 静态直链；上传 `x.html` 即可在应用同源下执行任意 JS（存储型 XSS 的升级版），`../` 文件名还有穿越风险。
- **修复点**：`AttachmentService.store()`（`AttachmentService.java:104-146`）：扩展名白名单 `png/jpg/jpeg/pdf/zip` → 大小 ≤10MB → 魔数嗅探（PNG/JPG/PDF/ZIP 头）→ UUID 重命名落盘 → `publicUrl=null`；`WebConfig.addResourceHandlers()`（`WebConfig.java:27-36`）仅在 `!fix.on("V4")` 时挂 `/upload/**`，fixed 版不对外映射；下载统一走 `GET /api/attachments/{id}/download`（`AttachmentController`），强制 `Content-Disposition: attachment` + `X-Content-Type-Options: nosniff` + `Cache-Control: no-store`；匿名访客走 `/api/guest/attachments`，同样限本人会话。
- **同类排查**：`/api/guest/attachments` 上传/下载与登录通道复用同一 `store()` 与魔数校验；访客上传要求 `sessionId` 必须等于 token 绑定会话（`GuestController.upload`）。
- **回归证据**：`f_v4_upload = HTTP 415 不支持的附件类型：html`；`f_v4_direct = GET /upload/promo.html → 404`；`capture_s10_baseline.json` B7：越权下载（他人访客 token）→ `403`，本人下载 → `200` + `Content-Disposition: attachment; filename="shot.png"` + `nosniff`。
- **残余风险**：图片类附件未做二次渲染校验（如 SVG 已在白名单外，jpg/png 魔数校验足够本题）。

## 5. V5 历史记录越权（CWE-639）

- **根因**：`/api/history?sessionId=` 只按 sessionId 查询，没做「当前用户是否该会话参与者」判断，登录即读任意会话完整记录。
- **修复点**：`SessionService.history()`（`SessionService.java:135-146`）：`if (fix.on("V5")) { if (!canAccess(s,u)) { audit AUTH_FAIL; throw 403 } }`；`canAccess` 复用 `isParticipant`（同一归属判定）。本次同时把历史接口升级为游标分页 `afterSeq/limit`（`MessageMapper.pageAfter`，走唯一键 `uk_msg_session_seq` 范围扫描），分页与归属校验解耦。
- **同类排查**：访客侧 `/api/guest/session` 只按 token 解析出的会话 id 查询，不接受客户端传 sessionId；`/api/sessions/{id}` 详情接口已有 `canAccess` 校验（`SessionController.detail`）。
- **回归证据**：`capture_s10.json` → `f_v5 = HTTP 403 无权查看该会话历史`；`v5_history = HTTP 200`（vuln 仍可读）；`capture_s10_baseline.json` B3 双版本对照通过；B2：会话 2001 用 `limit=7` 翻页无重复无空洞、`afterSeq=lastSeq` 返回空。

## 6. V6 匿名会话劫持（CWE-384）

- **根因**：v1.0 访客凭据是 `Base64(sessionId:epochSecond)`，会话 id 自增可枚举、时间戳可猜，解析时只 Base64 解码不查库不比对绑定，任何人可推算出他人访客 token 接管会话（读历史+STOMP 发消息）。
- **修复点**：`GuestService.issueToken/resolveSessionId`（`GuestService.java:96-123`）：fixed 版用 `SecureRandom` 生成 16 字节（128 位）随机数 → 32 位 hex token，`guest_token` 表只存 SHA-256 哈希并记录 `expire_at`（默认 240 分钟），校验时按哈希查库、命中才返回 sessionId，未命中 → `audit GUEST_TOKEN DENY` + `401 访客凭据无效或已过期`。
- **同类排查**：STOMP CONNECT 的访客回退路径 `AuthChannelInterceptor.bindPrincipal()` 也走同一 `resolveSessionId`（不另写解析）；访客附件上传/下载/评价都经 `resolveSessionId` 后再比对 sessionId。
- **回归证据**：`f_v6 = HTTP 401 访客凭据无效或已过期`；`v6_hijack = HTTP 200`（vuln 仍可劫持）；`capture_s10_baseline.json` B7：fixed 下可伪造 token 的请求 401 并落 `GUEST_TOKEN` 审计，新签发 token 长度 32 且不含 sessionId 明文。

---

## 7. 阶段二同时补齐的基线（不进 V1–V6 开关，两版本同时生效）

| 项 | 落点 | 验证 |
|---|---|---|
| 订阅上限 20/连接 | `AuthChannelInterceptor.java:113-124`（按 simpSessionId 计数，UNSUBSCRIBE/DISCONNECT 释放） | B5：第 21 个订阅 → `ERROR TOO_MANY_SUBSCRIPTIONS 单连接订阅数上限 20` |
| 发送速率 10 条/10 秒 | `AuthChannelInterceptor.java:163-170, 195-208`（滑动窗口，按 Principal 计） | B6：第 11/12 条 → `ERROR TOO_MANY_REQUESTS 发送过快：10 秒内最多 10 条`，前 10 条 seq=1..10 正常广播 |
| 心跳 30 秒 | `WebSocketConfig.configureMessageBroker`（`setHeartbeatValue(30000,30000)` + 独立 `TaskScheduler`） | B4：CONNECTED 帧协商 `heart-beat=30000,30000`；前端 `@stomp/stompjs` outgoing 10s |
| 单会话 5000 条上限 | `ChatController.send`（`MAX_MESSAGES_PER_SESSION=5000`） | 超出抛 `CONFLICT 会话消息数已达 5000 上限，请转工单继续处理` |
| 4000 字截断并告警 | `ChatController.send`（`log.warn` + 截断） | 单测/日志可查 |
| 单连接订阅重置 | DISCONNECT/UNSUBSCRIBE 释放 `subscriptions` | 长连接反复订阅不泄漏 |
| 满意度 24 小时期限 | `SessionService.rate/rateByGuest`（`closedAt + 24h` 之后 `409`） | 见 `04-测试记录` 满意度用例 |

## 8. 回归结论

- `python demo_capture.py`（V1–V6 vuln/fixed 对照，24 条真实调用）全绿：vuln 全命中、fixed 全拦截、fixed 正常消息不回归。
- `python test_extra.py`（25 条边界/权限）全绿。
- `python test_baseline.py`（M1 新增基线 25 条）**25/25 通过**。
- `python ui_check.py`（双端页面 Playwright 端到端 13 条）**13/13 通过**，截图见 `output/shots_s10ui/01~06`。
- 无遗留 P0 缺陷；P1 未实现项（技能组路由、主管实时看板、知识库、全文检索）在 `04-测试计划与记录.md` 与交付说明中标注为「时间取舍」，不计入 P0。
