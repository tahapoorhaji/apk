package com.nava.lifeos.voice

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.nova.lifeos.R
import com.nova.lifeos.voice.SherpaTtsModelManager
import com.nova.lifeos.voice.VoskModelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

data class ModelDownloadProgress(
    val modelId: String,
    val percent: Int,
    val status: String,
    val active: Boolean,
    val error: String? = null,
)

object ModelDownloadBus {
    private val _state = MutableStateFlow<Map<String, ModelDownloadProgress>>(emptyMap())
    val state: StateFlow<Map<String, ModelDownloadProgress>> = _state.asStateFlow()

    fun update(progress: ModelDownloadProgress) {
        _state.value = _state.value + (progress.modelId to progress)
    }

    fun clear(modelId: String) {
        _state.value = _state.value - modelId
    }
}

/**
 * WorkManager-driven background offline model downloader with throttled progress StateFlow
 * and monochrome ic_stat_nava foreground notification.
 */
class ModelDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    private val cancelled = AtomicBoolean(false)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val modelId = inputData.getString(KEY_MODEL_ID) ?: return@withContext Result.failure()
        val spec = VoiceCatalog.findById(modelId) ?: return@withContext Result.failure()

        ensureChannel(applicationContext)
        try {
            setForeground(createForegroundInfo(spec.titleFa, 0))
        } catch (_: Throwable) {}

        val ok = if (spec.kind == ModelKind.STT) {
            VoskModelManager.downloadAndInstallSync(
                applicationContext,
                spec.id,
                spec.primaryMirrors.toTypedArray(),
                spec.secondaryMirrors.toTypedArray(),
                cancelled,
                object : VoskModelManager.DownloadCallback {
                    override fun onProgress(percent: Int, downloadedBytes: Long, totalBytes: Long, status: String) {
                        if (isStopped) cancelled.set(true)
                        ModelDownloadBus.update(ModelDownloadProgress(spec.id, percent, status, active = true))
                        setForegroundAsync(createForegroundInfo(spec.titleFa, percent))
                    }

                    override fun onComplete(success: Boolean, message: String) {
                        ModelDownloadBus.update(
                            ModelDownloadProgress(
                                spec.id,
                                if (success) 100 else 0,
                                if (success) "ready" else "error",
                                active = false,
                                error = if (success) null else message,
                            )
                        )
                    }
                },
            )
        } else {
            SherpaTtsModelManager.downloadAndInstallSync(
                applicationContext,
                spec.id,
                spec.primaryMirrors.toTypedArray(),
                cancelled,
                object : SherpaTtsModelManager.DownloadCallback {
                    override fun onProgress(percent: Int, downloadedBytes: Long, totalBytes: Long, status: String) {
                        if (isStopped) cancelled.set(true)
                        ModelDownloadBus.update(ModelDownloadProgress(spec.id, percent, status, active = true))
                        setForegroundAsync(createForegroundInfo(spec.titleFa, percent))
                    }

                    override fun onComplete(success: Boolean, message: String) {
                        ModelDownloadBus.update(
                            ModelDownloadProgress(
                                spec.id,
                                if (success) 100 else 0,
                                if (success) "ready" else "error",
                                active = false,
                                error = if (success) null else message,
                            )
                        )
                    }
                },
            )
        }

        postDoneNotification(applicationContext, spec.titleFa, ok)
        if (ok) Result.success() else Result.failure()
    }

    private fun createForegroundInfo(title: String, percent: Int): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_nava)
            .setContentTitle(applicationContext.getString(R.string.notif_download_title))
            .setContentText("$title — $percent%")
            .setProgress(100, percent, percent <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIF_ID, notification)
        }
    }

    private fun postDoneNotification(ctx: Context, title: String, ok: Boolean) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_nava)
                .setContentTitle(ctx.getString(if (ok) R.string.notif_download_complete else R.string.notif_download_failed))
                .setContentText(title)
                .setAutoCancel(true)
                .build()
            nm.notify(NOTIF_ID + 1, notif)
        } catch (_: Throwable) {}
    }

    companion object {
        const val KEY_MODEL_ID = "model_id"
        private const val CHANNEL_ID = "nava_model_downloads"
        private const val NOTIF_ID = 4201

        fun enqueue(context: Context, modelId: String) {
            ModelDownloadBus.update(ModelDownloadProgress(modelId, 0, "queued", active = true))
            val req = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setInputData(workDataOf(KEY_MODEL_ID to modelId))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "nava_dl_$modelId",
                ExistingWorkPolicy.REPLACE,
                req,
            )
        }

        fun cancel(context: Context, modelId: String) {
            WorkManager.getInstance(context).cancelUniqueWork("nava_dl_$modelId")
            ModelDownloadBus.clear(modelId)
        }

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notif_channel_downloads),
                    NotificationManager.IMPORTANCE_LOW,
                )
                nm.createNotificationChannel(ch)
            }
        }
    }
}
