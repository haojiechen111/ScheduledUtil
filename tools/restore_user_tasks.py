#!/usr/bin/env python3
"""从日志快照恢复 ScheduledUtil 任务到手机 shared_prefs。

使用前请复制 restore_config.example.json 为 restore_config.json 并填写全部必填项。
"""
import json
import subprocess
import sys
import tempfile
import uuid
from pathlib import Path

PKG = "com.example.scheduledutil"
SCRIPT_DIR = Path(__file__).resolve().parent
CONFIG_PATH = SCRIPT_DIR / "restore_config.json"
CONFIG_EXAMPLE_PATH = SCRIPT_DIR / "restore_config.example.json"

REQUIRED_REMOTE_KEYS = ("base_url", "device_id", "token")
PLACEHOLDER_MARKERS = (
    "",
    "YOUR_",
    "你的",
    "填写",
    "example",
    "changeme",
    "placeholder",
    "xxx",
)


def step_unlock(unlock_secret: str):
    return {
        "id": str(uuid.uuid4()),
        "type": "WAKE_UNLOCK",
        "label": "数字密码",
        "packageName": "",
        "delayMs": 1500,
        "clickText": "",
        "viewId": "",
        "fallbackX": 0.0,
        "fallbackY": 0.0,
        "useFallback": False,
        "timeoutMs": 15000,
        "systemAction": "HOME",
        "unlockMode": "PASSWORD",
        "unlockSecret": unlock_secret,
        "patternData": "",
        "unlockWaitMs": 1200,
        "patternDurationMs": 800,
    }


def step_launch(delay_ms=15000):
    return {
        "id": str(uuid.uuid4()),
        "type": "LAUNCH_APP",
        "label": "打开飞书",
        "packageName": "com.ss.android.lark",
        "delayMs": delay_ms,
        "clickText": "",
        "viewId": "",
        "fallbackX": 0.0,
        "fallbackY": 0.0,
        "useFallback": False,
        "timeoutMs": 15000,
        "systemAction": "HOME",
        "unlockMode": "WAKE_ONLY",
        "unlockSecret": "",
        "patternData": "",
        "unlockWaitMs": 1200,
        "patternDurationMs": 800,
    }


def step_click(text, label, view_id="", use_fallback=False, x=540.0, y=1300.0, delay_ms=3000):
    return {
        "id": str(uuid.uuid4()),
        "type": "CLICK_TEXT",
        "label": label,
        "packageName": "",
        "delayMs": delay_ms,
        "clickText": text,
        "viewId": view_id,
        "fallbackX": x,
        "fallbackY": y,
        "useFallback": use_fallback,
        "timeoutMs": 35000,
        "systemAction": "HOME",
        "unlockMode": "WAKE_ONLY",
        "unlockSecret": "",
        "patternData": "",
        "unlockWaitMs": 1200,
        "patternDurationMs": 800,
    }


def step_home():
    return {
        "id": str(uuid.uuid4()),
        "type": "SYSTEM_ACTION",
        "label": "回桌面",
        "packageName": "",
        "delayMs": 500,
        "clickText": "",
        "viewId": "",
        "fallbackX": 0.0,
        "fallbackY": 0.0,
        "useFallback": False,
        "timeoutMs": 15000,
        "systemAction": "HOME",
        "unlockMode": "WAKE_ONLY",
        "unlockSecret": "",
        "patternData": "",
        "unlockWaitMs": 1200,
        "patternDurationMs": 800,
    }


def feishu_flow(punch_text, punch_label, unlock_secret: str):
    return [
        step_unlock(unlock_secret),
        step_launch(),
        step_click("工作台", "工作台", "com.ss.android.lark:id/textItem"),
        step_click("假勤", "假勤", "com.ss.android.lark:id/name"),
        step_click(punch_text, punch_label, use_fallback=True, x=540.0, y=1300.0),
        step_home(),
    ]


# 恢复删除前日志中的 5 个任务 (#1005~#1009)
TASKS = [
    {
        "requestCode": 1005,
        "startHour": 8,
        "startMinute": 31,
        "endHour": 8,
        "endMinute": 51,
        "weekdayOnly": True,
        "skipHolidays": True,
        "scheduleEnabled": False,
        "label": "远程任务A",
    },
    {
        "requestCode": 1006,
        "startHour": 19,
        "startMinute": 31,
        "endHour": 20,
        "endMinute": 51,
        "weekdayOnly": True,
        "skipHolidays": True,
        "scheduleEnabled": False,
        "label": "下班",
    },
    {
        "requestCode": 1007,
        "startHour": 8,
        "startMinute": 31,
        "endHour": 8,
        "endMinute": 51,
        "weekdayOnly": True,
        "skipHolidays": True,
        "scheduleEnabled": True,
        "label": "上班打卡",
    },
    {
        "requestCode": 1008,
        "startHour": 19,
        "startMinute": 31,
        "endHour": 20,
        "endMinute": 51,
        "weekdayOnly": True,
        "skipHolidays": True,
        "scheduleEnabled": True,
        "label": "下班打卡",
    },
    {
        "requestCode": 1009,
        "startHour": 8,
        "startMinute": 31,
        "endHour": 8,
        "endMinute": 51,
        "weekdayOnly": True,
        "skipHolidays": True,
        "scheduleEnabled": False,
        "label": "远程任务B",
    },
]


def build_steps_by_task(unlock_secret: str):
    return {
        1005: feishu_flow("上班打卡", "上班打卡", unlock_secret),
        1006: feishu_flow("下班打卡", "下班打卡", unlock_secret),
        1007: feishu_flow("上班打卡", "上班打卡", unlock_secret),
        1008: feishu_flow("下班打卡", "下班打卡", unlock_secret),
        1009: feishu_flow("下班打卡", "下班打卡", unlock_secret),
    }


def is_placeholder(value: str) -> bool:
    text = value.strip()
    if not text:
        return True
    lower = text.lower()
    return any(marker in lower for marker in PLACEHOLDER_MARKERS)


def load_config() -> dict:
    if not CONFIG_PATH.exists():
        print(f"缺少配置文件: {CONFIG_PATH}", file=sys.stderr)
        print(f"请复制 {CONFIG_EXAMPLE_PATH.name} 为 restore_config.json 并填写全部必填项。", file=sys.stderr)
        sys.exit(1)

    try:
        config = json.loads(CONFIG_PATH.read_text(encoding="utf-8"))
    except json.JSONDecodeError as exc:
        print(f"restore_config.json 格式错误: {exc}", file=sys.stderr)
        sys.exit(1)

    errors: list[str] = []
    remote = config.get("remote")
    if not isinstance(remote, dict):
        errors.append("remote（对象）")
    else:
        for key in REQUIRED_REMOTE_KEYS:
            value = str(remote.get(key, "")).strip()
            if is_placeholder(value):
                errors.append(f"remote.{key}")

    unlock_secret = str(config.get("unlock_secret", "")).strip()
    if is_placeholder(unlock_secret):
        errors.append("unlock_secret")

    if errors:
        print("以下配置项必须填写真实值（不能留空或使用示例占位符）：", file=sys.stderr)
        for item in errors:
            print(f"  - {item}", file=sys.stderr)
        print(f"\n请编辑: {CONFIG_PATH}", file=sys.stderr)
        sys.exit(1)

    remote["base_url"] = str(remote["base_url"]).strip().rstrip("/")
    remote["device_id"] = str(remote["device_id"]).strip()
    remote["token"] = str(remote["token"]).strip()
    remote["poll_interval_sec"] = int(remote.get("poll_interval_sec", 30))
    remote["default_task_code"] = int(remote.get("default_task_code", 1007))
    remote["enabled"] = bool(remote.get("enabled", True))
    config["unlock_secret"] = unlock_secret
    config["remote"] = remote
    return config


def xml_map_string(key, value: str) -> str:
    escaped = (
        value.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace('"', "&quot;")
        .replace("'", "&apos;")
    )
    return f'    <string name="{key}">{escaped}</string>\n'


def write_xml(path: Path, entries: dict):
    body = "".join(xml_map_string(k, v) for k, v in entries.items())
    path.write_text(
        "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n"
        + body
        + "</map>\n",
        encoding="utf-8",
    )


def write_remote_xml(path: Path, remote: dict):
    body = (
        f'    <boolean name="enabled" value="{"true" if remote["enabled"] else "false"}" />\n'
        + xml_map_string("base_url", remote["base_url"])
        + xml_map_string("device_id", remote["device_id"])
        + xml_map_string("token", remote["token"])
        + f'    <int name="poll_interval_sec" value="{remote["poll_interval_sec"]}" />\n'
        + f'    <int name="default_task_code" value="{remote["default_task_code"]}" />\n'
    )
    path.write_text(
        "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n"
        + body
        + "</map>\n",
        encoding="utf-8",
    )


def adb(*args):
    return subprocess.run(["adb", *args], check=True, capture_output=True, text=True)


def main():
    config = load_config()
    remote = config["remote"]
    unlock_secret = config["unlock_secret"]
    steps_by_task = build_steps_by_task(unlock_secret)

    tasks_json = json.dumps(TASKS, ensure_ascii=False)
    steps_json = json.dumps(
        {str(k): v for k, v in steps_by_task.items()}, ensure_ascii=False
    )

    with tempfile.TemporaryDirectory() as tmp:
        tmp_path = Path(tmp)
        write_xml(tmp_path / "scheduled_tasks.xml", {"tasks": tasks_json})
        write_xml(tmp_path / "action_steps.xml", {"steps_by_task": steps_json})
        write_remote_xml(tmp_path / "remote_control.xml", remote)

        for name in ("scheduled_tasks.xml", "action_steps.xml", "remote_control.xml"):
            local = tmp_path / name
            adb("push", str(local), f"/sdcard/{name}")
            adb(
                "shell",
                f"run-as {PKG} cp /sdcard/{name} shared_prefs/{name}",
            )
            adb("shell", f"rm /sdcard/{name}")

    adb("shell", f"am force-stop {PKG}")
    adb("shell", f"am start -n {PKG}/.MainActivity")
    print("Restored 5 tasks:", [t["requestCode"] for t in TASKS])
    print("Remote device:", remote["device_id"])
    print("Default remote task:", remote["default_task_code"])


if __name__ == "__main__":
    main()
