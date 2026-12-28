# -*- coding: utf-8 -*-
"""补测 fixed 实例：工单流转 / 满意度幂等 / 越权 403 / 审计 traceId / 未登录 401，真实输出落 output/capture_s10_extra.json"""
import json
import os
import sys
import urllib.request
import urllib.error

F = "http://127.0.0.1:18086"
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "output", "capture_s10_extra.json")
os.makedirs(os.path.dirname(OUT), exist_ok=True)
R = []


def http(method, path, token=None, body=None):
    data = None
    headers = {}
    if body is not None:
        data = json.dumps(body).encode()
        headers["Content-Type"] = "application/json"
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(F + path, data=data, headers=headers, method=method)
    try:
        r = urllib.request.urlopen(req, timeout=6)
        code, txt = r.status, r.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        code, txt = e.code, e.read().decode("utf-8", "replace")
    return code, txt


def login(u, p="Test@123"):
    c, t = http("POST", "/api/auth/login", body={"username": u, "password": p})
    return json.loads(t)["data"]["token"]


def rec(tc, what, code, txt):
    R.append({"tc": tc, "what": what, "http": code, "body": txt[:300]})
    print(tc, "|", what, "| HTTP", code, "|", txt[:160])


TA = login("agent01")
TA2 = login("agent02")
TC1 = login("cust01")
TC2 = login("cust02")
TS = login("sup1")

rec("TC-01", "登录 admin1 错口令", *http("POST", "/api/auth/login", body={"username": "admin1", "password": "wrong"}))
rec("TC-01", "未登录访问 /api/agent/queue", *http("GET", "/api/agent/queue"))
rec("TC-01", "CUSTOMER 访问 /api/agent/queue", *http("GET", "/api/agent/queue", token=TC1))
rec("TC-01", "篡改 JWT 签名访问 /api/auth/me", *http("GET", "/api/auth/me", token=TC1[:-4] + "AAAA"))
rec("TC-01", "CUSTOMER 访问 /api/audit（主管接口）", *http("GET", "/api/audit", token=TC1))

rec("TC-03", "agent01 抢单 1003（WAITING）", *http("POST", "/api/sessions/1003/assign", token=TA))
rec("TC-03", "agent02 再抢 1003（已被占用）", *http("POST", "/api/sessions/1003/assign", token=TA2))
rec("TC-03", "agent01 重复抢 1003（幂等）", *http("POST", "/api/sessions/1003/assign", token=TA))
rec("TC-06", "cust02 读 1001 详情（非参与者）", *http("GET", "/api/sessions/1001", token=TC2))
rec("TC-06", "agent02 读 1001 历史（非受理坐席）", *http("GET", "/api/history?sessionId=1001", token=TA2))

c, t = http("POST", "/api/sessions/1001/ticket", token=TA)
rec("TC-09", "agent01 把 1001 转工单", c, t)
tid = json.loads(t)["data"]["id"] if c == 200 else 5002
rec("TC-09", "agent02 改工单状态（非受理人）", *http("PATCH", f"/api/tickets/{tid}/status", token=TA2, body={"status": "PROCESSING"}))
rec("TC-09", "OPEN → PROCESSING", *http("PATCH", f"/api/tickets/{tid}/status", token=TA, body={"status": "PROCESSING"}))
rec("TC-09", "PROCESSING → RESOLVED", *http("PATCH", f"/api/tickets/{tid}/status", token=TA, body={"status": "RESOLVED"}))
rec("TC-09", "RESOLVED → CLOSED", *http("PATCH", f"/api/tickets/{tid}/status", token=TA, body={"status": "CLOSED"}))
rec("TC-09", "CLOSED → RESOLVED（非法迁移）", *http("PATCH", f"/api/tickets/{tid}/status", token=TA, body={"status": "RESOLVED"}))

rec("TC-10", "会话未关闭时评价（cust01 评 1001）", *http("POST", "/api/sessions/1001/rate", token=TC1, body={"score": 5, "comment": "未关闭就评"}))
rec("TC-08", "关闭 1001（受理坐席 agent01）", *http("POST", "/api/sessions/1001/close", token=TA))
rec("TC-10", "cust02 评价 1001（非本人会话）", *http("POST", "/api/sessions/1001/rate", token=TC2, body={"score": 1}))
rec("TC-10", "cust01 评价 1001（5 分）", *http("POST", "/api/sessions/1001/rate", token=TC1, body={"score": 5, "comment": "响应很快"}))
rec("TC-10", "cust01 重复评价（幂等）", *http("POST", "/api/sessions/1001/rate", token=TC1, body={"score": 1, "comment": "改低分"}))
rec("TC-10", "评分越界（score=6）", *http("POST", "/api/sessions/1001/rate", token=TC1, body={"score": 6}))

c, t = http("GET", "/api/audit?limit=8", token=TS)
rec("TC-11", "主管查最近审计", c, t)
try:
    rows = json.loads(t)["data"]
    tid_ = [r for r in rows if r.get("action") in ("TICKET_TRANSITION", "SATISFACTION_SUBMIT")]
    if tid_:
        c2, t2 = http("GET", "/api/audit?traceId=" + str(tid_[0].get("traceId")), token=TS)
        rec("TC-11", "按 traceId 查审计", c2, t2)
except Exception as e:
    rec("TC-11", "解析审计失败", 0, str(e))

rec("TC-12", "GET /api/meta", *http("GET", "/api/meta"))

with open(OUT, "w", encoding="utf-8") as f:
    json.dump(R, f, ensure_ascii=False, indent=1)
print("saved", OUT, len(R))
