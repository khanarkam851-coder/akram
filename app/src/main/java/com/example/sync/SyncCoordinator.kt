package com.example.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.local.AppPreferencesStore
import com.example.data.local.InspectionRepository
import com.example.data.local.SyncTaskType
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

class SyncCoordinator(
  private val context: Context,
  private val repository: InspectionRepository,
  private val preferencesStore: AppPreferencesStore,
) {
  companion object {
    private const val UNIQUE_SYNC_WORK = "snagpro_cloud_sync_queue"
  }

  val isOnlineFlow: Flow<Boolean> =
    callbackFlow {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        fun checkNow(): Boolean {
          val active = cm.activeNetwork ?: return false
          val caps = cm.getNetworkCapabilities(active) ?: return false
          return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }

        trySend(checkNow())

        val callback =
          object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
              trySend(true)
            }

            override fun onLost(network: Network) {
              trySend(checkNow())
            }

            override fun onCapabilitiesChanged(
              network: Network,
              networkCapabilities: NetworkCapabilities,
            ) {
              trySend(networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
            }
          }

        val req =
          NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { cm.registerNetworkCallback(req, callback) }
        awaitClose { runCatching { cm.unregisterNetworkCallback(callback) } }
      }
      .distinctUntilChanged()

  suspend fun enqueuePdfUpload(reportId: String) {
    repository.enqueueSyncTask(reportId = reportId, taskType = SyncTaskType.UPLOAD_PDF)
    scheduleWorker()
  }

  suspend fun enqueueFullBackup(triggerReportId: String = "global_backup") {
    repository.enqueueSyncTask(reportId = triggerReportId, taskType = SyncTaskType.FULL_BACKUP)
    scheduleWorker()
  }

  suspend fun retryAllPending() {
    val actionable = repository.getActionableSyncTasks()
    if (actionable.isEmpty()) return
    actionable.forEach { t ->
      repository.enqueueSyncTask(t.reportId, t.taskType)
    }
    scheduleWorker()
  }

  private suspend fun scheduleWorker() {
    val settings = preferencesStore.getCurrentSettings()
    val netType =
      if (settings.wifiOnlySync) NetworkType.UNMETERED else NetworkType.CONNECTED
    val constraints = Constraints.Builder().setRequiredNetworkType(netType).build()
    val request =
      OneTimeWorkRequestBuilder<CloudSyncWorker>()
        .setConstraints(constraints)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
        .build()

    WorkManager.getInstance(context)
      .enqueueUniqueWork(UNIQUE_SYNC_WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
  }
}
