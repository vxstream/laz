package app.laz.vpn

import android.content.Context
import android.content.Intent
import android.net.VpnService
import app.laz.data.Repo
import kotlinx.coroutines.flow.MutableStateFlow

enum class Phase { Off, Connecting, On, Reconnecting, Failed, Paused }

data class VpnState(val phase: Phase = Phase.Off, val since: Long = 0, val server: String = "", val note: String = "", val warn: Boolean = false)
data class Traffic(
    val up: Long = 0, val down: Long = 0, val upTotal: Long = 0, val downTotal: Long = 0,
    /** последние 60 секунд, байт/с */
    val upLine: List<Float> = List(60) { 0f }, val downLine: List<Float> = List(60) { 0f },
)

/** Состояние туннеля для UI, плитки и уведомления. */
object Engine {
    val state = MutableStateFlow(VpnState())
    val traffic = MutableStateFlow(Traffic())
    val exit = MutableStateFlow(Repo.Where())

    val isOn get() = state.value.phase == Phase.On || state.value.phase == Phase.Reconnecting
    val isBusy get() = state.value.phase == Phase.Connecting || state.value.phase == Phase.Reconnecting
    val active get() = state.value.phase != Phase.Off && state.value.phase != Phase.Failed

    /** null — разрешение уже есть, иначе системный диалог VPN. */
    fun permission(c: Context): Intent? = runCatching { VpnService.prepare(c) }.getOrNull()

    fun start(c: Context) = send(c, LazVpnService.START, true)
    fun stop(c: Context) = send(c, LazVpnService.STOP)
    /** Сменить сервер на лету: TUN остаётся, меняется только аутбаунд. */
    fun swap(c: Context) = send(c, LazVpnService.SWAP)
    /** Досрочно закончить паузу. */
    fun resume(c: Context) = send(c, LazVpnService.RESUME, true)

    private fun send(c: Context, a: String, fg: Boolean = false) {
        val i = Intent(c, LazVpnService::class.java).setAction(a)
        if (fg) c.startForegroundService(i) else if (active) runCatching { c.startService(i) }
    }
}
