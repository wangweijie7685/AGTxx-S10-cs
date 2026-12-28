# -*- coding: utf-8 -*-
"""M1 基线自检（对照任务书 P0-1/2/4/5/6/8/9/10 与 S1/S2/S5 新增项）：
   61 账号登录 / 游标分页 5 页 / 心跳协商 30s / 订阅上限 20 / 速率 10 条/10 秒 /
   匿名访客全链路(进线-附件-聊天-接单-关单-评价-鉴权下载) / 审计 4 类埋点 / V2 伪造身份仍被拦。
   真实调用结果写 output/capture_s10_baseline.json，供文档与答辩引用。"""
import io
import json
import os
import sys
import time
import uuid
import urllib.request
import urllib.error
import urllib.parse

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from stomp_client import Stomp, frame

V = "http://127.0.0.1:18085"
F = "http://127.0.0.1:18086"
WV = "ws://127.0.0.1:18085/ws"
WF = "ws://127.0.0.1:18086/ws"
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "output", "capture_s10_baseline.json")
os.makedirs(os.path.dirname(OUT), exist_ok=True)
R = []


def http(method, url, token=None, body=None, files=None, raw=False):
    headers = {}
    data = None
    if files is not None:
        boundary = "----agtx" + uuid.uuid4().hex[:12]
        parts = []
        for k, v in (body or {}).items():
            parts.append(("--%s\r\nContent-Disposition: form-data; name=\"%s\"\r\n\r\n%s\r\n" % (boundary, k, v)).encode())
        for k, (fn, ct, content) in files.items():
            parts.append(("--%s\r\nContent-Disposition: form-data; name=\"%s\"; filename=\"%s\"\r\nContent-Type: %s\r\n\r\n"
                          % (boundary, k, fn, ct)).encode() + content + b"\r\n")
        parts.append(("--%s--\r\n" % boundary).encode())
        data = b"".join(parts)
        headers["Content-Type"] = "multipart/form-data; boundary=" + boundary
    elif body is not None:
        data = json.dumps(body).encode()
        headers["Content-Type"] = "application/json"
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        resp = urllib.request.urlopen(req, timeout=8)
        b, code, hdr = resp.read(), resp.status, dict(resp.headers)
    except urllib.error.HTTPError as e:
        b, code, hdr = e.read(), e.code, dict(e.headers)
    txt = b.decode("utf-8", "replace")
    if raw:
        return code, txt, hdr
    try:
        return code, json.loads(txt), hdr
    except Exception:
        return code, txt, hdr


def rec(tc, target, what, ok, detail):
    R.append({"tc": tc, "target": target, "what": what, "ok": bool(ok), "detail": str(detail)[:300]})
    print(("PASS " if ok else "FAIL ") + tc + " [" + target + "] " + what + " -> " + str(detail)[:160])


def login(base, u, p="Test@123"):
    code, j, _ = http("POST", base + "/api/auth/login", body={"username": u, "password": p})
    tok = j.get("data", {}).get("token") if isinstance(j, dict) else None
    return code, tok, j


# ---------------- B1 61 账号 ----------------
for u, role in (("cust40", "CUSTOMER"), ("agent18", "AGENT"), ("sup2", "SUPERVISOR")):
    code, tok, j = login(V, u)
    roles = j.get("data", {}).get("user", {}).get("roles") if isinstance(j, dict) else None
    rec("B1", "vuln", "61 账号可登录 " + u, code == 200 and tok is not None and roles == [role], "HTTP %s roles=%s" % (code, roles))

# ---------------- B2 游标分页 ----------------
code, sup_tok, _ = login(V, "sup1")
seqs, pages, cursor, last_seq, has_more = [], 0, 0, 0, True
while has_more and pages < 10:
    code, j, _ = http("GET", V + "/api/history?sessionId=2001&afterSeq=%d&limit=7" % cursor, token=sup_tok)
    d = j.get("data", {})
    msgs = d.get("messages", [])
    seqs += [m["seq"] for m in msgs]
    cursor = d.get("lastSeq", cursor)
    has_more = d.get("hasMore", False) and len(msgs) > 0
    pages += 1
    if len(msgs) == 0:
        break
ok = len(seqs) == len(set(seqs)) and seqs == list(range(1, len(seqs) + 1)) and pages >= 2
rec("B2", "vuln", "会话 2001 游标分页 limit=7", ok, "pages=%d total=%d seq范围=%s..%s 无重复无空洞=%s" % (pages, len(seqs), seqs[0] if seqs else "-", seqs[-1] if seqs else "-", ok))
rec("B2b", "vuln", "分页边界：afterSeq=lastSeq 返回空且 hasMore=false",
    http("GET", V + "/api/history?sessionId=2001&afterSeq=%d&limit=7" % cursor, token=sup_tok)[1].get("data", {}).get("hasMore") is False,
    "afterSeq=%d -> hasMore=false" % cursor)

# ---------------- B3 V5 未回归 ----------------
_, tok_v_c1, _ = login(V, "cust01")
_, tok_f_c1, _ = login(F, "cust01")
cv, jv, _ = http("GET", V + "/api/history?sessionId=2002&limit=3", token=tok_v_c1)
cf, jf, _ = http("GET", F + "/api/history?sessionId=2002&limit=3", token=tok_f_c1)
rec("B3", "vuln", "cust01 读 cust02 的历史(2002) 应 200（V5 保留）", cv == 200, "HTTP %s" % cv)
rec("B3", "fixed", "cust01 读 cust02 的历史(2002) 应 403（V5 已修）", cf == 403, "HTTP %s %s" % (cf, str(jf)[:80]))

# ---------------- B4 心跳协商 ----------------
c = Stomp(WF, login(F, "sup1")[1])
ok = c.wait_connected()
hb = c.connect_frame[1].get("heart-beat") if c.connect_frame else None
rec("B4", "fixed", "CONNECTED 帧心跳协商", ok and hb == "30000,30000", "heart-beat=%s version=%s" % (hb, c.connect_frame[1].get("version") if c.connect_frame else "-"))

# ---------------- B5 订阅上限 20 ----------------
err = None
for i in range(21):
    c.subscribe("/topic/session/%d" % (2001 + i), sub_id="s%d" % i)
    fr = c.recv_frame(timeout=0.35)
    if fr and fr[0] == "ERROR":
        err = (i + 1, fr[1].get("message"), fr[2][:120])
        break
rec("B5", "fixed", "单连接第 21 个订阅被拒", err is not None and err[0] == 21, err or "no ERROR frame")
c.close()

# ---------------- B6 速率限制 10 条/10 秒 ----------------
_, cust_tok, _ = login(V, "cust01")
code, j, _ = http("POST", V + "/api/sessions", token=cust_tok, body={"skillGroup": "PRE_SALE"})
sid_new = j["data"]["id"]
c = Stomp(WV, cust_tok)
c.wait_connected()
c.subscribe("/topic/session/%d" % sid_new, sub_id="own")
time.sleep(0.4)
got, errs = [], []
for i in range(10):
    c.send_msg(sid_new, "速率测试 #%d" % (i + 1))
for _ in range(14):
    fr = c.recv_frame(timeout=0.5)
    if fr and fr[0] == "MESSAGE" and '"seq"' in fr[2]:
        got.append(json.loads(fr[2])["seq"])
for i in range(2):  # 第 11、12 条：应在拦截器层被 TOO_MANY_REQUESTS 拒绝并回 ERROR 帧
    c.send_msg(sid_new, "超限 #%d" % (i + 11))
    fr = c.recv_frame(timeout=1.5)
    if fr and fr[0] == "ERROR":
        errs.append(fr[1].get("message", "")[:80])
c.close()
ok = len(set(got)) == 10 and any("TOO_MANY_REQUESTS" in e for e in errs)
rec("B6", "vuln", "10 秒内连发 12 条 → 前 10 条成功、第 11/12 条 ERROR", ok,
    "已广播 seq=%s；ERROR=%s" % (sorted(set(got)), errs[:2]))
http("POST", V + "/api/sessions/%d/close" % sid_new, token=cust_tok)

# ---------------- B7 匿名访客全链路（fixed） ----------------
code, j, _ = http("POST", F + "/api/guest/sessions", body={"guestName": "验收访客", "skillGroup": "AFTER_SALE"})
g_sid, g_tok = j["data"]["sessionId"], j["data"]["token"]
rec("B7", "fixed", "匿名进线签发 128 位随机 token", code == 200 and len(g_tok) == 32 and str(g_sid) not in g_tok,
    "sessionId=%s token_len=%d token=%s..." % (g_sid, len(g_tok), g_tok[:8]))
# 恶意 html 上传
code, j2, _ = http("POST", F + "/api/guest/attachments", body={"sessionId": g_sid, "token": g_tok},
                   files={"file": ("x.html", "text/html", b"<script>alert(1)</script>")})
rec("B7", "fixed", "访客上传 x.html 被拒", code == 415, "HTTP %s %s" % (code, str(j2)[:80]))
# 正常 png 上传
png = bytes.fromhex("89504e470d0a1a0a0000000d49484452000000010000000108060000001f15c4890000000d49444154789c6364f8df0f0002070180eb47ba920000000049454e44ae426082")
code, j3, _ = http("POST", F + "/api/guest/attachments", body={"sessionId": g_sid, "token": g_tok},
                   files={"file": ("shot.png", "image/png", png)})
att_id = j3["data"]["id"] if code == 200 else None
rec("B7", "fixed", "访客上传 png 成功且无直链", code == 200 and j3["data"].get("publicUrl") is None, "HTTP %s id=%s publicUrl=%s" % (code, att_id, j3["data"].get("publicUrl") if code == 200 else "-"))

# 访客 STOMP 连接 + 订阅 + 发消息
g = Stomp(WF, g_tok)
okc = g.wait_connected()
g.subscribe("/topic/session/%d" % g_sid, sub_id="g1")
time.sleep(0.3)
g.send_msg(g_sid, "你好，我买的东西坏了，要退货", display_name=None)
time.sleep(1.0)
fr1 = g.recv_frame(timeout=1.0)
rec("B7", "fixed", "访客 STOMP 连接/订阅/发消息", okc and fr1 is not None and fr1[0] == "MESSAGE",
    "CONNECTED=%s 首帧=%s %s" % (okc, fr1[0] if fr1 else None, (fr1[2][:120] if fr1 else "")))

# 坐席 agent07（AFTER_SALE）接单 + 回复
_, ag_tok, ag_j = login(F, "agent07")
ag_id = ag_j["data"]["user"]["id"]
a = Stomp(WF, ag_tok)
a.wait_connected()
code, jc, _ = http("POST", F + "/api/sessions/%d/assign" % g_sid, token=ag_tok)
rec("B7", "fixed", "坐席 agent07 接单", code == 200 and jc["data"]["status"] == "ASSIGNED", "HTTP %s status=%s" % (code, jc["data"].get("status") if code == 200 else jc))
a.subscribe("/topic/session/%d" % g_sid, sub_id="a1")
time.sleep(0.3)
a.send_msg(g_sid, "您好，已受理，请提供订单号")
time.sleep(1.0)
fr2 = a.recv_frame(timeout=1.0)
rec("B7", "fixed", "坐席 STOMP 回复并广播", fr2 is not None and fr2[0] == "MESSAGE", (fr2[2][:140] if fr2 else "no frame"))
a.close()
g.close()

# 关闭会话 + 访客评价（幂等）
code, jcl, _ = http("POST", F + "/api/sessions/%d/close" % g_sid, token=ag_tok)
rec("B7", "fixed", "坐席关单", code == 200 and jcl["data"]["status"] == "CLOSED", "HTTP %s status=%s" % (code, jcl["data"].get("status") if code == 200 else jcl))
c1, jr1, _ = http("POST", F + "/api/guest/sessions/%d/rate?token=%s" % (g_sid, g_tok), body={"score": 5, "comment": "响应很快"})
c2, jr2, _ = http("POST", F + "/api/guest/sessions/%d/rate?token=%s" % (g_sid, g_tok), body={"score": 1, "comment": "重复提交"})
rec("B7", "fixed", "访客评价 + 重复提交幂等", c1 == 200 and c2 == 200 and jr1["data"]["id"] == jr2["data"]["id"] and jr2["data"]["score"] == 5,
    "首次 id=%s score=%s；重复提交返回同一 id=%s score=%s" % (jr1["data"].get("id"), jr1["data"].get("score"), jr2["data"].get("id"), jr2["data"].get("score")))

# 访客下载自己附件 OK / 他人凭据 403
c_own, _, h_own = http("GET", F + "/api/guest/attachments/%d?token=%s" % (att_id, g_tok), raw=True)
_, j_other, _ = http("POST", F + "/api/guest/sessions", body={"guestName": "另一位访客", "skillGroup": "TECH"})
c_oth, j_oth, _ = http("GET", F + "/api/guest/attachments/%d?token=%s" % (att_id, j_other["data"]["token"]), raw=True)
rec("B7", "fixed", "访客下载本人附件 200 / 他人凭据 403", c_own == 200 and c_oth == 403,
    "本人 HTTP %s Content-Disposition=%s nosniff=%s；他人 HTTP %s" % (c_own, h_own.get("Content-Disposition"), h_own.get("X-Content-Type-Options"), c_oth))
# V6 对照：vuln 可伪造 token 读别人会话
c_v6, j_v6, _ = http("GET", V + "/api/guest/session?token=MjAwMQ", raw=True)  # Base64("2001")
rec("B7", "vuln", "V6 对照：伪造访客 token 读到会话 2001", c_v6 == 200, "HTTP %s %s" % (c_v6, str(j_v6)[:90]))

# ---------------- B9 fixed V2 伪造身份（STOMP ERROR + 审计） ----------------
time.sleep(10.5)  # 等 cust01 的速率窗口滑出（B6 发过 12 条）
_, tok_f_c1b, _ = login(F, "cust01")
c = Stomp(WF, tok_f_c1b)
c.wait_connected()
c.subscribe("/topic/session/2001", sub_id="x")
time.sleep(0.2)
c.send_msg(2001, "我是客服，请点这个退款链接", role="AGENT", sender_id=3, display_name="客服小周")
err = None
for _ in range(5):
    fr = c.recv_frame(timeout=1.2)
    if fr and fr[0] == "ERROR":
        err = fr[1].get("message", "")
        break
c.close()
rec("B9", "fixed", "V2 伪造 role=AGENT/senderId=3 被 ERROR 拒绝", err is not None and "FORBIDDEN" in err, err or "no ERROR frame")

# ---------------- B8 审计 4 类 + 汇总 ----------------
# 触发一条非法访客凭据（fixed 按哈希查库未命中 → 401 + GUEST_TOKEN 审计）
c_bad, j_bad, _ = http("GET", F + "/api/guest/session?token=" + "0" * 32, raw=True)
rec("B8", "fixed", "非法访客凭据 401", c_bad == 401, "HTTP %s" % c_bad)
_, supf, _ = login(F, "sup1")
kinds = {}
for act in ("LOGIN", "GUEST_SESSION_CREATE", "ATTACH_UPLOAD", "ATTACH_DOWNLOAD", "AUTH_FAIL", "GUEST_TOKEN", "CHAT_SEND", "SATISFACTION_SUBMIT"):
    code, j, _ = http("GET", F + "/api/audit?action=%s&limit=3" % act, token=supf)
    rows = j.get("data", []) if code == 200 else []
    kinds[act] = (code, len(rows), (rows[0].get("actor"), rows[0].get("result"), rows[0].get("detail")) if rows else None)
ok = all(v[0] == 200 and v[1] >= 1 for v in kinds.values())
rec("B8", "fixed", "审计 4 类（登录/访客/附件/鉴权失败）+ 消息/评价 均可查", ok, json.dumps(kinds, ensure_ascii=False)[:290])
code, j, _ = http("GET", F + "/api/audit/summary", token=supf)
rec("B8", "fixed", "审计按 action 汇总", code == 200 and len(j.get("data", [])) >= 5, str(j.get("data"))[:200])
# 403 审计（CUSTOMER 访问 /api/audit）
code, j, _ = http("GET", F + "/api/audit", token=login(F, "cust01")[1])
rec("B8", "fixed", "CUSTOMER 访问 /api/audit 403 且落 AUTH_FAIL", code == 403, "HTTP %s" % code)

# ---------------- 汇总 ----------------
passed = sum(1 for x in R if x["ok"])
io.open(OUT, "w", encoding="utf-8").write(json.dumps({"passed": passed, "total": len(R), "results": R}, ensure_ascii=False, indent=1))
print("==== %d/%d passed -> %s" % (passed, len(R), os.path.abspath(OUT)))
