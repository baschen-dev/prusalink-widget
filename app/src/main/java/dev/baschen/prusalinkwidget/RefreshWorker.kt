package dev.baschen.prusalinkwidget

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONException
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Reads the printer once, redraws the widgets, and plans the next read. */
class RefreshWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    override fun doWork(): Result {
        refresh(applicationContext)
        PrinterWidget.redraw(applicationContext)
        // Last step: when this run is itself the "soon" work, replacing it cancels it.
        scheduleNext(applicationContext)
        return Result.success()
    }

    companion object {
        private const val PERIODIC = "periodic"
        private const val NOW = "now"
        private const val SOON = "soon"
        private const val REDRAW = "redraw"
        private const val ACTIVE_INTERVAL_S = 5 * 60L

        private val LOCAL_TRANSPORTS = listOf(
            NetworkCapabilities.TRANSPORT_WIFI,
            NetworkCapabilities.TRANSPORT_ETHERNET,
            NetworkCapabilities.TRANSPORT_VPN,
        )

        /**
         * Android 15 and later block the network for background work that does not declare it needs one,
         * so every scheduled read must carry this.
         */
        private val needsLocalNetwork: Constraints
            get() = Constraints.Builder().setRequiredNetworkRequest(
                NetworkRequest.Builder()
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .apply { LOCAL_TRANSPORTS.forEach(::addTransportType) }
                    .build(),
                NetworkType.CONNECTED,
            ).build()

        /** Blocking. Stores the outcome and returns it. */
        fun refresh(context: Context): Store.Problem {
            val store = Store(context)
            if (!store.isConfigured) return Store.Problem.NONE
            val problem = try {
                if (!onLocalNetwork(context)) throw IOException("Not on a local network")
                val client = PrusaLinkClient(store.host, store.apiKey)
                val response = client.fetch()
                val status = PrinterStatus.parse(response.status, response.job) // reject answers we cannot read
                store.saveResponse(response, System.currentTimeMillis())
                readFilament(store, client, status)
                return Store.Problem.NONE
            } catch (_: PrusaLinkClient.BadKeyException) {
                Store.Problem.BAD_KEY
            } catch (_: IOException) {
                Store.Problem.OFFLINE
            } catch (_: JSONException) {
                Store.Problem.OFFLINE
            }
            store.saveProblem(problem)
            return problem
        }

        /** Once per job. A failure only leaves the filament out and is tried again next time. */
        private fun readFilament(store: Store, client: PrusaLinkClient, status: PrinterStatus) {
            val jobKey = status.jobKey ?: return
            val path = status.downloadPath ?: return
            if (store.isFilamentKnown(jobKey)) return
            try {
                store.saveFilament(jobKey, client.fetchFilament(path))
            } catch (_: IOException) {
                // Status is already saved.
            }
        }

        /** The printer is never reachable over plain mobile data, so do not send the key there. */
        private fun onLocalNetwork(context: Context): Boolean {
            val manager = context.getSystemService(ConnectivityManager::class.java)
            val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
            return LOCAL_TRANSPORTS.any(capabilities::hasTransport)
        }

        /** Unlike the active network, this list is also filled while Android blocks the app's own access. */
        @Suppress("DEPRECATION")
        private fun localNetworkExists(context: Context): Boolean {
            val manager = context.getSystemService(ConnectivityManager::class.java)
            return manager.allNetworks.mapNotNull(manager::getNetworkCapabilities)
                .any { LOCAL_TRANSPORTS.any(it::hasTransport) }
        }

        /** Android's shortest periodic interval is 15 minutes. */
        fun startPeriodic(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequest.Builder(RefreshWorker::class.java, 15, TimeUnit.MINUTES)
                    .setConstraints(needsLocalNetwork).build(),
            )
            // Runs without a network, so the widget can say that its data is old.
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                REDRAW,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequest.Builder(RedrawWorker::class.java, 15, TimeUnit.MINUTES).build(),
            )
        }

        fun refreshNow(context: Context) {
            if (!localNetworkExists(context)) {
                // The work would wait for a network, and the widget with it.
                Store(context).saveProblem(Store.Problem.OFFLINE)
                PrinterWidget.redraw(context)
                return
            }
            WorkManager.getInstance(context).enqueueUniqueWork(
                NOW,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequest.Builder(RefreshWorker::class.java).setConstraints(needsLocalNetwork).build(),
            )
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).run {
                cancelUniqueWork(PERIODIC)
                cancelUniqueWork(NOW)
                cancelUniqueWork(SOON)
                cancelUniqueWork(REDRAW)
            }
        }

        /** While a print runs, read again in 5 minutes, or just after the expected end. */
        private fun scheduleNext(context: Context) {
            val store = Store(context)
            val status = store.status ?: return
            if (store.problem != Store.Problem.NONE || !status.isActive) return
            if (!PrinterWidget.isPlaced(context)) return
            val untilEnd = status.remainingSeconds?.plus(30) ?: ACTIVE_INTERVAL_S
            WorkManager.getInstance(context).enqueueUniqueWork(
                SOON,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequest.Builder(RefreshWorker::class.java)
                    .setConstraints(needsLocalNetwork)
                    .setInitialDelay(untilEnd.coerceIn(60, ACTIVE_INTERVAL_S), TimeUnit.SECONDS)
                    .build(),
            )
        }
    }
}

class RedrawWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        PrinterWidget.redraw(applicationContext)
        return Result.success()
    }
}
