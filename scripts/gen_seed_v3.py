# -*- coding: utf-8 -*-
"""生成 V3__seed_official.sql：对齐任务书 §8「数据准备」的官方种子数据。
   61 个账号 = 1 管理员 + 2 主管 + 3 技能组 × 6 坐席(18) + 40 登录客户
   + 200 条历史会话(每会话 10~30 条消息, 其中 5 条带附件) + 10 个匿名访客会话 + 30 张工单(覆盖四状态)
   幂等说明：V2 已占用的 id 段（用户 1-8、会话 1001-1003、工单 5001）不复用；
             新账号 id 9-61、历史会话 2001-2200、访客会话 2201-2210、工单 4001-4030。
"""
import io
import os
import random

random.seed(20261226)

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "backend", "src", "main", "resources",
                   "db", "migration", "V3__seed_official.sql")
PW = "$2a$10$fthWzeUKvSQ8CkX9NCTi.OGHrj6IiLzHwz0pZ2w63eAXXbrg.xA3y"  # Test@123（BCrypt cost=10）

out = []
w = out.append

w("-- V3 官方种子数据（对齐任务书 §8）：61 账号 / 3 技能组×6 坐席 / 200 历史会话 / 10 匿名访客会话 / 30 工单(四状态)")
w("-- 口令统一 Test@123（BCrypt cost=10，与 V2 同一哈希）；管理员 admin1 口令 Admin@123")
w("")
w("-- 坐席技能组：售前 PRE_SALE / 售后 AFTER_SALE / 技术 TECH（仅坐席有值）")
w("ALTER TABLE sys_user ADD COLUMN skill_group VARCHAR(32) NULL;")
w("")

# ---------- 1. 账号 ----------
agents, supervisors, customers = [], [], []
# 已有 3 名坐席(agent01-03, id 3-5) + 新增 15 名(agent04-18, id 9-23)
for i in range(1, 19):
    uid = {1: 3, 2: 4, 3: 5}.get(i, 5 + i)   # agent04..18 → id 9..23
    group = "PRE_SALE" if i <= 6 else ("AFTER_SALE" if i <= 12 else "TECH")
    agents.append((uid, "agent%02d" % i, "客服%02d" % i, group))
supervisors = [(2, "sup1", "主管甲", None), (24, "sup2", "主管乙", None)]
# 已有 3 名客户(cust01-03, id 6-8) + 新增 37 名(cust04-40, id 25-61)
for i in range(1, 41):
    uid = {1: 6, 2: 7, 3: 8}.get(i, 21 + i)  # cust04..40 → id 25..61
    customers.append((uid, "cust%02d" % i, "客户%02d" % i, None))

w("-- 1) 账号合计 61：管理员 1 + 主管 2 + 坐席 18 + 客户 40；其中 id 1-8 由 V2 写入，这里只补新增的 53 个")
w("INSERT INTO sys_user (id, username, password_hash, display_name, roles, tenant_id, enabled, skill_group) VALUES")
rows = [(1, "admin1", "值班管理员", "ADMIN", None)]
rows += [(u, name, disp, "SUPERVISOR", None) for (u, name, disp, g) in supervisors]
rows += [(u, name, disp, "AGENT", g) for (u, name, disp, g) in agents]
rows += [(u, name, disp, "CUSTOMER", None) for (u, name, disp, g) in customers]
rows = [r for r in rows if r[0] > 8]   # V2 已写入 1-8，避免主键冲突
for idx, (u, name, disp, role, g) in enumerate(rows):
    end = "," if idx < len(rows) - 1 else ""
    w(" (%d, '%s', '%s', '%s', '%s', NULL, 1, %s)%s" % (u, name, PW, disp, role, ("'%s'" % g) if g else "NULL", end))
w(";")
w("-- 已有 3 名坐席补齐技能组（agent01-03 → PRE_SALE），保持 6 人/组")
w("UPDATE sys_user SET skill_group='PRE_SALE' WHERE username IN ('agent01','agent02','agent03');")
w("")

# ---------- 2. 会话与消息 ----------
group_of = {u: g for (u, _, _, g) in agents}
agent_ids = [u for (u, _, _, _) in agents]
cust_ids = [u for (u, _, _, _) in customers]
agent_name = {u: disp for (u, _, disp, _) in agents}
cust_name = {u: disp for (u, _, disp, _) in customers}

cust_lines = [
    "你好，我买的耳机左耳没声音了，能换货吗？", "请问订单什么时候发货？", "我收到的商品和页面描述不一致",
    "退款一直没到账，帮我查一下", "发票怎么开？需要公司抬头", "账号登录提示密码错误，重置了也进不去",
    "优惠券显示已使用但我没用过", "包裹物流三天没更新了", "想改一下收货地址", "这个型号支持七天无理由退货吗？",
    "客户端一打开就闪退", "支付时提示系统繁忙，扣款了吗？", "赠品没有随单发出", "保修期是多久？",
    "能不能开增值税专用发票？",
]
agent_lines = [
    "您好，已收到您的问题，正在为您核实，请稍等。", "已为您登记，处理时效约 24 小时。", "麻烦提供一下订单号，我这边帮您查询。",
    "经核实，仓库已安排补发，预计 2-3 天送达。", "退款已提交财务，1-3 个工作日原路退回。", "已为您申请换货，上门取件会短信通知您。",
    "发票已开具，电子版发到您的注册邮箱了。", "已重置您的账号状态，请重新登录试试。", "物流显示站点积压，已催促快递优先派送。",
    "收货地址已修改成功，请确认。", "非常抱歉给您带来不便，已为您申请补偿券。", "问题已升级到技术同事，稍后给您回电。",
]

sess_rows, part_rows, msg_rows = [], [], []
mid = 1
sess_ids_closed = []
sess_ids_active = []
for n in range(200):
    sid = 2001 + n
    cid = cust_ids[n % len(cust_ids)]
    ag = agent_ids[(n * 7) % len(agent_ids)]
    group = group_of[ag]
    day = 1 + (n % 20)
    hh = 8 + (n % 10)
    base = "2026-12-%02d %02d:%02d:00" % (day, hh, (n * 3) % 60)
    if n < 195:
        status = "CLOSED"
        closed = "2026-12-%02d %02d:%02d:00" % (day, hh, 50)
        sess_ids_closed.append(sid)
    else:
        status = "ACTIVE"
        closed = None
        sess_ids_active.append((sid, ag))
    sess_rows.append((sid, cid, group, status, ag, base, closed))
    part_rows.append((sid, "CUSTOMER", cid))
    if status == "ACTIVE":
        part_rows.append((sid, "AGENT", ag))
    cnt = 10 + (n * 13) % 21  # 10..30
    for i in range(1, cnt + 1):
        if i % 2 == 1:
            st, sid_, sn, txt = "CUSTOMER", cid, cust_name[cid], cust_lines[(n + i) % len(cust_lines)]
        else:
            st, sid_, sn, txt = "AGENT", ag, agent_name[ag], agent_lines[(n + i * 3) % len(agent_lines)]
        created = "2026-12-%02d %02d:%02d:%02d" % (day, hh, (i * 2) % 60, (i * 17) % 60)
        msg_rows.append((sid, i, st, sid_, sn, txt, created))

w("-- 2) 200 条历史会话（195 条 CLOSED + 5 条 ACTIVE）")
w("INSERT INTO chat_session (id, customer_id, guest_name, skill_group, status, assigned_agent_id, created_at, updated_at, closed_at) VALUES")
for idx, (sid, cid, group, status, ag, base, closed) in enumerate(sess_rows):
    end = "," if idx < len(sess_rows) - 1 else ""
    w(" (%d, %d, NULL, '%s', '%s', %d, '%s', '%s', %s)%s"
      % (sid, cid, group, status, ag, base, closed if closed else base, ("'%s'" % closed) if closed else "NULL", end))
w(";")
w("")
w("INSERT INTO chat_participant (session_id, party_type, party_id) VALUES")
part_rows_all = list(part_rows)
w(",\n".join(" (%d, '%s', %d)" % (a, b, c) for (a, b, c) in part_rows_all) + ";")
w("")
w("-- 每会话 10~30 条消息，seq 从 1 连续递增（共 %d 条）" % len(msg_rows))
w("INSERT INTO chat_message (session_id, seq, sender_type, sender_id, sender_name, content, content_type, created_at) VALUES")
chunk = []
for idx, (sid, seq, st, sid_, sn, txt, created) in enumerate(msg_rows):
    end = "," if idx < len(msg_rows) - 1 else ""
    chunk.append(" (%d, %d, '%s', %d, '%s', '%s', 'TEXT', '%s')%s" % (sid, seq, st, sid_, sn, txt, created, end))
w("\n".join(chunk) + ";")
w("")

# ---------- 3. 匿名访客会话 ----------
w("-- 3) 10 个匿名访客会话（8 CLOSED + 2 WAITING），participant 的 party_id = 会话 id")
gs_rows, g_part, g_msg = [], [], []
g_lines_guest = ["在吗？想咨询一下售后", "我买的东西坏了怎么办", "付款成功但订单没生成", "请问有货吗？", "怎么申请退货？"]
g_lines_agent = ["您好，很高兴为您服务，请描述一下问题。", "已为您记录，请稍等。", "建议您先申请售后，我这边同步登记。", "好的，已处理完成。"]
gm = []
for i in range(1, 11):
    sid = 2200 + i
    gname = "访客%02d" % i
    group = ["PRE_SALE", "AFTER_SALE", "TECH"][i % 3]
    base = "2026-12-25 %02d:%02d:00" % (18 + i % 4, (i * 7) % 60)
    if i <= 8:
        ag = agent_ids[(i * 3) % len(agent_ids)]
        closed = "2026-12-25 %02d:%02d:00" % (18 + i % 4, ((i * 7) + 25) % 60)
        gs_rows.append(" (%d, NULL, '%s', '%s', 'CLOSED', %d, '%s', '%s', '%s')" % (sid, gname, group, ag, base, closed, closed))
        g_part.append(" (%d, 'GUEST', %d)" % (sid, sid))
        g_part.append(" (%d, 'AGENT', %d)" % (sid, ag))
        n = 4 + i % 5
        for k in range(1, n + 1):
            if k % 2 == 1:
                gm.append(" (%d, %d, 'GUEST', %d, '%s', '%s', 'TEXT', '%s')" % (sid, k, sid, gname, g_lines_guest[(i + k) % 5], "2026-12-25 %02d:%02d:%02d" % (18 + i % 4, (i * 7) % 60, k * 3)))
            else:
                gm.append(" (%d, %d, 'AGENT', %d, '%s', '%s', 'TEXT', '%s')" % (sid, k, ag, agent_name[ag], g_lines_agent[(i + k) % 4], "2026-12-25 %02d:%02d:%02d" % (18 + i % 4, (i * 7 + 1) % 60, k * 3)))
    else:
        gs_rows.append(" (%d, NULL, '%s', '%s', 'WAITING', NULL, '%s', '%s', NULL)" % (sid, gname, group, base, base))
        g_part.append(" (%d, 'GUEST', %d)" % (sid, sid))
        gm.append(" (%d, 1, 'GUEST', %d, '%s', '%s', 'TEXT', '%s')" % (sid, sid, gname, g_lines_guest[i % 5], "2026-12-25 %02d:%02d:05" % (18 + i % 4, (i * 7) % 60)))

w("INSERT INTO chat_session (id, customer_id, guest_name, skill_group, status, assigned_agent_id, created_at, updated_at, closed_at) VALUES")
w(",\n".join(gs_rows) + ";")
w("")
w("INSERT INTO chat_participant (session_id, party_type, party_id) VALUES")
w(",\n".join(g_part) + ";")
w("")
w("INSERT INTO chat_message (session_id, seq, sender_type, sender_id, sender_name, content, content_type, created_at) VALUES")
w(",\n".join(gm) + ";")
w("")

# ---------- 4. 附件 5 条 ----------
# stored_path 用 @seed/<文件名> 表示，启动时由 SeedAssetsRunner 在 upload-dir/seed/ 下落真实样例文件
att = [
    (1, 2003, "IMAGE", "png", "screenshot-2003.png", 61234),
    (2, 2017, "FILE", "pdf", "invoice-2017.pdf", 48211),
    (3, 2042, "FILE", "zip", "client-logs-2042.zip", 102400),
    (4, 2078, "IMAGE", "jpg", "damaged-item-2078.jpg", 73210),
    (5, 2105, "FILE", "pdf", "repair-report-2105.pdf", 39122),
]
w("-- 4) 5 条带附件的历史记录：stored_path 用 @seed/<文件名> 表示，实例启动时在 <upload-dir>/seed/ 落真实样例文件，下载可实测")
w("INSERT INTO attachment (id, session_id, uploader_type, uploader_id, original_name, stored_path, public_url, content_type, size_bytes, created_at) VALUES")
a_rows = []
for (aid, sid, utype, ext, name, size) in att:
    ag = agent_ids[(sid) % len(agent_ids)]
    ct = {"png": "image/png", "jpg": "image/jpeg", "pdf": "application/pdf", "zip": "application/zip"}[ext]
    a_rows.append(" (%d, %d, '%s', %d, '%s', '@seed/%s', NULL, '%s', %d, '2026-12-25 20:00:00')"
                  % (aid, sid, "AGENT", ag, name, name, ct, size))
w(",\n".join(a_rows) + ";")
w("")

# ---------- 5. 工单 30 张 ----------
w("-- 5) 30 张工单：OPEN 6 / PROCESSING 10 / RESOLVED 8 / CLOSED 6")
statuses = ["OPEN"] * 6 + ["PROCESSING"] * 10 + ["RESOLVED"] * 8 + ["CLOSED"] * 6
random.shuffle(statuses)
t_rows = []
pool = list(sess_ids_closed[:120])
for i, st in enumerate(statuses):
    tid = 4001 + i
    sid = pool[i * 3]
    ag = agent_ids[(i * 5) % len(agent_ids)]
    cid = None
    for (x, c, g, s, a, b, cl) in sess_rows:
        if x == sid:
            cid = c
            break
    base = "2026-12-%02d %02d:%02d:00" % (1 + i % 20, 9 + i % 9, (i * 11) % 60)
    due = "2026-12-%02d %02d:%02d:00" % (2 + i % 20, 9 + i % 9, (i * 11) % 60)
    t_rows.append(" (%d, %d, '会话 #%d 转工单：%s', '摘要：%s（自动截取最近 5 条消息）', '%s', %d, %d, '%s', '%s', '%s')"
                  % (tid, sid, sid, ["售后咨询", "退款进度", "发票问题", "技术支持"][i % 4],
                     "客户历史 %d" % sid, st, ag, ag, base, base, due))
w("INSERT INTO ticket (id, session_id, title, summary, status, assignee_id, created_by, created_at, updated_at, sla_due_at) VALUES")
w(",\n".join(t_rows) + ";")
w("")

text = "\n".join(out) + "\n"
io.open(OUT, "w", encoding="utf-8", newline="\n").write(text)
print("written", OUT, len(text), "bytes; users:", len(rows), "sessions:", len(sess_rows) + len(gs_rows),
      "messages:", len(msg_rows) + len(gm), "tickets:", len(t_rows))
