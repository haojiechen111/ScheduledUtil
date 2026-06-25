#!/usr/bin/env python3
import html, json, re, subprocess, sys

raw = subprocess.check_output(
    ["adb", "shell", "run-as", "com.example.scheduledutil", "cat", "shared_prefs/run_logs.xml"],
    text=True,
    errors="replace",
)
m = re.search(r'<string name="entries">(.*?)</string>', raw, re.DOTALL)
entries = json.loads(html.unescape(m.group(1))) if m else []
keywords = ("1002", "ClickVerifier", "PunchDialog", "解锁", "打卡", "截图", "中止", "关键", "弹窗", "步骤 5", "步骤 6")
for e in entries[:60]:
    msg = e.get("message", "")
    tag = e.get("tag", "")
    if e.get("requestCode") == 1002 or any(k in msg or k in tag for k in keywords):
        sys.stdout.buffer.write(
            f"{e.get('level'):5} {tag:22} {msg}\n".encode("utf-8")
        )
