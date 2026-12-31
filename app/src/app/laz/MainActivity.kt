package app.laz

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import app.laz.data.Repo
import app.laz.data.Server
import app.laz.data.Updates
import app.laz.ui.App
import app.laz.ui.isTv
import app.laz.ui.theme.IconTheme
import app.laz.ui.theme.isDark
import app.laz.vpn.Engine
import app.laz.vpn.Phase
import app.laz.vpn.SyncJob
import com.journeyapps.barcodescanner.CaptureActivity
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.launch

class ScanActivity : CaptureActivity()

class MainActivity : ComponentActivity() {
    private val vpn = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == RESULT_OK) Engine.start(this) else Repo.say("Без разрешения Android не даст включить VPN") }
    private val notify = registerForActivityResult(ActivityResultContracts.RequestPermission()) { go() }
    private val camera = registerForActivityResult(ScanContract()) { r -> r.contents?.let { Repo.import(it) } }

    override fun onCreate(b: Bundle?) {
        installSplashScreen()
        super.onCreate(b)
        Repo.init(this)
        SyncJob.plan(this)
        setContent {
            val d by Repo.data.collectAsState(); val dark = isDark(d.settings)
            LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT; val st = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)
                enableEdgeToEdge(st, st); if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
            }
            LaunchedEffect(d.settings.theme) { runCatching { IconTheme.apply(this@MainActivity, d.settings.theme) } }
            App(::toggle, ::paste, ::scan, ::choose)
        }
        if (b == null) {
            handle(intent)
            lifecycleScope.launch {
                Repo.coreReady.await()
                (if (Repo.data.value.settings.subOnOpen) Repo.data.value.groups.filter { it.url.isNotEmpty() } else Repo.due()).forEach { Repo.updateSub(it.id, quiet = true) }
            }
            lifecycleScope.launch { Repo.coreReady.await(); runCatching { Updates.check() } }
        }
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); handle(i) }
    override fun onResume() { super.onResume(); Repo.scope.launch { if (Repo.coreReady.await()) Repo.refreshHome() } }

    private fun handle(i: Intent?) {
        when (i?.action) {
            "app.laz.TOGGLE" -> toggle()
            Intent.ACTION_VIEW -> i.dataString?.let { Repo.import(it) }
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)?.let { Repo.import(it) }
        }
    }

    private fun toggle() {
        if (Engine.state.value.phase == Phase.Paused) return Engine.resume(this)
        if (Engine.active) return Engine.stop(this)
        if (Repo.data.value.servers.isEmpty()) return Repo.say("Сначала добавьте сервер или подписку")
        if (Build.VERSION.SDK_INT >= 33 && !isTv(this) && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && shouldAsk()) notify.launch(Manifest.permission.POST_NOTIFICATIONS) else go()
    }
    private fun shouldAsk(): Boolean { val p = getSharedPreferences("ask", MODE_PRIVATE); if (p.getBoolean("n", false)) return false; p.edit().putBoolean("n", true).apply(); return true }
    private fun go() {
        val i = Engine.permission(this)
        if (i != null) runCatching { vpn.launch(i) }.onFailure {
            Repo.say(if (isTv(this)) "Android TV не открыл подтверждение VPN — проверьте системные настройки" else "На этом устройстве нет системного окна VPN")
        } else runCatching { Engine.start(this) }.onFailure {
            Repo.say(if (isTv(this)) "Android TV не разрешил запуск VPN" else "Не удалось запустить VPN")
        }
        Unit
    }

    private fun choose(s: Server, connect: Boolean) {
        val same = Repo.data.value.current?.id == s.id
        Repo.select(s.id)
        if (Engine.active) { if (!same || connect) Engine.swap(this) } else if (connect) toggle()
    }

    private fun paste() {
        val t = getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (t.isBlank() && isTv(this)) {
            Repo.say("В буфере нет ссылки — выберите «Добавить вручную»")
            return
        }
        Repo.import(t)
    }
    private fun scan() {
        if (isTv(this)) {
            Repo.say("QR-сканирование недоступно на Android TV — введите ссылку вручную")
            return
        }
        runCatching { camera.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("Наведите на QR-код").setBeepEnabled(false).setCaptureActivity(ScanActivity::class.java).setOrientationLocked(true)) }.onFailure { Repo.say("Камера недоступна") }
        Unit
    }
}
