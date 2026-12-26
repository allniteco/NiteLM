package com.allniteco.nitelm.distribution

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.allniteco.nitelm.MainActivity
import com.allniteco.nitelm.core.ModelRepository
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class DownloadPhase { Idle, Queued, Downloading, Verifying, Paused, Completed, Failed, Discarding }

internal data class ModelDownload(
    val phase: DownloadPhase = DownloadPhase.Idle,
    val bytes: Long = 0,
    val bytesPerSecond: Long = 0,
    val message: String? = null,
)

internal class ModelDownloads(private val context: Context) {
    private val work = WorkManager.getInstance(context)

    fun observe(artifact: ModelArtifact) = work.getWorkInfosForUniqueWorkFlow(key(artifact)).map { history ->
        val workInfo = history.firstOrNull { !it.state.isFinished } ?: history.singleOrNull()
        val remaining = withContext(Dispatchers.IO) { part(context, artifact).length() }
        if (workInfo == null) return@map ModelDownload(if (remaining > 0) DownloadPhase.Paused else DownloadPhase.Idle, remaining)
        val isDiscard = DISCARD in workInfo.tags
        val progress = workInfo.progress
        val state = when (workInfo.state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> if (isDiscard) DownloadPhase.Discarding else DownloadPhase.Queued
            WorkInfo.State.RUNNING -> when {
                isDiscard -> DownloadPhase.Discarding
                progress.getBoolean(VERIFYING, false) -> DownloadPhase.Verifying
                else -> DownloadPhase.Downloading
            }
            WorkInfo.State.SUCCEEDED -> if (isDiscard) DownloadPhase.Idle else DownloadPhase.Completed
            WorkInfo.State.FAILED -> DownloadPhase.Failed
            WorkInfo.State.CANCELLED -> DownloadPhase.Paused
        }
        val bytes = when (state) {
            DownloadPhase.Completed -> artifact.bytes
            DownloadPhase.Downloading -> progress.getLong(BYTES, remaining)
            else -> remaining
        }
        ModelDownload(state, bytes,
            progress.getLong(SPEED, 0), workInfo.outputData.getString(MESSAGE))
    }

    /** Changes each time any model finishes downloading. */
    fun finished() = work.getWorkInfosByTagFlow(ModelDownloadWorker::class.java.name)
        .map { all -> all.filter { it.state == WorkInfo.State.SUCCEEDED && DISCARD !in it.tags }.mapTo(mutableSetOf()) { it.id } }
        .distinctUntilChanged()

    fun start(artifact: ModelArtifact) {
        if (!artifact.available || !Build.SUPPORTED_ABIS.contains("arm64-v8a")) return
        work.enqueueUniqueWork(key(artifact), ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setInputData(workDataOf(HASH to artifact.sha256, ARTIFACT to artifact.toJson()))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build())
    }

    fun pause(artifact: ModelArtifact) { work.cancelUniqueWork(key(artifact)) }

    fun discard(artifact: ModelArtifact) {
        work.enqueueUniqueWork(key(artifact), ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .addTag(DISCARD)
                .setInputData(workDataOf(HASH to artifact.sha256, ARTIFACT to artifact.toJson(), DISCARD to true))
                .build())
    }

    companion object {
        private fun key(artifact: ModelArtifact) = "model-download-${artifact.sha256}"
        internal fun part(context: Context, artifact: ModelArtifact) =
            File(File(context.filesDir, "model-downloads"), "${artifact.sha256}.part")
    }
}

class ModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val hash = inputData.getString(HASH)
        val artifact = (ModelCatalog.artifacts.firstOrNull { it.sha256 == hash }
            ?: inputData.getString(ARTIFACT)?.let(ModelArtifact::fromJson)?.takeIf { it.sha256 == hash })?.takeIf { it.available }
            ?: return@withContext Result.failure()
        transfers.withLock {
            val part = ModelDownloads.part(applicationContext, artifact)
            val retry = applicationContext.getSharedPreferences("model_download_retry", Context.MODE_PRIVATE)
            val repository = ModelRepository(applicationContext)
            val coroutine = coroutineContext
            fun check() = coroutine.ensureActive()
            try {
                if (inputData.getBoolean(DISCARD, false)) {
                    HuggingFaceTransfer.discard(part)
                    return@withLock Result.success()
                }
                if (retry.getLong(artifact.sha256, 0) > System.currentTimeMillis()) return@withLock Result.retry()
                if (!Build.SUPPORTED_ABIS.contains("arm64-v8a"))
                    throw DownloadRejected("This download requires a 64-bit ARM device")
                val directory = requireNotNull(part.parentFile)
                if (!directory.isDirectory && !directory.mkdirs())
                    throw DownloadRejected("Could not create download storage")
                setForeground(foreground(artifact, part.length(), false))
                if (repository.hasVerifiedArtifact(artifact, ::check)) {
                    HuggingFaceTransfer.discard(part)
                    return@withLock Result.success()
                }
                var lastTime = SystemClock.elapsedRealtime()
                var lastBytes = part.length()
                HuggingFaceTransfer().download(artifact, part, ::check) { bytes ->
                    val time = SystemClock.elapsedRealtime()
                    if (time - lastTime >= 1_000) {
                        val speed = (bytes - lastBytes).coerceAtLeast(0) * 1000 / (time - lastTime)
                        setProgressAsync(workDataOf(SPEED to speed, BYTES to bytes))
                        setForegroundAsync(foreground(artifact, bytes, false))
                        lastTime = time
                        lastBytes = bytes
                    }
                }
                setProgress(workDataOf(VERIFYING to true))
                setForeground(foreground(artifact, artifact.bytes, true))
                try {
                    repository.installVerified(part, artifact, ::check)
                } catch (error: DownloadRejected) {
                    HuggingFaceTransfer.discard(part)
                    throw error
                }
                HuggingFaceTransfer.discard(part)
                retry.edit { remove(artifact.sha256) }
                Result.success()
            } catch (error: CancellationException) {
                throw error
            } catch (error: DownloadRejected) {
                Result.failure(workDataOf(MESSAGE to error.message))
            } catch (error: RetryDownload) {
                if (error.retryAt > System.currentTimeMillis()) {
                    // Persist the server's cooldown before WorkManager retries, even after process death.
                    retry.edit(commit = true) { putLong(artifact.sha256, error.retryAt) }
                }
                retryResult()
            } catch (_: IOException) {
                retryResult()
            } catch (_: IllegalStateException) {
                retryResult()
            }
        }
    }

    private fun retryResult() = if (runAttemptCount < 7) Result.retry()
        else Result.failure(workDataOf(MESSAGE to "Transfer interrupted. Resume to try again."))

    private fun foreground(artifact: ModelArtifact, bytes: Long, verifying: Boolean): ForegroundInfo {
        val context = applicationContext
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Model downloads", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(com.allniteco.nitelm.R.drawable.ic_stat_nitelm)
            .setContentTitle(artifact.label)
            .setContentText(if (verifying) "Verifying downloaded model" else "Downloading model")
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, (100L * bytes / artifact.bytes).toInt().coerceIn(0, 100), verifying)
            .setContentIntent(open)
            .addAction(0, "Pause", WorkManager.getInstance(context).createCancelPendingIntent(id))
            .build()
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        return ForegroundInfo(NOTIFICATION_ID, notification, type)
    }

    private companion object {
        const val CHANNEL = "model_downloads"
        const val NOTIFICATION_ID = 1492
        val transfers = Mutex()
    }
}

private const val HASH = "artifact_hash"
private const val ARTIFACT = "artifact"
private const val DISCARD = "discard"
private const val SPEED = "bytes_per_second"
private const val BYTES = "downloaded_bytes"
private const val VERIFYING = "verifying"
private const val MESSAGE = "message"
