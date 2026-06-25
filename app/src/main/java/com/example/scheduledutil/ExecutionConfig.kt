package com.example.scheduledutil

object ExecutionConfig {

    /** 单步失败后最多重试次数（含首次） */
    const val STEP_MAX_RETRIES = 3

    /** 步骤重试间隔 */
    const val STEP_RETRY_DELAY_MS = 2500L

    /** 任务开始前等待无障碍连接的最长时间 */
    const val ACCESSIBILITY_WAIT_MS = 12_000L

    /** 轮询无障碍是否已连接 */
    const val ACCESSIBILITY_POLL_MS = 500L

    /** 解锁步骤失败后是否中止后续步骤 */
    const val ABORT_ON_UNLOCK_FAILURE = true

    /** 带点击后验证的步骤失败时是否中止（如打卡按钮仍在） */
    const val ABORT_ON_VERIFY_FAILURE = true

    /** 打卡类手势点击前，等待按钮文字出现的最长时间 */
    const val PUNCH_BUTTON_WAIT_MS = 12_000L

    /** 点击后默认验证等待 */
    const val CLICK_VERIFY_TIMEOUT_MS = 8_000L

    /** 解锁按键单次点击失败后的重试次数 */
    const val UNLOCK_KEY_RETRIES = 2

    /** 上滑解锁最大尝试次数 */
    const val UNLOCK_SWIPE_MAX_ATTEMPTS = 6

    /** 上滑解锁每次尝试后的等待 */
    const val UNLOCK_SWIPE_SETTLE_MS = 900L

    /** 亮屏后默认等待（荣耀等机型锁屏动画较慢） */
    const val UNLOCK_WAKE_WAIT_MS = 2_800L

    /** 等待锁屏界面出现「上滑解锁」等就绪信号的最长时间 */
    const val UNLOCK_KEYGUARD_READY_MS = 5_000L

    /** 收起锁屏通知后的等待 */
    const val UNLOCK_NOTIFICATION_COLLAPSE_MS = 450L

    /** 启动应用后，点击步骤至少等待多久（冷启动/开屏广告） */
    const val POST_LAUNCH_MIN_TIMEOUT_MS = 35_000L

    /** 启动应用后等待界面就绪的最长时间 */
    const val APP_READY_WAIT_MS = 25_000L
}
