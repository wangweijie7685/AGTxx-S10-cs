# S10 靶标说明（target-brief）

> 组号：AGTxx　题目：S10 在线客服与工单系统　用途：互攻交换阶段向对方组提供的靶标周知单

## 1. 靶标是什么

| 项 | 内容 |
|---|---|
| 系统 | S10 在线客服与工单系统（匿名访客进线 / 坐席接单 / STOMP 实时对话 / 附件 / 转工单三步流转 / 关闭后满意度） |
| 版本 | `v1.0-vuln`（含任务书 §5.1 的 6 个预留漏洞，互攻靶标）；对照组 `v1.1-fixed`（同 jar，6 个开关全 true） |
| 访问入口 | `http://<靶机IP>:8080/index.html`（访客/客户端）、`http://<靶机IP>:8080/agent.html`（坐席/主管工作台）；WebSocket：`ws://<靶机IP>:8080/ws` |
| 备用端口 | fixed 版 8081（互攻只打 8080/vuln，除非双方另行约定） |
| 自证接口 | `GET /api/meta` → `{"profile":"vuln","fix":{"V1":false,…,"V6":false}}` |
| 数据库 | MySQL 8 / 5.7，库 `cs_vuln`，Flyway 自动建 9 张表 + 官方种子 |
| 启动方式 | `docker compose --profile vuln up -d`（或本机 `java -jar agtxx-cs-1.0.0.jar --spring.profiles.active=vuln`，默认端口 8080、库 cs_vuln、附件目录 ./upload-vuln） |

## 2. 账号与数据（互攻可用）

| 角色 | 账号 | 口令 | 说明 |
|---|---|---|---|
| 管理员 | admin1 | Admin@123 | 审计查询、会话列表 |
| 主管 | sup1 / sup2 | Test@123 | 审计查询、任意会话可见、可转工单/关单 |
| 坐席 | agent01 ~ agent18 | Test@123 | 3 个技能组 × 6 人：agent01–06 售前 PRE_SALE、07–12 售后 AFTER_SALE、13–18 技术 TECH |
| 客户 | cust01 ~ cust40 | Test@123 | 登录后 `POST /api/sessions` 发起会话、查自己的历史/工单 |
| 匿名访客 | 无账号 | — | `POST /api/guest/sessions` 取 `sessionId + token` |

种子规模（V2 + V3 迁移）：61 账号、213 个会话（3 演示 + 200 历史 10–30 条消息 + 10 匿名访客）、4052 条消息、31 张工单（OPEN/PROCESSING/RESOLVED/CLOSED）、5 条带附件历史记录、3 个技能组。`guest_token` 的记录只存 token 哈希。

## 3. 接口面（给攻击方看的白名单范围）

| 面 | 路径 | 鉴权 |
|---|---|---|
| 登录 | `POST /api/auth/login`、`GET /api/auth/me` | 无 / JWT |
| 匿名访客 | `POST /api/guest/sessions`、`GET /api/guest/session?token=&afterSeq=&limit=`、`POST /api/guest/attachments`、`GET /api/guest/attachments/{id}?token=`、`POST /api/guest/sessions/{id}/rate?token=` | 访客 token |
| 会话 | `GET/POST /api/sessions`、`GET /api/sessions/{id}`、`GET /api/history?sessionId=&afterSeq=&limit=`、`POST /api/sessions/{id}/{assign,close,ticket,rate}` | JWT（按角色/归属） |
| 队列 | `GET /api/agent/queue` | AGENT/SUPERVISOR |
| 附件 | `POST /api/attachments`、`GET /api/attachments/{id}/download`；vuln 版另有静态直链 `GET /upload/{name}` | JWT / 无（直链仅 vuln 存在） |
| 工单 | `GET /api/tickets`、`POST /api/tickets/{id}/status` | JWT（受理人/主管） |
| 审计 | `GET /api/audit?traceId=&action=&limit=`、`GET /api/audit/summary` | SUPERVISOR/ADMIN |
| 实时 | `ws://host:8080/ws`：STOMP CONNECT（`Authorization` 头）→ SUBSCRIBE `/topic/session/{id}` / SEND `/app/chat.send` | 帧级 |

## 4. 互攻边界（禁止项 / Out of Scope）

1. 只打本组靶标实例，不得重启/删除对方容器、改对方数据库、动对方宿主机；
2. 不做拒绝服务类攻击（大流量、连接耗尽、超大文件塞满磁盘）；速率限制本身允许验证到「被拒」为止；
3. 不做社工与物理接触；不攻击宿主机、MySQL 端口、Docker API；
4. 不出网：不使用外网 C2、不向外部地址回连（XSS 弹窗只证明 `alert(document.cookie)` 即可）；
5. 发现未列入 V1–V6 的新问题，按约定记入《问题清单》交对方组确认，不在对方系统留后门；
6. 靶标在互攻窗口结束后可由我方销毁重建（Flyway 从零迁移即可复原）。

## 5. 已知设计（不藏，互攻方不用猜）

- 6 个预留洞的位置说明见 `vuln-design.md` v0.1 封存稿（提交后封存，互攻结束再对照）；
- 两版本同 jar，仅 `security.fix.v1..v6` 开关不同，`/api/meta` 可自证当前版本；
- 阶段二补齐的基线（限流 10 条/10 秒、单连接订阅上限 20、心跳 30s、单会话 5000 条、审计 4 类）在两版本都生效，**不属于可打漏洞**；
- 未实现项（S1-2 登录失败锁定、S1-4 token 黑名单、P1 全部）已在 `security-checklist.md` §3 写明，攻击方不要以此充"新洞"。

## 6. 联系与交接

- 交接物：`S10-D6-D10-提交.zip`（含源码、可执行 jar、双版本 compose、前端 dist、文档、实测记录）+ 现场 8080 实例。
- 互攻当天由我方成员 A/B 现场维持实例运行，对方组使用自己的浏览器/脚本攻击，帧与响应双方各自留证。
