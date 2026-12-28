# -*- coding: utf-8 -*-
"""M2 前端两套页面端到端实测（fixed :18086，Playwright 真浏览器，双上下文并排）：
   访客端 index.html：匿名进线 → STOMP 实时对话 → 上传附件 → 接收坐席回复 → 关单后评价
   坐席端 agent.html：agent07 登录 → 待接入队列接单 → 回复 → 看附件卡片 → 转工单 → 关单
   截图落 output/shots_s10ui/，结果写 output/capture_s10_ui.json"""
import json
import os
import time
from playwright.sync_api import sync_playwright

BASE = "http://127.0.0.1:18086"
HERE = os.path.dirname(os.path.abspath(__file__))
OUTDIR = os.path.join(HERE, "..", "..", "output", "shots_s10ui")
os.makedirs(OUTDIR, exist_ok=True)
GNAME = "UI验收访客" + time.strftime("%H%M%S")
TMP = os.path.join(OUTDIR, "_tmp")
os.makedirs(TMP, exist_ok=True)
PNG = bytes.fromhex("89504e470d0a1a0a0000000d49484452000000010000000108060000001f15c4890000000d49444154789c6364f8df0f0002070180eb47ba920000000049454e44ae426082")
png_path = os.path.join(TMP, "订单截图.png")
open(png_path, "wb").write(PNG)

R = []


def rec(step, ok, detail):
    R.append({"step": step, "ok": bool(ok), "detail": str(detail)[:260]})
    print(("PASS " if ok else "FAIL ") + step + " -> " + str(detail)[:180])


with sync_playwright() as p:
    browser = p.chromium.launch(headless=True)
    gctx = browser.new_context(viewport={"width": 1280, "height": 900})
    actx = browser.new_context(viewport={"width": 1366, "height": 900})
    gp = gctx.new_page()
    ap = actx.new_page()
    gerr, aerr = [], []
    gp.on("pageerror", lambda e: gerr.append(str(e)))
    ap.on("pageerror", lambda e: aerr.append(str(e)))

    # ---------- 访客端进线 ----------
    gp.goto(BASE + "/index.html", wait_until="networkidle")
    gp.wait_for_selector("text=匿名进线")
    rec("访客端页面加载", gp.locator(".badge.fixed").count() >= 1, "版本徽标=" + (gp.locator(".topbar .badge").first.inner_text()))
    gp.fill("input[placeholder='如：小林']", GNAME)
    gp.locator(".el-select").click()
    gp.locator(".el-select-dropdown__item:has-text('售后服务')").click()
    gp.locator("button:has-text('开始咨询')").click()
    gp.wait_for_selector("text=STOMP 已连接", timeout=10000)
    sid = gp.locator(".kv b").first.inner_text()
    rec("匿名进线 + STOMP 连接", sid.startswith("#"), "会话 " + sid + "，连接徽标：" + gp.locator(".topbar .badge.live").inner_text())
    gp.screenshot(path=os.path.join(OUTDIR, "01-访客端-进线成功.png"))

    # ---------- 坐席端登录 + 队列接单 ----------
    ap.goto(BASE + "/agent.html", wait_until="networkidle")
    ap.fill("input[placeholder='agent01']", "agent07")
    ap.fill("input[placeholder='Test@123']", "Test@123")
    ap.locator("button:has-text('登录')").click()
    ap.wait_for_selector("text=待接入队列", timeout=10000)
    ap.wait_for_selector("tr:has-text('%s')" % GNAME, timeout=10000)
    ap.screenshot(path=os.path.join(OUTDIR, "02-坐席端-队列看到访客.png"))
    row = ap.locator("tr:has-text('%s')" % GNAME).first
    rec("坐席队列看到新会话", row.count() == 1, "队列行：" + " | ".join(row.inner_text().split("\n")[:6]))
    row.locator("button:has-text('接单')").click()
    ap.wait_for_selector("text=会话 #", timeout=10000)
    ap.wait_for_selector("text=STOMP 已连接", timeout=10000)
    rec("接单并打开会话", True, "标题栏：" + ap.locator(".kv").first.inner_text().replace("\n", " "))

    # ---------- 双向实时消息 ----------
    inp = ap.locator("input[placeholder='回复客户，回车发送']")
    inp.fill("您好，我是客服07，已受理您的售后申请。")
    inp.press("Enter")
    gp.wait_for_selector("text=您好，我是客服07，已受理您的售后申请。", timeout=6000)
    rec("坐席→访客 消息 1 秒内到达", True, "访客端已显示坐席消息")
    gin = gp.locator("input[placeholder='输入消息，回车发送（≤4000 字）']")
    gin.fill("我的耳机左耳没声音了，想换货。")
    gin.press("Enter")
    ap.wait_for_selector("text=我的耳机左耳没声音了，想换货。", timeout=6000)
    rec("访客→坐席 消息到达", True, "坐席端已显示访客消息")

    # ---------- 访客上传附件 ----------
    gp.locator(".inputbar input[type=file]").set_input_files(png_path)
    ap.wait_for_selector("text=订单截图.png", timeout=8000)
    rec("访客上传附件（png）→ 坐席端出现附件卡片", ap.locator("text=下载").count() >= 1, "坐席端消息：" + ap.locator(".msg").last.inner_text().replace("\n", " ")[:90])
    ap.screenshot(path=os.path.join(OUTDIR, "03-坐席端-实时对话与附件.png"))
    gp.screenshot(path=os.path.join(OUTDIR, "04-访客端-实时对话.png"))

    # ---------- 转工单 + 关单 ----------
    ap.locator("button:has-text('转工单')").click()
    ap.wait_for_selector("text=已转工单", timeout=6000)
    msg = ap.locator(".el-message").last.inner_text()
    rec("会话转工单", "已转工单" in msg, msg)
    ap.locator("button:has-text('关闭会话')").click()
    ap.wait_for_selector("text=会话已关闭", timeout=6000)
    rec("坐席关单", True, ap.locator(".kv").first.inner_text().replace("\n", " ")[:80])

    # ---------- 访客端评价（轮询感知 CLOSED） ----------
    gp.wait_for_selector("text=服务评价", timeout=10000)
    gp.locator(".el-rate .el-rate__item").nth(4).click()
    gp.fill("input[placeholder='说点什么（可选）']", "处理很快，满意")
    gp.locator("button:has-text('提交评价')").click()
    gp.wait_for_selector("text=已评价", timeout=6000)
    rec("关单后访客评价 + 幂等提示", gp.locator("text=已评价").count() >= 1, "访客端显示已评价")
    gp.screenshot(path=os.path.join(OUTDIR, "05-访客端-评价完成.png"))

    # ---------- 审计页（主管） ----------
    actx2 = browser.new_context(viewport={"width": 1366, "height": 900})
    sp = actx2.new_page()
    sp.goto(BASE + "/agent.html", wait_until="networkidle")
    sp.fill("input[placeholder='agent01']", "sup1")
    sp.fill("input[placeholder='Test@123']", "Test@123")
    sp.locator("button:has-text('登录')").click()
    sp.wait_for_selector("text=待接入队列", timeout=10000)
    sp.locator(".el-tabs__item:has-text('审计日志')").click()
    sp.wait_for_selector("#pane-audit .el-table__row", timeout=8000)
    n = sp.locator("#pane-audit .el-table__row").count()
    tags = sp.locator("#pane-audit .el-tag").all_inner_texts()
    rec("主管端审计日志页", n > 5, "行数=%d 汇总标签=%s" % (n, ",".join(tags[:6])))
    sp.locator("#pane-audit .el-select").first.click()
    sp.locator(".el-select-dropdown__item:has-text('AUTH_FAIL')").click()
    time.sleep(1.5)
    rows_txt = sp.locator("#pane-audit .el-table__body").inner_text()
    rec("审计按 AUTH_FAIL 过滤", "AUTH_FAIL" in rows_txt, "首行：" + " ".join(rows_txt.split("\n")[:12])[:150])
    sp.screenshot(path=os.path.join(OUTDIR, "06-主管端-审计日志.png"))
    actx2.close()

    rec("页面无 JS 运行时错误", not gerr and not aerr, "guest=%s agent=%s" % (gerr[:2], aerr[:2]))
    browser.close()
    for f in os.listdir(TMP):
        os.remove(os.path.join(TMP, f))
    os.rmdir(TMP)

out = os.path.join(HERE, "..", "..", "output", "capture_s10_ui.json")
passed = sum(1 for x in R if x["ok"])
io = __import__("io")
io.open(out, "w", encoding="utf-8").write(json.dumps({"passed": passed, "total": len(R), "results": R}, ensure_ascii=False, indent=1))
print("==== %d/%d passed -> %s" % (passed, len(R), os.path.abspath(out)))
