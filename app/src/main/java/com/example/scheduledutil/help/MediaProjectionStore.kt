package com.example.scheduledutil.help

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Parcel
import android.util.Base64
import com.example.scheduledutil.RunLogger

/**
 * 尝试持久化 MediaProjection 授权结果。
 * 含 Binder 的授权 Intent 无法可靠落盘，保存失败不影响当次授权。
 */
object MediaProjectionStore {

    private const val TAG = "MediaProjectionStore"
    private const val PREFS = "media_projection_auth"
    private const val KEY_RESULT_CODE = "result_code"
    private const val KEY_INTENT_PARCEL = "result_intent_parcel"
    private const val KEY_GRANTED = "granted"

    fun save(context: Context, resultCode: Int, data: Intent) {
        if (resultCode != Activity.RESULT_OK) return
        val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_RESULT_CODE, resultCode)
            .putBoolean(KEY_GRANTED, true)
        try {
            val parcel = Parcel.obtain()
            try {
                data.writeToParcel(parcel, 0)
                val encoded = Base64.encodeToString(parcel.marshall(), Base64.NO_WRAP)
                editor.putString(KEY_INTENT_PARCEL, encoded)
            } finally {
                parcel.recycle()
            }
            editor.commit()
        } catch (e: RuntimeException) {
            editor.remove(KEY_INTENT_PARCEL).commit()
            RunLogger.warn(
                context,
                TAG,
                "授权已生效，但无法写入本地（进程被杀后需再授权一次）"
            )
        }
    }

    fun load(context: Context): Pair<Int, Intent>? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_GRANTED, false)) return null
        val code = prefs.getInt(KEY_RESULT_CODE, Activity.RESULT_CANCELED)
        if (code != Activity.RESULT_OK) return null
        val encoded = prefs.getString(KEY_INTENT_PARCEL, null) ?: return null
        return try {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            val parcel = Parcel.obtain()
            try {
                parcel.unmarshall(bytes, 0, bytes.size)
                parcel.setDataPosition(0)
                @Suppress("DEPRECATION")
                val intent = Intent.CREATOR.createFromParcel(parcel)
                code to intent
            } finally {
                parcel.recycle()
            }
        } catch (_: Exception) {
            null
        }
    }

    fun hasSaved(context: Context): Boolean = load(context) != null

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }
}
