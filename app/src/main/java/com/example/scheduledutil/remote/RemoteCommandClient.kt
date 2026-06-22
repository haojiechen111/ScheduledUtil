package com.example.scheduledutil.remote

import android.content.Context
import android.util.Log
import com.example.scheduledutil.ActionStepStore
import com.example.scheduledutil.RunLogger
import com.example.scheduledutil.TaskExecutionService
import com.example.scheduledutil.TaskStore
import com.example.scheduledutil.help.AccessibilityHelper
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object RemoteCommandClient {

    private const val TAG = "RemoteCommandClient"

    /** 超过此时长的远程指令视为过期，需与云端 maxAge 保持一致 */
    private const val MAX_COMMAND_AGE_MS = 2 * 60 * 60 * 1000L

    private val pollLock = Any()

    fun pollOnce(context: Context): PollResult = synchronized(pollLock) {
        pollOnceInternal(context)
    }

    private fun pollOnceInternal(context: Context): PollResult {
        val config = RemoteConfigStore.load(context)
        if (!config.enabled || !config.isConfigured()) {
            recordPoll(context, "未启用或未配置", 0, isError = false)
            return PollResult.Skipped
        }

        return try {
            val url = URL(config.pollUrl())
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/json")
            }

            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()
                ?.use { it.readText() }
                .orEmpty()

            if (code == 401) {
                val msg = "token 或设备 ID 与云端不一致（HTTP 401）"
                Log.w(TAG, "poll HTTP 401")
                recordPoll(context, msg, code, isError = true)
                return PollResult.Error(msg)
            }

            if (code !in 200..299) {
                Log.w(TAG, "poll HTTP $code: $body")
                val msg = "HTTP $code"
                recordPoll(context, msg, code, isError = true)
                return PollResult.Error(msg)
            }

            val json = JSONObject(body)
            if (!json.has("task") || json.isNull("task")) {
                val expired = json.optBoolean("expired", false)
                val msg = if (expired) {
                    "连接正常，指令已过期（请重新触发）"
                } else {
                    "连接正常，暂无待执行指令"
                }
                recordPoll(context, msg, code, isError = false)
                return PollResult.NoCommand
            }

            val taskCode = json.getInt("task")
            if (taskCode <= 0) {
                recordPoll(context, "连接正常，暂无待执行指令", code, isError = false)
                return PollResult.NoCommand
            }

            val triggeredAt = json.optLong("ts", 0L)
            if (triggeredAt > 0) {
                val ageMs = System.currentTimeMillis() - triggeredAt
                if (ageMs > MAX_COMMAND_AGE_MS) {
                    RunLogger.warn(
                        context,
                        TAG,
                        "忽略过期远程指令 #$taskCode（${ageMs / 60_000} 分钟前触发）"
                    )
                    recordPoll(context, "指令已过期（${ageMs / 60_000} 分钟前触发）", code, isError = false)
                    return PollResult.NoCommand
                }
            }

            val validationError = validateLocalTask(context, taskCode)
            if (validationError != null) {
                requeueCommand(context, taskCode, triggeredAt)
                RunLogger.warn(context, TAG, validationError)
                RemoteExecutionLogStore.append(
                    context,
                    RemoteExecutionEntry(
                        timestampMs = System.currentTimeMillis(),
                        taskCode = taskCode,
                        status = RemoteExecutionStatus.FAILED,
                        message = "$validationError（已放回云端队列）"
                    )
                )
                recordPoll(context, validationError, code, isError = true)
                return PollResult.Error(validationError)
            }

            return executeRemoteTask(context, taskCode, triggeredAt, code)
        } catch (e: Exception) {
            Log.w(TAG, "poll 失败", e)
            val msg = e.message ?: "网络异常"
            recordPoll(context, "失败: $msg", 0, isError = true)
            PollResult.Error(msg)
        }
    }

    private fun validateLocalTask(context: Context, taskCode: Int): String? {
        if (!TaskStore.exists(context, taskCode)) {
            return "收到指令 #$taskCode，但本地无此任务"
        }
        if (!ActionStepStore.hasTask(context, taskCode)) {
            return "收到指令 #$taskCode，但本地无执行步骤"
        }
        return null
    }

    private fun requeueCommand(context: Context, taskCode: Int, triggeredAt: Long) {
        val url = RemoteConfigStore.load(context).requeueUrl(taskCode, triggeredAt) ?: return
        try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
            }
            conn.responseCode
            conn.disconnect()
        } catch (e: Exception) {
            Log.w(TAG, "requeue 失败", e)
        }
    }

    /** 检查云端健康状态与存储模式 */
    fun checkHealth(context: Context): HealthResult {
        val url = RemoteConfigStore.load(context).healthUrl() ?: return HealthResult.NotConfigured
        return try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
            }
            val code = conn.responseCode
            val body = conn.inputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) return HealthResult.Error("HTTP $code")
            val json = JSONObject(body)
            HealthResult.Ok(
                storage = json.optString("storage", "unknown"),
                warning = json.optString("warning", "").takeIf { it.isNotBlank() },
            )
        } catch (e: Exception) {
            HealthResult.Error(e.message ?: "网络异常")
        }
    }

    /** 查看云端是否有待执行指令（不取出，用于 iPhone 触发后排查） */
    fun peekPending(context: Context): PeekResult {
        val config = RemoteConfigStore.load(context)
        if (!config.isConfigured()) return PeekResult.NotConfigured
        val url = config.peekUrl() ?: return PeekResult.NotConfigured
        return try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code == 401) return PeekResult.Error("token 或设备 ID 不正确（401）")
            if (code !in 200..299) return PeekResult.Error("HTTP $code")
            val json = JSONObject(body)
            if (json.optBoolean("pending", false)) {
                PeekResult.Pending(
                    taskCode = json.getInt("task"),
                    storage = json.optString("storage", "unknown"),
                )
            } else {
                PeekResult.Empty(
                    expired = json.optBoolean("expired", false),
                    storage = json.optString("storage", "unknown"),
                )
            }
        } catch (e: Exception) {
            PeekResult.Error(e.message ?: "网络异常")
        }
    }

    /**
     * 完整链路测试：优先用 /selftest（同实例），失败再 trigger + 重试 poll。
     * 测通后会真正启动任务执行。
     */
    suspend fun testFullChain(context: Context, taskCode: Int): FullChainResult {
        if (taskCode <= 0) return FullChainResult.Error("请先选择任务编号")
        val config = RemoteConfigStore.load(context)
        if (!config.isConfigured()) return FullChainResult.Error("请先配置云端地址与 token")

        val validationError = validateLocalTask(context, taskCode)
        if (validationError != null) return FullChainResult.Error(validationError)

        val selftestUrl = config.selftestUrl(taskCode)
        if (selftestUrl != null) {
            val selftest = httpGetJson(selftestUrl)
            if (selftest.code in 200..299) {
                val json = selftest.body
                if (json.optBoolean("ok", false)) {
                    val ts = json.optLong("ts", System.currentTimeMillis())
                    synchronized(pollLock) {
                        when (val result = executeRemoteTask(context, taskCode, ts, selftest.code)) {
                            is PollResult.Executed -> return FullChainResult.Executed(taskCode)
                            is PollResult.Error -> return FullChainResult.Error(result.message)
                            else -> Unit
                        }
                    }
                }
            }
        }

        when (val trigger = triggerOnce(context, taskCode)) {
            is TriggerResult.Error -> return FullChainResult.Error(trigger.message)
            is TriggerResult.Ok -> Unit
        }

        repeat(8) { attempt ->
            if (attempt > 0) delay(400L)
            synchronized(pollLock) {
                when (val poll = pollOnceInternal(context)) {
                    is PollResult.Executed -> return FullChainResult.Executed(taskCode)
                    is PollResult.Error -> return FullChainResult.Error(poll.message)
                    is PollResult.NoCommand -> Unit
                    PollResult.Skipped -> return FullChainResult.Error("远程监听未启用")
                }
            }
        }

        val health = checkHealth(context)
        val storageHint = if (health is HealthResult.Ok && health.storage == "memory") {
            "云端为 memory 模式且未设最大独占配额，iPhone 触发后指令会丢失。请到腾讯云「并发配额」把最大独占配额设为函数内存值（如 128）。"
        } else {
            "请确认 iPhone 快捷指令的 device= 与下方设备 ID 完全一致。"
        }
        return FullChainResult.Error("已触发但 8 次轮询均未取到指令。$storageHint")
    }

    private fun executeRemoteTask(
        context: Context,
        taskCode: Int,
        triggeredAt: Long,
        httpCode: Int,
    ): PollResult {
        if (!AccessibilityHelper.isConnected()) {
            RunLogger.warn(context, TAG, "收到远程指令但无障碍未连接，将尝试执行")
        }

        RunLogger.info(
            context,
            TAG,
            "收到远程指令，执行任务 #$taskCode" +
                if (triggeredAt > 0) "（${(System.currentTimeMillis() - triggeredAt) / 1000}s 前触发）" else ""
        )
        RemoteExecutionLogStore.append(
            context,
            RemoteExecutionEntry(
                timestampMs = System.currentTimeMillis(),
                taskCode = taskCode,
                status = RemoteExecutionStatus.RECEIVED,
                message = "已收到远程指令，开始执行"
            )
        )

        if (!TaskExecutionService.tryStart(
                context.applicationContext,
                taskCode,
                TaskExecutionService.SOURCE_REMOTE
            )
        ) {
            requeueCommand(context, taskCode, triggeredAt)
            val msg = "已有任务在执行，指令已放回云端"
            RemoteExecutionLogStore.append(
                context,
                RemoteExecutionEntry(
                    timestampMs = System.currentTimeMillis(),
                    taskCode = taskCode,
                    status = RemoteExecutionStatus.FAILED,
                    message = msg
                )
            )
            recordPoll(context, msg, httpCode, isError = true)
            return PollResult.Error(msg)
        }

        recordPoll(context, "已执行任务 #$taskCode", httpCode, isError = false)
        return PollResult.Executed(taskCode)
    }

    private data class HttpJson(val code: Int, val body: JSONObject)

    private fun httpGetJson(url: String): HttpJson {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 12_000
            setRequestProperty("Accept", "application/json")
        }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        val body = try {
            JSONObject(text)
        } catch (_: Exception) {
            JSONObject()
        }
        return HttpJson(code, body)
    }

    /** 从手机侧向云端写入一条测试指令（用于「测试完整链路」） */
    fun triggerOnce(context: Context, taskCode: Int): TriggerResult {
        val config = RemoteConfigStore.load(context)
        if (!config.isConfigured() || taskCode <= 0) {
            return TriggerResult.Error("未配置云端或任务编号无效")
        }

        return try {
            val url = URL(config.triggerUrl(taskCode)!!)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/json")
            }

            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()
                ?.use { it.readText() }
                .orEmpty()

            if (code == 401) {
                return TriggerResult.Error("触发失败：token 或设备 ID 不正确（401）")
            }
            if (code !in 200..299) {
                return TriggerResult.Error("触发失败：HTTP $code")
            }

            val json = JSONObject(body)
            if (!json.optBoolean("ok", false)) {
                return TriggerResult.Error("触发失败：$body")
            }
            TriggerResult.Ok(taskCode)
        } catch (e: Exception) {
            TriggerResult.Error(e.message ?: "触发网络异常")
        }
    }

    private fun recordPoll(context: Context, summary: String, httpCode: Int, isError: Boolean) {
        RemotePollDiagnosticsStore.record(context, summary, httpCode, isError)
    }

    sealed class PollResult {
        data object Skipped : PollResult()
        data object NoCommand : PollResult()
        data class Executed(val taskCode: Int) : PollResult()
        data class Error(val message: String) : PollResult()
    }

    sealed class TriggerResult {
        data class Ok(val taskCode: Int) : TriggerResult()
        data class Error(val message: String) : TriggerResult()
    }

    sealed class HealthResult {
        data object NotConfigured : HealthResult()
        data class Ok(val storage: String, val warning: String?) : HealthResult()
        data class Error(val message: String) : HealthResult()
    }

    sealed class PeekResult {
        data object NotConfigured : PeekResult()
        data class Pending(val taskCode: Int, val storage: String) : PeekResult()
        data class Empty(val expired: Boolean, val storage: String) : PeekResult()
        data class Error(val message: String) : PeekResult()
    }

    sealed class FullChainResult {
        data class Executed(val taskCode: Int) : FullChainResult()
        data class Error(val message: String) : FullChainResult()
    }
}
