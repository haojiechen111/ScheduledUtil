package com.example.scheduledutil.task

import android.content.Context
import com.example.scheduledutil.ActionStep

object FeishuTask {

    fun start(context: Context, steps: List<ActionStep>, fromIndex: Int = 0) {
        ActionExecutor.start(context, steps, fromIndex)
    }
}
