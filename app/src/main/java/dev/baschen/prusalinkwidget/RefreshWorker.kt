package dev.baschen.prusalinkwidget

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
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
        private const val ACTIVE_INTERVAL_S = 5 * 60L

        /** Blocking. Stores the outcome and returns it. */
        fun refresh(context: Context): Store.Problem {
            val store = Store(context)
            if (!store.isConfigured) return Store.Problem.NONE
            val problem = try {
                if (!onLocalNetwork(context)) throw IOException("Not on a local network")
                val response = PrusaLinkClient(store.host, store.apiKey).fetch()
                PrinterStatus.parse(response.status, response.job) // reject answers we cannot read
                store.saveResponse(response, System.currentTimeMillis())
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

        /** The printer is never reachable over plain mobile data, so do not send the key there. */
        private fun onLocalNetwork(context: Context): Boolean {
            val manager = context.getSystemService(ConnectivityManager::class.java)
            val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
            return listOf(
                NetworkCapabilities.TRANSPORT_WIFI,
                NetworkCapabilities.TRANSPORT_ETHERNET,
                NetworkCapabilities.TRANSPORT_VPN,
            ).any(capabilities::hasTransport)
        }

        /** Android's shortest periodic interval is 15 minutes. */
        fun startPeriodic(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequest.Builder(RefreshWorker::class.java, 15, TimeUnit.MINUTES).build(),
            )
        }

        fun refreshNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                NOW,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequest.Builder(RefreshWorker::class.java).build(),
            )
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).run {
                cancelUniqueWork(PERIODIC)
                cancelUniqueWork(NOW)
                cancelUniqueWork(SOON)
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
                    .setInitialDelay(untilEnd.coerceIn(60, ACTIVE_INTERVAL_S), TimeUnit.SECONDS)
                    .build(),
            )
        }
    }
}
