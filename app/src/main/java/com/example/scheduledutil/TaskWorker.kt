package com.example.scheduledutil


import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.example.scheduledutil.task.FeishuTask

class TaskWorker(
    context: Context,
    params: WorkerParameters
) : Worker(context, params) {

    override fun doWork(): Result {
        val requestCode = inputData.getInt("requestCode", -1)
        if (requestCode < 0) return Result.failure()

        val steps = ActionStepStore.loadForTask(applicationContext, requestCode)
        FeishuTask.start(applicationContext, steps)

        return Result.success()
    }
}