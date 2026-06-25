import html, json, re, subprocess
from pathlib import Path

raw = subprocess.check_output(
    ["adb", "shell", "run-as", "com.example.scheduledutil", "cat", "shared_prefs/run_logs.xml"],
    text=True,
    errors="replace",
)
m = re.search(r'<string name="entries">(.*?)</string>', raw, re.DOTALL)
entries = json.loads(html.unescape(m.group(1))) if m else []
lines = []
for e in entries[:120]:
    rc = e.get("requestCode")
    msg = e.get("message", "")
    tag = e.get("tag", "")
    if rc == 1002 or tag in ("ClickVerifier", "PunchDialogHelper", "UnlockHelper"):
        lines.append(f"{e.get('level')} {tag} {msg}")
Path(r"D:\Program Files\asPro\ScheduledUtil\tools\step5_logs.txt").write_text(
    "\n".join(reversed(lines)), encoding="utf-8"
)
