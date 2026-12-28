# -*- coding: utf-8 -*-
"""极简 STOMP 1.2 over WebSocket 客户端（websocket-client），用于黑盒验证与攻击脚本。
用法示例：
  python stomp_client.py listen --token <JWT|guestToken> --dest /topic/session/1001 --secs 5
  python stomp_client.py send   --token <JWT|guestToken> --dest /topic/session/1001 --session 1001 --content 'hi'
  python stomp_client.py sub    --token <JWT> --dest /topic/session/1002 --secs 2   # 只订阅，验证是否收到 ERROR
"""
import argparse
import json
import sys
import time
import uuid

import websocket

NUL = "\x00"


def frame(cmd, headers=None, body=""):
    lines = [cmd]
    for k, v in (headers or {}).items():
        lines.append(f"{k}:{v}")
    return "\n".join(lines) + "\n\n" + body + NUL


def parse(data):
    data = data.rstrip(NUL)
    if "\n\n" in data:
        head, body = data.split("\n\n", 1)
    else:
        head, body = data, ""
    parts = head.split("\n")
    cmd = parts[0]
    hdrs = {}
    for p in parts[1:]:
        if ":" in p:
            k, v = p.split(":", 1)
            hdrs[k] = v
    return cmd, hdrs, body


class Stomp:
    def __init__(self, url, token, timeout=5):
        self.ws = websocket.create_connection(url, timeout=timeout, http_proxy_host=None, http_proxy_port=None)
        self.ws.send(frame("CONNECT", {
            "accept-version": "1.2",
            "host": "localhost",
            "Authorization": "Bearer " + token,
        }))
        self.connected = False
        self.error = None
        self.connect_frame = None

    def wait_connected(self, secs=4):
        end = time.time() + secs
        while time.time() < end:
            try:
                raw = self.ws.recv()
            except Exception:
                break
            if not raw:
                break
            cmd, hdrs, body = parse(raw)
            if cmd == "CONNECTED":
                self.connected = True
                self.connect_frame = (cmd, hdrs, body)
                return True
            if cmd == "ERROR":
                self.error = (cmd, hdrs, body)
                return False
        return False

    def subscribe(self, dest, sub_id=None):
        sub_id = sub_id or ("sub-" + uuid.uuid4().hex[:8])
        self.ws.send(frame("SUBSCRIBE", {"id": sub_id, "destination": dest, "ack": "auto"}))
        return sub_id

    def send_msg(self, session_id, content, role=None, sender_id=None, display_name=None, extra=None):
        payload = {"sessionId": session_id, "content": content, "contentType": "TEXT"}
        if role is not None:
            payload["role"] = role
        if sender_id is not None:
            payload["senderId"] = sender_id
        if display_name is not None:
            payload["displayName"] = display_name
        if extra:
            payload.update(extra)
        body = json.dumps(payload, ensure_ascii=False)
        self.ws.send(frame("SEND", {"destination": "/app/chat.send", "content-type": "application/json"}, body))

    def recv_frame(self, timeout=3):
        self.ws.settimeout(timeout)
        try:
            raw = self.ws.recv()
        except Exception:
            return None
        if not raw:
            return None
        cmd, hdrs, body = parse(raw)
        return cmd, hdrs, body

    def close(self):
        try:
            self.ws.close()
        except Exception:
            pass


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("action", choices=["listen", "send", "sub", "one"])
    ap.add_argument("--url", default="ws://127.0.0.1:18085/ws")
    ap.add_argument("--token", required=True)
    ap.add_argument("--dest", default="/topic/session/1001")
    ap.add_argument("--session", type=int, default=1001)
    ap.add_argument("--content", default="hello")
    ap.add_argument("--role")
    ap.add_argument("--sender", type=int)
    ap.add_argument("--name")
    ap.add_argument("--secs", type=float, default=3)
    a = ap.parse_args()

    c = Stomp(a.url, a.token)
    ok = c.wait_connected()
    if not ok:
        print("CONNECT FAILED:", c.error)
        sys.exit(2)
    print("CONNECTED", c.connect_frame[1].get("version"))

    if a.action == "sub":
        c.subscribe(a.dest)
        for _ in range(int(a.secs * 2)):
            fr = c.recv_frame(timeout=0.6)
            if fr:
                print("FRAME", fr[0], fr[1], fr[2][:300])
                if fr[0] == "ERROR":
                    sys.exit(3)
        print("NO ERROR (subscribed ok)")
    elif a.action == "send":
        c.ws.send(frame("SUBSCRIBE", {"id": "s1", "destination": a.dest, "ack": "auto"}))
        time.sleep(0.3)
        c.send_msg(a.session, a.content, role=a.role, sender_id=a.sender, display_name=a.name)
        for _ in range(5):
            fr = c.recv_frame(timeout=1.5)
            if fr:
                print("FRAME", fr[0], fr[1], fr[2][:400])
                if fr[0] in ("MESSAGE", "ERROR"):
                    break
    elif a.action in ("listen", "one"):
        c.subscribe(a.dest)
        print("SUBSCRIBED", a.dest)
        end = time.time() + a.secs
        while time.time() < end:
            fr = c.recv_frame(timeout=max(0.2, end - time.time()))
            if fr:
                print("FRAME", fr[0], fr[1], fr[2][:400])
    c.close()


if __name__ == "__main__":
    main()
