package com.example.scheduledutil.feishu

import org.json.JSONObject

object FeishuApiClient {

    private const val BASE = "https://open.feishu.cn/open-apis"

    private var cachedToken: String? = null
    private var tokenExpireAtMs: Long = 0L

    data class ChatInfo(val chatId: String, val name: String)

    data class FeishuMessage(
        val messageId: String,
        val createTimeMs: Long,
        val text: String,
        val fromUser: Boolean,
    )

    class FeishuApiException(message: String) : Exception(message)

    fun getTenantAccessToken(appId: String, appSecret: String): String {
        if (!cachedToken.isNullOrBlank() && System.currentTimeMillis() < tokenExpireAtMs - 60_000) {
            return cachedToken!!
        }

        val body = JSONObject().apply {
            put("app_id", appId)
            put("app_secret", appSecret)
        }
        val resp = FeishuHttp.postJson("$BASE/auth/v3/tenant_access_token/internal", body)
        val json = JSONObject(resp.body)
        if (json.optInt("code", -1) != 0) {
            throw FeishuApiException(json.optString("msg", "获取 token 失败"))
        }
        val token = json.getString("tenant_access_token")
        val expireSec = json.optInt("expire", 7200)
        cachedToken = token
        tokenExpireAtMs = System.currentTimeMillis() + expireSec * 1000L
        return token
    }

    fun listChats(token: String): List<ChatInfo> {
        val url = "$BASE/im/v1/chats?page_size=50"
        val resp = FeishuHttp.get(url, token)
        val json = JSONObject(resp.body)
        if (json.optInt("code", -1) != 0) {
            throw FeishuApiException(json.optString("msg", "获取群列表失败"))
        }
        val items = json.optJSONObject("data")?.optJSONArray("items") ?: return emptyList()
        return buildList {
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                add(
                    ChatInfo(
                        chatId = item.optString("chat_id"),
                        name = item.optString("name", "未命名群")
                    )
                )
            }
        }
    }

    fun listRecentMessages(token: String, chatId: String): List<FeishuMessage> {
        val url = "$BASE/im/v1/messages?" +
            "container_id_type=chat&container_id=$chatId&page_size=20&sort_type=ByCreateTimeDesc"
        val resp = FeishuHttp.get(url, token)
        val json = JSONObject(resp.body)
        if (json.optInt("code", -1) != 0) {
            throw FeishuApiException(json.optString("msg", "读取消息失败"))
        }
        val items = json.optJSONObject("data")?.optJSONArray("items") ?: return emptyList()
        return buildList {
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                val sender = item.optJSONObject("sender")
                val senderType = sender?.optString("sender_type").orEmpty()
                val text = parseMessageText(item)
                add(
                    FeishuMessage(
                        messageId = item.optString("message_id"),
                        createTimeMs = item.optString("create_time").toLongOrNull() ?: 0L,
                        text = text,
                        fromUser = senderType == "user",
                    )
                )
            }
        }
    }

    private fun parseMessageText(item: JSONObject): String {
        if (item.optString("msg_type") != "text") return ""
        val contentRaw = item.optJSONObject("body")?.optString("content").orEmpty()
        if (contentRaw.isBlank()) return ""
        return try {
            JSONObject(contentRaw).optString("text", contentRaw)
        } catch (_: Exception) {
            contentRaw
        }
    }
}
