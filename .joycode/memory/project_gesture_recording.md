---
name: 自由记忆手势的事件透传方案
description: '自由记忆手势录制时如何让触摸既被记录又真正作用到底层应用（借鉴 D:\LiveMate）'
type: project
---

自由记忆手势采用「捕获 → 穿透转发 → 恢复捕获」机制，实现于 AutoAccessibilityService。

**Why:** 全屏蒙层会吃掉所有触摸事件，导致录制期间无法真正操作应用。参考 D:\LiveMate（com.chj.livemate 的 GestureAccessibilityService）的做法解决。

**How to apply:** 捕获蒙层用 TYPE_ACCESSIBILITY_OVERLAY（须无障碍服务已连接，从 AccessibilityService 内 addView）。每笔手势抬起后：先记录，再给蒙层加 FLAG_NOT_TOUCHABLE 使其穿透，用 dispatchGesture 把该手势回放到底层应用真正触发操作，回放完成后延迟约 160ms 去掉 FLAG_NOT_TOUCHABLE 恢复捕获。控制条用独立 ACCESSIBILITY_OVERLAY 窗口并用 Rect 区域排除，避免其触摸被录制。若未来涉及录制/回放不要退回全屏拦截蒙层方案。