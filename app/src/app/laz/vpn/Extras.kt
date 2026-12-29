package app.laz.vpn

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.laz.MainActivity
import app.laz.data.Countries
import app.laz.data.Repo
import kotlinx.coroutines.*

/** Плитка быстрых настроек. */
class LazTile : TileService() {
    private var job: Job? = null
    override fun onStartListening() {
        Repo.init(this)
        job?.cancel()
        job = CoroutineScope(Dispatchers.Main).launch { Engine.state.collect { paint(it) } }
    }
    override fun onStopListening() { job?.cancel() }
    override fun onClick() {
        if (Engine.active) return Engine.stop(this)
        if (Engine.permission(this) == null && Repo.data.value.servers.isNotEmpty()) Engine.start(this)
        else {
            val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
            else @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated") startActivityAndCollapse(i)
        }
    }
    private fun paint(s: VpnState) {
        val t = qsTile ?: return
        t.state = if (Engine.active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = "Лаз"
        if (Build.VERSION.SDK_INT >= 29) t.subtitle = when (s.phase) {
            Phase.On -> Repo.data.value.current?.let { Countries.stripFlag(it.name) } ?: "Включён"
            Phase.Connecting, Phase.Reconnecting -> "Подключаюсь"
            Phase.Failed -> "Ошибка"; Phase.Paused -> "Пауза"; Phase.Off -> "Выключен"
        }
        t.updateTile()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Repo.init(c); SyncJob.plan(c)
        if (i.action == Intent.ACTION_BOOT_COMPLETED && Repo.data.value.settings.boot && Repo.data.value.servers.isNotEmpty() && Engine.permission(c) == null) runCatching { Engine.start(c) }
    }
}

/** Раз в час: просроченные подписки, своя страна и страны серверов, которые ещё не определены. */
class SyncJob : JobService() {
    private var job: Job? = null
    override fun onStartJob(p: JobParameters): Boolean {
        Repo.init(this)
        job = Repo.scope.launch {
            runCatching {
                Repo.refreshHome(true)
                Repo.due().forEach { Repo.refreshSub(it.id, quiet = true) }
                val d = Repo.data.value
                if (d.settings.geo) d.servers.filter { Repo.pings.value[it.id]?.loc.isNullOrEmpty() }.take(60).map { it.id }.takeIf { it.isNotEmpty() }?.let { Repo.pingNow(it) }
            }
            jobFinished(p, false)
        }
        return true
    }
    override fun onStopJob(p: JobParameters): Boolean { job?.cancel(); return true }

    companion object {
        fun plan(c: Context) {
            val js = c.getSystemService(JobScheduler::class.java)
            if (js.getPendingJob(7) == null) runCatching { js.schedule(JobInfo.Builder(7, ComponentName(c, SyncJob::class.java)).setPeriodic(3_600_000L, 1_200_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build()) }
        }
    }
}
