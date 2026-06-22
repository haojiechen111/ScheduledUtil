#!/usr/bin/env python3
"""从日志快照恢复 ScheduledUtil 任务到手机 shared_prefs。"""
import json
import subprocess
import tempfile
import uuid
from pathlib import Path

PKG = "com.example.scheduledutil"


def step_unlock():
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
        "unlockSecret": "",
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


def feishu_flow(punch_text, punch_label):
    return [
        step_unlock(),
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

STEPS_BY_TASK = {
    1005: feishu_flow("上班打卡", "上班打卡"),
    1006: feishu_flow("下班打卡", "下班打卡"),
    1007: feishu_flow("上班打卡", "上班打卡"),
    1008: feishu_flow("下班打卡", "下班打卡"),
    1009: feishu_flow("下班打卡", "下班打卡"),
}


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


def adb(*args):
    return subprocess.run(["adb", *args], check=True, capture_output=True, text=True)


def main():
    tasks_json = json.dumps(TASKS, ensure_ascii=False)
    steps_json = json.dumps(
        {str(k): v for k, v in STEPS_BY_TASK.items()}, ensure_ascii=False
    )

    with tempfile.TemporaryDirectory() as tmp:
        tmp_path = Path(tmp)
        write_xml(tmp_path / "scheduled_tasks.xml", {"tasks": tasks_json})
        write_xml(tmp_path / "action_steps.xml", {"steps_by_task": steps_json})

        remote_lines = [
            '    <boolean name="enabled" value="true" />',
            '    <string name="base_url">https://YOUR_SCF_URL.ap-guangzhou.tencentscf.com</string>',
            '    <string name="device_id">YOUR_DEVICE_ID</string>',
            '    <string name="token">YOUR_TOKEN</string>',
            '    <int name="poll_interval_sec" value="30" />',
            '    <int name="default_task_code" value="1007" />',
        ]
        remote_body = "\n".join(remote_lines) + "\n"
        (tmp_path / "remote_control.xml").write_text(
            "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n"
            + remote_body
            + "</map>\n",
            encoding="utf-8",
        )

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


if __name__ == "__main__":
    main()
