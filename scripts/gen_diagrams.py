#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""S10 软件工程图生成器：同一份定义产出 draw.io 源文件(.drawio) + PNG + Mermaid(.mmd)。
涵盖指导书要求的 5 种标准图 + 第 6 张「信任边界与攻击面草图」(阶段一讲解/概要设计 §4 必填)。
用法：python scripts/gen_diagrams.py
"""
import os
import html
import uuid

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))  # AGTxx-S10-cs
DRAWIO_DIR = os.path.join(ROOT, "docs", "drawio")
IMG_DIR = os.path.join(ROOT, "docs", "img")
MERMAID_DIR = os.path.join(ROOT, "docs", "mermaid")
for d in (DRAWIO_DIR, IMG_DIR, MERMAID_DIR):
    os.makedirs(d, exist_ok=True)

# 配色（浅色主题）
C = {
    "actor": "#E8F1FF", "usecase": "#FFFFFF", "box": "#F4F6FA",
    "comp": "#DCEBFF", "store": "#DFF3E4", "cloud": "#FFF0D6",
    "trust": "#FDE8E8", "entity": "#EAF3FF", "class": "#FFFFFF",
    "life": "#E8EEF8", "msg": "#334155", "line": "#475569",
    "stroke": "#334155", "accent": "#1D4ED8",
    # 分区配色
    "z_untrust": ("#FFF1F2", "#DC2626", "#991B1B"),
    "z_edge": ("#FFFBEB", "#D97706", "#92400E"),
    "z_trust": ("#ECFDF5", "#059669", "#065F46"),
    "z_sys": ("#F1F5F9", "#64748B", "#334155"),
}

def node(nid, label, x, y, w, h, shape="rect", fill="#FFFFFF", style_extra=""):
    return dict(id=nid, label=label, x=x, y=y, w=w, h=h, shape=shape, fill=fill, extra=style_extra)

def edge(src, dst, label="", style="solid", dashed=False, curve=0.0, ldy=0.0, ldx=0.0):
    return dict(src=src, dst=dst, label=label, style=style, dashed=dashed, curve=curve, ldy=ldy, ldx=ldx)

def zone(zid, label, x, y, w, h, theme="z_sys"):
    return dict(id=zid, label=label, x=x, y=y, w=w, h=h, theme=theme)

DIAGRAMS = {}


# ============ 1. 用例图 ============
usecase_zones = [
    zone("z_actor", "参与者（角色）", 16, 30, 190, 560, "z_sys"),
    zone("z_sys", "S10 在线客服与工单系统", 236, 20, 630, 580, "z_comp"),
]
usecase_actors = [
    node("a_guest", "GUEST\n匿名访客", 36, 70, 150, 70, "actor", C["actor"]),
    node("a_cust", "CUSTOMER\n登录客户", 36, 220, 150, 70, "actor", C["actor"]),
    node("a_agent", "AGENT\n客服坐席", 36, 370, 150, 70, "actor", C["actor"]),
    node("a_sup", "SUPERVISOR\n客服主管", 36, 520, 150, 70, "actor", C["actor"]),
]
usecase_nodes = [
    node("uc5", "登录（JWT 8h）", 270, 60, 250, 48, "ellipse", C["usecase"]),
    node("uc1", "匿名发起会话并领 token", 270, 128, 250, 48, "ellipse", C["usecase"]),
    node("uc6", "发起 / 查看本人会话", 270, 196, 250, 48, "ellipse", C["usecase"]),
    node("uc2", "订阅本会话 / 实时收发消息", 270, 264, 250, 48, "ellipse", C["usecase"]),
    node("uc3", "上传 / 鉴权下载附件", 270, 332, 250, 48, "ellipse", C["usecase"]),
    node("uc4", "提交满意度评价（幂等）", 270, 400, 250, 48, "ellipse", C["usecase"]),
    node("uc7", "查看本人会话历史", 270, 468, 250, 48, "ellipse", C["usecase"]),
    node("uc9", "查看排队队列", 580, 60, 250, 48, "ellipse", C["usecase"]),
    node("uc10", "抢单接入 WAITING→ASSIGNED", 580, 128, 250, 48, "ellipse", C["usecase"]),
    node("uc11", "关闭会话（受理坐席/主管）", 580, 196, 250, 48, "ellipse", C["usecase"]),
    node("uc8", "会话转工单（带摘要）", 580, 264, 250, 48, "ellipse", C["usecase"]),
    node("uc12", "工单流转 OPEN→…→CLOSED", 580, 332, 250, 48, "ellipse", C["usecase"]),
    node("uc13", "审计查询（按 traceId）", 580, 400, 250, 48, "ellipse", C["usecase"]),
    node("uc14", "全量会话只读 / 接管", 580, 468, 250, 48, "ellipse", C["usecase"]),
]
usecase_edges = [
    edge("a_guest", "uc1"), edge("a_guest", "uc2"), edge("a_guest", "uc3"), edge("a_guest", "uc4"),
    edge("a_cust", "uc5"), edge("a_cust", "uc6"), edge("a_cust", "uc2"), edge("a_cust", "uc3"),
    edge("a_cust", "uc4"), edge("a_cust", "uc7"),
    edge("a_agent", "uc5"), edge("a_agent", "uc9"), edge("a_agent", "uc10"), edge("a_agent", "uc11"),
    edge("a_agent", "uc8"), edge("a_agent", "uc12"), edge("a_agent", "uc2"), edge("a_agent", "uc3"),
    edge("a_sup", "uc5"), edge("a_sup", "uc13"), edge("a_sup", "uc11"), edge("a_sup", "uc12"),
    edge("a_sup", "uc14"),
    edge("uc10", "uc2", "接入后", "dash", True),
    edge("uc8", "uc12", "生成工单", "dash", True),
]
DIAGRAMS["01-用例图"] = dict(
    title="S10 在线客服与工单系统 · 用例图",
    zones=usecase_zones, nodes=usecase_actors + usecase_nodes, edges=usecase_edges,
    mermaid="""flowchart LR
  G[GUEST 匿名访客] --> UC1[匿名发起会话并领 token]
  G --> UC2[订阅本会话 / 实时收发消息]
  G --> UC3[上传 / 鉴权下载附件]
  G --> UC4[提交满意度评价]
  C[CUSTOMER 登录客户] --> UC5[登录 JWT]
  C --> UC6[发起 / 查看本人会话]
  C --> UC7[查看本人会话历史]
  C --> UC2
  C --> UC3
  C --> UC4
  A[AGENT 坐席] --> UC5
  A --> UC9[查看排队队列]
  A --> UC10[抢单接入]
  A --> UC11[关闭会话]
  A --> UC8[会话转工单]
  A --> UC12[工单流转]
  S[SUPERVISOR 主管] --> UC5
  S --> UC13[审计查询 traceId]
  S --> UC14[全量会话只读/接管]
  UC10 -.接入后.-> UC2
  UC8 -.生成工单.-> UC12
""")

# ============ 2. 架构图 ============
arch_zones = [
    zone("z_ext", "客户端（不可信区）", 18, 28, 232, 300, "z_untrust"),
    zone("z_edge", "接入层（反代 / 静态）", 262, 28, 228, 300, "z_edge"),
    zone("z_in", "应用层 · Spring Boot 3.3.5 单实例", 504, 28, 560, 486, "z_trust"),
]
arch_nodes = [
    node("browser", "浏览器\n访客端 H5 / 坐席工作台\n（阶段一：curl + stomp_client）", 40, 96, 190, 84, "rect", C["comp"]),
    node("nginx", "Nginx / Vite dev\n/api、/ws 反向代理", 286, 96, 180, 84, "rect", C["box"]),
    node("be", "Spring Boot 3.3.5\nSecurity + FixSwitch", 528, 58, 230, 72, "rect", C["comp"]),
    node("rest", "REST 通道\n6 Controller · 22 接口\nJwtAuthFilter 默认拒绝", 528, 186, 230, 82, "rect", C["cloud"]),
    node("ws", "STOMP 通道 /ws\nCONNECT / SUBSCRIBE / SEND\n入站拦截器 AuthChannelInterceptor", 528, 306, 230, 90, "rect", C["cloud"]),
    node("mysql", "MySQL 5.7\ncs_vuln / cs_fixed\n9 张表", 822, 54, 200, 80, "cylinder", C["store"]),
    node("fs", "附件目录\nupload-vuln / upload-fixed", 822, 164, 200, 72, "cylinder", C["store"]),
    node("audit", "cs_audit\ntraceId 串联全链路", 822, 264, 200, 72, "cylinder", C["store"]),
    node("broker", "SimpleBroker\n/topic/session/{id}", 822, 372, 200, 68, "rect", C["store"]),
]
arch_edges = [
    edge("browser", "nginx", "HTTPS"),
    edge("nginx", "be", "反代"),
    edge("be", "rest"),
    edge("be", "ws"),
    edge("ws", "broker", "广播", ldx=26, ldy=10),
    edge("be", "mysql"),
    edge("be", "fs"),
    edge("be", "audit"),
]
DIAGRAMS["02-架构图"] = dict(
    title="S10 系统架构与双版本部署（含信任边界分区）",
    zones=arch_zones, nodes=arch_nodes, edges=arch_edges,
    mermaid="""flowchart TB
  subgraph EXT[客户端 不可信区]
    B[浏览器 访客端 / 坐席工作台]
  end
  subgraph EDGE[接入层]
    N[Nginx /api 与 /ws 反代]
  end
  subgraph APP[应用层 Spring Boot 3.3.5 单实例]
    BE[Security + FixSwitch]
    REST[REST 通道 6 Controller]
    WS[STOMP 通道 /ws + AuthChannelInterceptor]
    BRK[SimpleBroker /topic/session/id]
  end
  subgraph DATA[数据层]
    DB[(MySQL cs_vuln / cs_fixed 9 表)]
    FS[(附件目录 upload-*)]
    AUD[(cs_audit traceId)]
  end
  B -->|HTTPS| N
  N -->|反代| BE
  BE --> REST
  BE -->|ChannelInterceptor| WS
  WS --> BRK
  BE --> DB
  BE --> FS
  BE --> AUD
""")

# ============ 3. E-R 图 ============
er_nodes = [
    node("e_user", "SYS_USER\npk id, username\nroles, password_hash", 40, 40, 195, 86, "rect", C["entity"]),
    node("e_sess", "CHAT_SESSION\npk id, customer_id\nguest_name, status\nassigned_agent_id", 300, 40, 205, 100, "rect", C["entity"]),
    node("e_part", "CHAT_PARTICIPANT\npk id, session_id\nparty_type, party_id", 570, 40, 205, 86, "rect", C["entity"]),
    node("e_msg", "CHAT_MESSAGE\npk id, session_id\nseq(UK) sender_id\ncontent, trace_id", 840, 40, 195, 100, "rect", C["entity"]),
    node("e_tok", "GUEST_TOKEN\npk id, session_id\ntoken_hash, expire_at", 40, 180, 195, 86, "rect", C["entity"]),
    node("e_att", "ATTACHMENT\npk id, session_id\nstored_path, public_url\nsize_bytes", 300, 190, 205, 96, "rect", C["entity"]),
    node("e_tkt", "TICKET\npk id, session_id\nstatus, assignee_id\nsla_due_at", 570, 180, 205, 96, "rect", C["entity"]),
    node("e_sat", "SATISFACTION\npk id, session_id(UK)\nscore, comment", 840, 180, 195, 86, "rect", C["entity"]),
    node("e_aud", "CS_AUDIT\npk id, trace_id\nactor, action, path\nresult, detail", 570, 330, 205, 96, "rect", C["entity"]),
]
er_edges = [
    edge("e_user", "e_sess"),
    edge("e_sess", "e_part"),
    edge("e_sess", "e_msg"),
    edge("e_sess", "e_tok"),
    edge("e_sess", "e_att"),
    edge("e_sess", "e_tkt"),
    edge("e_sess", "e_sat"),
    edge("e_user", "e_tkt"),
    edge("e_user", "e_part"),
]
DIAGRAMS["03-ER图"] = dict(
    title="S10 实体关系图（E-R 图，9 张表）",
    nodes=er_nodes, edges=er_edges,
    mermaid="""erDiagram
  SYS_USER ||--o{ CHAT_SESSION : customer_id
  SYS_USER ||--o{ CHAT_PARTICIPANT : party_id
  SYS_USER ||--o{ TICKET : assignee_id
  CHAT_SESSION ||--o{ CHAT_PARTICIPANT : has
  CHAT_SESSION ||--o{ CHAT_MESSAGE : has
  CHAT_SESSION ||--o{ GUEST_TOKEN : issues
  CHAT_SESSION ||--o{ ATTACHMENT : has
  CHAT_SESSION ||--o{ TICKET : converts
  CHAT_SESSION ||--o| SATISFACTION : rated_by
  CS_AUDIT {
    bigint id
    varchar trace_id
    varchar actor
    varchar action
  }
""")

# ============ 4. 类图 ============
class_nodes = [
    node("c_jwtf", "JwtAuthFilter\n+doFilterInternal()", 40, 40, 185, 66, "rect", C["class"]),
    node("c_jwts", "JwtService\n+issue()\n+parse()", 40, 140, 185, 82, "rect", C["class"]),
    node("c_ctx", "AuthContext\n+current()", 40, 255, 185, 66, "rect", C["class"]),
    node("c_fix", "FixSwitch（横切开关）\n+on(code)", 40, 360, 185, 68, "rect", C["trust"]),
    node("c_guest", "GuestService\n+issueToken()\n+resolveSessionId()", 40, 470, 185, 90, "rect", C["class"]),
    node("c_ic", "AuthChannelInterceptor\n+preSend()\n-authorizeSubscribe()\n-authorizeSend()", 280, 40, 215, 100, "rect", C["class"]),
    node("c_wsp", "WsPrincipal\n+getName() / getRole()", 280, 180, 215, 70, "rect", C["class"]),
    node("c_sessc", "SessionController\n+sessions()+history()\n+assign()+close()+rate()", 560, 40, 220, 92, "rect", C["class"]),
    node("c_sesss", "SessionService\n+isParticipant()\n+claim()+toTicket()\n+history()+rate()", 560, 170, 220, 100, "rect", C["class"]),
    node("c_tick", "TicketService\n+updateStatus()", 560, 310, 220, 66, "rect", C["class"]),
    node("c_chatc", "ChatController\n@MessageMapping /chat.send", 850, 40, 215, 72, "rect", C["class"]),
    node("c_chats", "ChatService\n+append()\n+sanitizeHtml()", 850, 150, 215, 84, "rect", C["class"]),
    node("c_att", "AttachmentService\n+upload()\n+magicMatches()", 850, 270, 215, 84, "rect", C["class"]),
    node("c_aud", "AuditService\n+log() / logWithTrace()\n+recent()", 850, 390, 215, 84, "rect", C["class"]),
]
class_edges = [
    edge("c_jwtf", "c_jwts"), edge("c_jwtf", "c_ctx"),
    edge("c_ic", "c_wsp"), edge("c_ic", "c_sesss", "isParticipant()", "dash", True),
    edge("c_sessc", "c_sesss"), edge("c_sesss", "c_chats", "append()"),
    edge("c_chatc", "c_chats"), edge("c_sesss", "c_tick"),
    edge("c_att", "c_sesss", "canAccess()", "dash", True),
    edge("c_ic", "c_fix", "V1/V2", "dash", True),
    edge("c_sesss", "c_fix", "V5", "dash", True),
    edge("c_guest", "c_fix", "V6", "dash", True),
    edge("c_chats", "c_fix", "V3", "dash", True),
    edge("c_att", "c_fix", "V4", "dash", True),
    edge("c_sesss", "c_aud", "log()", "dash", True),
    edge("c_chatc", "c_aud", "logWithTrace()", "dash", True),
]
DIAGRAMS["04-类图"] = dict(
    title="S10 核心类图（V1–V6 为 FixSwitch 植入点）",
    nodes=class_nodes, edges=class_edges,
    mermaid="""classDiagram
  class JwtAuthFilter { +doFilterInternal() }
  class JwtService { +issue() +parse() }
  class AuthContext { +current() }
  class FixSwitch { +on(code) }
  class GuestService { +issueToken() +resolveSessionId() }
  class AuthChannelInterceptor { +preSend() -authorizeSubscribe() -authorizeSend() }
  class WsPrincipal { +getName() +getRole() }
  class SessionController { +sessions() +history() +assign() +close() +rate() }
  class SessionService { +isParticipant() +claim() +toTicket() +history() +rate() }
  class TicketService { +updateStatus() }
  class ChatController { +send() }
  class ChatService { +append() +sanitizeHtml() }
  class AttachmentService { +upload() +magicMatches() }
  class AuditService { +log() +logWithTrace() +recent() }
  JwtAuthFilter --> JwtService
  JwtAuthFilter --> AuthContext
  AuthChannelInterceptor --> WsPrincipal
  SessionController --> SessionService
  SessionService --> ChatService : append()
  ChatController --> ChatService
  SessionService --> TicketService
  AttachmentService --> SessionService : canAccess()
  AuthChannelInterceptor ..> FixSwitch : V1/V2
  SessionService ..> FixSwitch : V5
  GuestService ..> FixSwitch : V6
  ChatService ..> FixSwitch : V3
  AttachmentService ..> FixSwitch : V4
  SessionService ..> AuditService : log()
  ChatController ..> AuditService : logWithTrace()
  AuthChannelInterceptor ..> SessionService : isParticipant()
""")

# ============ 5. 时序图 ============
seq_lanes = ["访客端", "坐席端", "STOMP拦截器", "ChatController", "ChatService", "MySQL", "Broker"]
seq_msgs = [
    ("访客端", "STOMP拦截器", "CONNECT  Authorization: <访客 token>"),
    ("STOMP拦截器", "STOMP拦截器", "resolveSessionId → WsPrincipal(G:1004) → CONNECTED"),
    ("访客端", "STOMP拦截器", "SUBSCRIBE /topic/session/1004"),
    ("STOMP拦截器", "STOMP拦截器", "isParticipant? 是 → 放行（vuln 版跳过 → V1）"),
    ("坐席端", "STOMP拦截器", "CONNECT  Authorization: Bearer <JWT> → U:3"),
    ("坐席端", "STOMP拦截器", "SEND /app/chat.send {sessionId:1004, content:…}"),
    ("STOMP拦截器", "STOMP拦截器", "senderId/role 与 U:3 一致? 否则 ERROR（V2）"),
    ("STOMP拦截器", "ChatController", "@MessageMapping(\"/chat.send\") 投递"),
    ("ChatController", "ChatService", "append(sessionId, sender, content, traceId)"),
    ("ChatService", "MySQL", "SELECT MAX(seq)+1 → INSERT chat_message(seq=1)"),
    ("ChatService", "MySQL", "UPDATE chat_session SET status='ACTIVE'"),
    ("ChatController", "Broker", "convertAndSend(/topic/session/1004, view)"),
    ("Broker", "访客端", "MESSAGE seq=1"),
    ("Broker", "坐席端", "MESSAGE seq=1"),
    ("ChatController", "MySQL", "INSERT cs_audit(trace_id=ws-xxxx, CHAT_SEND)"),
]
lane_x = {name: 60 + i * 150 for i, name in enumerate(seq_lanes)}
seq_nodes = [node("lane_" + str(i), name, lane_x[name], 20, 140, 50, "rect", C["life"])
             for i, name in enumerate(seq_lanes)]
seq_edges = []
for i, (s, d, label) in enumerate(seq_msgs):
    seq_edges.append(edge("lane_" + str(seq_lanes.index(s)),
                          "lane_" + str(seq_lanes.index(d)), label))
DIAGRAMS["05-时序图"] = dict(
    title="S10 STOMP 连接 / 订阅 / 发送 与广播时序图（含 seq 分配与 traceId 审计）",
    nodes=seq_nodes, edges=seq_edges, is_sequence=True, seq_msgs=seq_msgs, lane_x=lane_x,
    mermaid="""sequenceDiagram
  participant G as 访客端
  participant A as 坐席端
  participant I as STOMP拦截器
  participant C as ChatController
  participant S as ChatService
  participant D as MySQL
  participant B as Broker
  G->>I: CONNECT Authorization: 访客 token
  I->>I: resolveSessionId → WsPrincipal(G:1004)
  G->>I: SUBSCRIBE /topic/session/1004
  I->>I: isParticipant? 是 → 放行 (vuln 跳过 V1)
  A->>I: CONNECT Bearer JWT → U:3
  A->>I: SEND /app/chat.send
  I->>I: senderId/role 一致? 否则 ERROR (V2)
  I->>C: @MessageMapping 投递
  C->>S: append(...)
  S->>D: MAX(seq)+1 → INSERT seq=1
  S->>D: UPDATE status=ACTIVE
  C->>B: convertAndSend /topic/session/1004
  B-->>G: MESSAGE seq=1
  B-->>A: MESSAGE seq=1
  C->>D: INSERT cs_audit trace_id=ws-xxxx
""")

# ============ 6. 信任边界与攻击面草图 ============
tb_zones = [
    zone("z_u", "① 外部不可信输入", 20, 40, 250, 440, "z_untrust"),
    zone("z_b", "② 信任边界（帧级鉴权 / 归属校验）", 300, 40, 300, 440, "z_edge"),
    zone("z_t", "③ 可信域", 630, 40, 340, 440, "z_trust"),
]
tb_nodes = [
    node("u_http", "HTTP 请求 / JWT / token 参数\n（访客、客户、坐席、主管）", 40, 88, 210, 62, "rect", "#EEF2FF"),
    node("u_ws", "STOMP 帧\nCONNECT / SUBSCRIBE / SEND\n+ JSON 帧体（可伪造字段）", 40, 178, 210, 80, "rect", "#EEF2FF"),
    node("u_atk", "攻击面（六个预留漏洞入口）\nV1 订阅他人主题 · V2 伪造身份\nV3 注入 HTML · V4 上传 html\nV5 换 sessionId 读历史 · V6 伪造 token", 40, 300, 210, 130, "rect", "#FEE2E2"),
    node("b1", "边界 1 · 入口校验\nJwtAuthFilter + SecurityConfig\nJwtService 验签(iss/aud/exp)\nUNAUTHORIZED → ERROR 帧", 320, 90, 260, 110, "rect", C["cloud"]),
    node("b2", "边界 2 · 业务授权\nAuthChannelInterceptor#preSend\nisParticipant / canAccess\nsanitizeHtml · 附件五件套\nfix.on(V1..V6) 六开关", 320, 240, 260, 130, "rect", C["cloud"]),
    node("t_svc", "Service 业务层\nSession / Chat / Ticket / Attachment", 650, 90, 300, 62, "rect", C["comp"]),
    node("t_db", "MySQL cs_vuln / cs_fixed（9 张表）", 650, 176, 300, 56, "cylinder", C["store"]),
    node("t_fs", "附件目录 upload-*（UUID 名）", 650, 256, 300, 56, "cylinder", C["store"]),
    node("t_aud", "cs_audit（traceId 串联）", 650, 336, 300, 56, "cylinder", C["store"]),
]
tb_edges = [
    edge("u_http", "b1", "V5 / V6"),
    edge("u_ws", "b1", "V1 / V2 / V3"),
    edge("u_atk", "b2", "攻击尝试", "dash", True),
    edge("b1", "b2"),
    edge("b2", "t_svc"),
    edge("b2", "t_fs", "V4"),
    edge("t_svc", "t_db"),
    edge("t_svc", "t_aud"),
]
DIAGRAMS["06-信任边界与攻击面图"] = dict(
    title="S10 信任边界与攻击面草图（不可信输入 → 两层边界 → 可信域）",
    zones=tb_zones, nodes=tb_nodes, edges=tb_edges,
    mermaid="""flowchart LR
  subgraph U[外部不可信输入]
    U1[HTTP 请求 / JWT / token 参数]
    U2[STOMP 帧 CONNECT / SUBSCRIBE / SEND + JSON 帧体]
    U3[攻击面 V1-V6]
  end
  subgraph B1[信任边界 1 入口校验]
    F1[JwtAuthFilter + SecurityConfig<br/>JwtService 验签<br/>UNAUTHORIZED → ERROR 帧]
  end
  subgraph B2[信任边界 2 业务授权]
    F2[AuthChannelInterceptor preSend<br/>isParticipant / canAccess<br/>sanitizeHtml + 附件五件套<br/>fix.on V1..V6]
  end
  subgraph T[可信域]
    S[Service 业务层]
    D[(MySQL cs_vuln/cs_fixed)]
    FS[(附件目录 upload-*)]
    AUD[(cs_audit traceId)]
  end
  U1 -->|V5/V6| F1
  U2 -->|V1/V2/V3| F1
  U3 -.攻击尝试.-> F2
  F1 --> F2 --> S
  F2 -->|V4| FS
  S --> D
  S --> AUD
""")


# ================= 写出 draw.io XML =================
def drawio_style(n):
    sh = n["shape"]
    base = "whiteSpace=wrap;html=1;fontFamily=Microsoft YaHei;fontSize=12;fillColor=%s;strokeColor=%s;" % (
        n["fill"], C["stroke"])
    if sh == "ellipse":
        return base + "ellipse;"
    if sh == "actor":
        return base + "shape=umlActor;verticalLabelPosition=bottom;verticalAlign=top;rounded=0;"
    if sh == "cylinder":
        return base + "shape=cylinder3;boundedLbl=1;size=12;"
    return base + "rounded=1;arcSize=8;"

def zone_style(z):
    fill, stroke, fc = C.get(z["theme"], C["z_sys"])
    return ("rounded=1;arcSize=4;dashed=1;dashPattern=8 8;whiteSpace=wrap;html=1;"
            "fillColor=%s;strokeColor=%s;strokeWidth=1.6;fontColor=%s;fontSize=12;"
            "fontStyle=1;fontFamily=Microsoft YaHei;verticalAlign=top;align=left;"
            "spacingLeft=10;spacingTop=6;container=0;" % (fill, stroke, fc))

def write_drawio(name, d):
    cells = ['<mxCell id="0"/>', '<mxCell id="1" parent="0"/>']
    for z in d.get("zones", []):
        val = html.escape(z["label"])
        cells.append(
            f'<mxCell id="{z["id"]}" value="{val}" style="{zone_style(z)}" vertex="1" parent="1">'
            f'<mxGeometry x="{z["x"]}" y="{z["y"]}" width="{z["w"]}" height="{z["h"]}" as="geometry"/>'
            f'</mxCell>')
    for n in d["nodes"]:
        val = html.escape(n["label"]).replace("\n", "&#xa;")
        st = drawio_style(n) + n["extra"]
        cells.append(
            f'<mxCell id="{n["id"]}" value="{val}" style="{st}" vertex="1" parent="1">'
            f'<mxGeometry x="{n["x"]}" y="{n["y"]}" width="{n["w"]}" height="{n["h"]}" as="geometry"/>'
            f'</mxCell>')
    for i, e in enumerate(d["edges"]):
        st = "html=1;rounded=0;endArrow=block;endFill=1;strokeColor=%s;strokeWidth=1.5;fontSize=11;fontFamily=Microsoft YaHei;" % C["line"]
        if e["dashed"] or e["style"] == "dash":
            st += "dashed=1;"
        if e["label"]:
            st += "labelBackgroundColor=#FFFFFF;fontColor=#B91C1C;"
        if abs(e["curve"]) > 0.01:
            st += "curved=1;exitX=0.5;exitY=1;exitDx=0;exitDy=0;entryX=0.5;entryY=0;entryDx=0;entryDy=0;"
        lbl = html.escape(e["label"])
        cells.append(
            f'<mxCell id="e{i}" value="{lbl}" style="{st}" edge="1" parent="1" '
            f'source="{e["src"]}" target="{e["dst"]}"><mxGeometry relative="1" as="geometry"/></mxCell>')
    mx = max([z["x"] + z["w"] for z in d.get("zones", [])] + [n["x"] + n["w"] for n in d["nodes"]])
    my = max([z["y"] + z["h"] for z in d.get("zones", [])] + [n["y"] + n["h"] for n in d["nodes"]])
    xml = ('<mxfile host="app.diagrams.net" version="24.7.17">'
           f'<diagram id="{uuid.uuid4().hex[:8]}" name="{html.escape(name)}">'
           f'<mxGraphModel dx="1422" dy="800" grid="1" gridSize="10" guides="1" tooltips="1" '
           f'connect="1" arrows="1" fold="1" page="1" pageScale="1" pageWidth="{mx + 60}" pageHeight="{my + 80}" '
           'math="0" shadow="0"><root>' + "".join(cells) + '</root></mxGraphModel></diagram></mxfile>')
    path = os.path.join(DRAWIO_DIR, name + ".drawio")
    with open(path, "w", encoding="utf-8") as f:
        f.write(xml)
    return path


# ================= 写出 Mermaid =================
def write_mermaid(name, d):
    path = os.path.join(MERMAID_DIR, name + ".mmd")
    with open(path, "w", encoding="utf-8") as f:
        f.write(d["mermaid"])
    return path


# ================= 写出 PNG（matplotlib） =================
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.patches import FancyBboxPatch, Ellipse, FancyArrowPatch
from matplotlib.font_manager import FontProperties

FONT = FontProperties(fname=r"C:\Windows\Fonts\msyh.ttc")

def write_png(name, d):
    if d.get("is_sequence"):
        return write_sequence_png(name, d)
    nodes = {n["id"]: n for n in d["nodes"]}
    maxx = max([n["x"] + n["w"] for n in d["nodes"]] + [z["x"] + z["w"] for z in d.get("zones", [])])
    maxy = max([n["y"] + n["h"] for n in d["nodes"]] + [z["y"] + z["h"] for z in d.get("zones", [])])
    fig, ax = plt.subplots(figsize=(max(10, maxx / 95), max(6, maxy / 85)), dpi=160)
    ax.set_xlim(-20, maxx + 20)
    ax.set_ylim(maxy + 70, -70)
    ax.axis("off")
    ax.text(maxx / 2, -42, d["title"], ha="center", va="center",
            fontsize=15, fontweight="bold", fontproperties=FONT, color="#0F172A")

    # zones (backmost)
    for z in d.get("zones", []):
        fill, stroke, fc = C.get(z["theme"], C["z_sys"])
        ax.add_patch(FancyBboxPatch((z["x"], z["y"]), z["w"], z["h"],
                     boxstyle="round,pad=2,rounding_size=10", facecolor=fill,
                     edgecolor=stroke, linewidth=1.6, linestyle=(0, (7, 5)), zorder=0))
        ax.text(z["x"] + 12, z["y"] + 16, z["label"], ha="left", va="center",
                fontsize=10.5, fontweight="bold", fontproperties=FONT, color=fc, zorder=1)

    # edges (behind nodes)
    for e in d["edges"]:
        s, t = nodes[e["src"]], nodes[e["dst"]]
        sx, sy = s["x"] + s["w"] / 2, s["y"] + s["h"] / 2
        tx, ty = t["x"] + t["w"] / 2, t["y"] + t["h"] / 2
        conn = "arc3,rad=%s" % e["curve"] if abs(e["curve"]) > 0.01 else "arc3,rad=0"
        ax.add_patch(FancyArrowPatch((sx, sy), (tx, ty), arrowstyle="-|>",
                     mutation_scale=11, linewidth=1.2, color=C["line"],
                     linestyle="--" if (e["dashed"] or e["style"] == "dash") else "-",
                     connectionstyle=conn,
                     shrinkA=min(s["w"], s["h"]) * 0.42, shrinkB=min(t["w"], t["h"]) * 0.42,
                     zorder=2))
        if e["label"]:
            ax.text((sx + tx) / 2 + e["ldx"], (sy + ty) / 2 - 6 + e["ldy"], e["label"], ha="center", va="center",
                    fontsize=8.5, fontproperties=FONT, color="#B91C1C",
                    bbox=dict(facecolor="white", edgecolor="none", alpha=0.88, pad=1), zorder=4)

    for n in d["nodes"]:
        x, y, w, h = n["x"], n["y"], n["w"], n["h"]
        if n["shape"] == "ellipse":
            p = Ellipse((x + w / 2, y + h / 2), w, h, facecolor=n["fill"],
                        edgecolor=C["stroke"], linewidth=1.3, zorder=3)
            ax.add_patch(p)
        else:
            p = FancyBboxPatch((x, y), w, h, boxstyle="round,pad=2,rounding_size=7",
                               facecolor=n["fill"], edgecolor=C["stroke"],
                               linewidth=1.3, zorder=3)
            ax.add_patch(p)
        ax.text(x + w / 2, y + h / 2, n["label"], ha="center", va="center",
                fontsize=9.2, fontproperties=FONT, color="#0F172A", zorder=4,
                linespacing=1.25)
    path = os.path.join(IMG_DIR, name + ".png")
    plt.tight_layout()
    plt.savefig(path, bbox_inches="tight", facecolor="white")
    plt.close(fig)
    return path


def write_sequence_png(name, d):
    lanes = seq_lanes
    xs = [d["lane_x"][k] + 75 for k in lanes]
    n = len(seq_msgs)
    fig_h = max(7, (n * 52 + 170) / 85)
    fig, ax = plt.subplots(figsize=(13.5, fig_h), dpi=160)
    ax.set_xlim(-20, max(xs) + 90)
    ax.set_ylim(n * 52 + 150, -20)
    ax.axis("off")
    ax.text((max(xs)) / 2, -12, d["title"], ha="center", va="center",
            fontsize=15, fontweight="bold", fontproperties=FONT, color="#0F172A")
    for i, k in enumerate(lanes):
        cx = xs[i]
        ax.add_patch(FancyBboxPatch((cx - 72, 20), 144, 46, boxstyle="round,pad=2,rounding_size=7",
                     facecolor=C["life"], edgecolor=C["stroke"], linewidth=1.3))
        ax.text(cx, 43, k, ha="center", va="center", fontsize=10.5,
                fontweight="bold", fontproperties=FONT, color="#0F172A")
        ax.plot([cx, cx], [66, 95 + n * 52], linestyle="--", color="#94A3B8", linewidth=1.1)
    idx = {k: i for i, k in enumerate(lanes)}
    for j, (s, t, label) in enumerate(seq_msgs):
        y = 95 + j * 52
        x1, x2 = xs[idx[s]], xs[idx[t]]
        if s == t:
            ax.add_patch(FancyArrowPatch((x1, y), (x1 + 55, y), arrowstyle="-|>",
                         connectionstyle="arc3,rad=0.4", mutation_scale=11,
                         linewidth=1.3, color=C["msg"]))
            ax.text(x1 + 80, y - 10, label, ha="left", va="center", fontsize=9,
                    fontproperties=FONT, color="#0F172A")
        else:
            ax.add_patch(FancyArrowPatch((x1, y), (x2, y), arrowstyle="-|>",
                         mutation_scale=11, linewidth=1.3, color=C["msg"]))
            ax.text((x1 + x2) / 2, y - 9, label, ha="center", va="center",
                    fontsize=8.7, fontproperties=FONT, color="#1E3A8A",
                    bbox=dict(facecolor="white", edgecolor="none", alpha=0.9, pad=1))
    path = os.path.join(IMG_DIR, name + ".png")
    plt.tight_layout()
    plt.savefig(path, bbox_inches="tight", facecolor="white")
    plt.close(fig)
    return path


if __name__ == "__main__":
    for name, d in DIAGRAMS.items():
        p1 = write_drawio(name, d)
        p2 = write_png(name, d)
        p3 = write_mermaid(name, d)
        print("OK:", name, "|", os.path.basename(p1), os.path.basename(p2), os.path.basename(p3))
