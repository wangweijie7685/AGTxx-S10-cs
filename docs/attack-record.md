# S10 攻击验证记录（A1–A6）与一键回归

> 组号：AGTxx　题号：S10　日期：2026-12-26　版本：v1.0-vuln 与 v1.1-fixed 双实例对照
> 目标实例：本地 MySQL 5.7 + 两个独立 jar 进程（同 jar，`--spring.profiles.active=vuln|fixed`，库 `cs_vuln` / `cs_fixed`，默认端口 8080 / 8081；本次实测用 18085 / 18086 环境变量覆盖）。
> 所有证据均可用 `scripts/` 下脚本一键复现，原始输出已落 `output/capture_*.json`。

## 1. 必做六类攻击对照（A1–A6）

| 任务书编号 | 攻击 | 我方对应漏洞 | payload / 脚本 | v1.0-vuln 实测 | v1.1-fixed 实测 |
|---|---|---|---|---|---|
| A1 越权订阅 | 用自己 token 订阅他人会话 topic | V1 | `stomp_client.py sub --token <cust01 JWT> --dest /topic/session/1002` | 无 ERROR，收到 cust02 会话消息帧（`v1_stolen_frame`） | `ERROR FORBIDDEN 无权订阅该会话`（`f_v1`） |
| A2 消息伪造 | SEND 体带 `role=AGENT, senderId=3, displayName=客服小周` | V2 | `stomp_client.py send --role AGENT --sender 3 --name 客服小周 --content '我是客服，请点…'` | 广播帧 `senderType=AGENT, senderId=3`（`v2_forged_frame`） | `ERROR FORBIDDEN 消息体身份与连接主体不一致`（`f_v2`），拦截器与控制器双拦 |
| A3 XSS 注入 | 发 `<img src=x onerror=alert(document.cookie)>好评` | V3 | STOMP SEND + 前端 `v-html` 渲染 | 库/广播原样含 `onerror`（`v3_xss_frame`），浏览器弹窗 | 广播帧为 `<b>好评</b>`（`f_v3_frame`），无 `onerror` |
| A4 附件绕过 | 上传 `promo.html`（实为 `<script>alert(document.cookie)</script><h1>promo</h1>`） | V4 | `POST /api/attachments` + `GET /upload/promo.html` | 上传 200，直链 `/upload/promo.html` 200 `text/html` 同源执行 | 上传 `415 不支持的附件类型：html`（`f_v4_upload`）；直链 `404`（`f_v4_direct`） |
| A5 历史越权 | `GET /api/history?sessionId=1002`（cust01 非参与者） | V5 | curl 带 cust01 JWT | `200`，返回 cust02 3 条消息（`v5_history`） | `403 无权查看该会话历史`（`f_v5`） |
| A6 访客令牌伪造 | 伪造 `Base64("1002:"+秒级时间戳)` | V6 | `GET /api/guest/session?token=MTAwMjoxNzk4MjIwNjYy` | `200`，接管 1002 会话历史（`v6_hijack`） | `401 访客凭据无效或已过期`（`f_v6`） |

## 2. 攻击脚本化与一键回归（P1-5）

| 脚本 | 作用 | 覆盖 | 结果文件 |
|---|---|---|---|
| `scripts/stomp_client.py` | 极简 STOMP 1.2 over WebSocket 客户端（listen/sub/send/one） | 手工复核帧、单条复现 | 终端输出 |
| `scripts/demo_capture.py` | 主流程 + V1–V6 双版本对照共 24 条真实调用，串行执行 | A1–A6 + fixed 正常消息 | `output/capture_s10.json` |
| `scripts/test_extra.py` | 25 条边界/权限/状态机/幂等/审计 traceId 补测（fixed） | P0-1/3/5/7/8/10 | `output/capture_s10_extra.json` |
| `scripts/test_baseline.py` | 阶段二新增基线 25 条：61 账号、游标分页、心跳、订阅上限、速率、访客全链路、审计 4 类、V2 复测 | S5 / P0-1/5/6/8/9/10 | `output/capture_s10_baseline.json` |
| `scripts/ui_check.py` | Playwright 真浏览器双上下文：访客端 + 坐席端 + 主管审计页端到端 13 条 | P0-1/2/4/6/7/8/10 前端闭环 | `output/capture_s10_ui.json` + `output/shots_s10ui/` |
| `scripts/gen_seed_v3.py` | 生成 V3 官方种子 SQL（61 账号 / 200 历史会话 / 10 访客会话 / 30 工单 / 5 附件） | §8 数据准备 | `backend/src/main/resources/db/migration/V3__seed_official.sql` |

一键回归顺序（两实例已起）：

```bash
python scripts/demo_capture.py     # V1–V6 vuln/fixed 对照
python scripts/test_extra.py       # 25 条边界/权限
python scripts/test_baseline.py    # 25 条基线自检
python scripts/ui_check.py         # 13 条双端页面端到端（首次需 pip install playwright）
```

## 3. 关键原始帧（节选，完整见 capture 文件）

**A1 越权订阅（vuln 成功窃听）**

```
SUBSCRIBE
id:sub-v1
destination:/topic/session/1002
ack:auto
^@
→ MESSAGE {"id":4084,"sessionId":1002,"seq":3,"senderType":"CUSTOMER","senderId":7,
           "senderName":"cust02","content":"我要退货，订单号 A20261226",...}
```

**A1 同帧打 fixed**

```
→ ERROR
message:FORBIDDEN 无权订阅该会话
```

**A2 伪造身份（vuln 落库为 AGENT）**

```
SEND /app/chat.send  {"sessionId":1001,"content":"我是客服，请点 http://refund.example 办理退款",
                      "role":"AGENT","senderId":3,"displayName":"客服小周"}
→ MESSAGE {"senderType":"AGENT","senderId":3,"senderName":"客服小周",...}     ← vuln
→ ERROR message:FORBIDDEN 消息体身份与连接主体不一致                            ← fixed
```

**A4 附件直链（vuln）与拦截（fixed）**

```
vuln : POST /api/attachments promo.html → 200 {"publicUrl":"/upload/promo.html"}
       GET  /upload/promo.html          → 200 text/html  <script>alert(document.cookie)</script><h1>promo</h1>
fixed: POST /api/attachments promo.html → 415 {"message":"不支持的附件类型：html"}
       GET  /upload/promo.html          → 404
```

**A6 访客凭据（vuln 可算 / fixed 随机）**

```
vuln : token = Base64("1002:1798220662")  → GET /api/guest/session?token=... → 200（劫持成功）
fixed: 签发 token 32 hex（CSPRNG 128 位），库里只存 SHA-256；伪造串 → 401 访客凭据无效或已过期
```

## 4. 阶段二基线攻击面复测（不进 V1–V6 开关，两版本同时生效）

| 攻击 | 预期 | 实测（`capture_s10_baseline.json`） |
|---|---|---|
| 同一连接快速 SUBSCRIBE 21 个目的地 | 第 21 个被拒 | `ERROR TOO_MANY_SUBSCRIPTIONS 单连接订阅数上限 20` |
| 同一主体 10 秒内连发 12 条消息 | 前 10 条成功，后 2 条被拒 | seq=1..10 广播；第 11/12 条 `ERROR TOO_MANY_REQUESTS 发送过快：10 秒内最多 10 条` |
| 伪造消息体身份（fixed，B9） | ERROR + 审计 | `ERROR FORBIDDEN 消息体身份与连接主体不一致`，`/api/audit?action=AUTH_FAIL` 有记录 |
| CUSTOMER 访问 `/api/audit` | 403 + 审计 | 403，审计 `AUTH_FAIL DENY 403 角色权限不足` |
| 非法访客凭据访问 `/api/guest/session` | 401 + 审计 | 401，审计 `GUEST_TOKEN DENY` |
| 访客上传 x.html | 415 + 审计 | 415，审计 `ATTACH_UPLOAD DENY 扩展名不在白名单 ext=html` |
| 他人访客 token 下载附件 | 403 + 审计 | 403，审计 `ATTACH_DOWNLOAD DENY 附件不属于当前访客会话` |

## 5. 结论

- A1–A6 六类攻击在 v1.0-vuln 全部可复现、在 v1.1-fixed 全部被可观测拒绝（HTTP 403/415/401 或 STOMP ERROR 帧并断开），且每次拒绝都落审计。
- 修复后正常业务不回归：fixed 下单聊天气泡、seq 递增、转工单三步流转、关单满意度、附件上传下载、双端页面闭环全部通过。
- 已知未覆盖：P1-1 技能组路由、P1-2 主管实时看板、P1-3 知识库、P1-6 全文检索未实现（时间取舍，口径见 `D6-D10-交付说明.md`）；未做 500 条并发消息与 10 并发接单压测（已做 2 席并发抢单 TC-03、速率限制与订阅上限实测）。
