import android.graphics.Bitmap
import android.content.res.Configuration
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import app.laz.data.*
import app.laz.ui.App
import app.laz.ui.LocalTvOverride
import app.laz.ui.isTv
import app.laz.ui.settings.Page
import app.laz.vpn.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config as RC
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Рендер экранов без телефона: Robolectric + нативная графика. SHOTS=имена через запятую. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RC(sdk = [35], qualifiers = "ru-w411dp-h891dp-xhdpi")
class Shots {
    private val out = File("/var/tmp/w/rob/out").apply { mkdirs() }
    private fun sv(n: String, p: String, t: String, s: String, d: String = "", g: String = "g", star: Boolean = false) = Server(sid(g, n), g, n, p, "example.net", 443, t, s, "{\"protocol\":\"vless\",\"settings\":{}}", "vless://x@example.net:443#$n", d, Countries.detect(n), starred = star)
    private val list = listOf(
        sv("🇳🇱 Амстердам 🚀✨", "vless", "tcp", "reality", "Для видео и игр", star = true), sv("🇩🇪 Франкфурт", "vless", "tcp", "reality"), sv("🇫🇮 Хельсинки", "hysteria2", "hop", "obfs", "Быстрый на мобильном"),
        sv("🇸🇪 Стокгольм", "vless", "xhttp", "reality"), sv("🇹🇷 Стамбул", "trojan", "ws", "tls"), sv("🇺🇸 Нью-Йорк", "hysteria2", "quic", "tls"), sv("🇯🇵 Токио", "vless", "grpc", "reality"), sv("🇰🇿 Алматы", "shadowsocks", "tcp", "2022"),
        sv("Мой сервер", "vless", "tcp", "none", g = LOCAL), sv("🇫🇮 Hetzner Hysteria", "hysteria2", "quic", "tls", g = LOCAL))
    private val data = AppData(
        groups = listOf(Group(LOCAL, "Мои серверы", autoUpdate = false), Group("g", "Суперсеть", "https://s.net/x", upload = 3_100_000_000, download = 43_100_000_000, total = 214_748_364_800, expire = System.currentTimeMillis() / 1000 + 53 * 86400, support = "https://t.me/x", web = "https://s.net", announce = "Добавили сервер в Стокгольме", updatedAt = System.currentTimeMillis() - 7_200_000, featured = true, brand = "#FF6B35")),
        servers = list, selected = list[0].id, home = "RU", hwid = "x", settings = Settings())
    private val pings = list.mapIndexed { i, s -> s.id to when (i) { 6 -> Ping(Ping.TEST); 7 -> Ping(Ping.DEAD, err = "время вышло"); 8 -> Ping(); else -> Ping(Ping.OK, listOf(48, 61, 39, 72, 187, 143, 0, 0, 0, 44)[i], 210, loc = s.country, ip = "1.2.3.4") } }.toMap()

    private fun <T> set(o: Any, f: String, v: T) { val x = o.javaClass.getDeclaredField(f); x.isAccessible = true; @Suppress("UNCHECKED_CAST") (x.get(o) as kotlinx.coroutines.flow.MutableStateFlow<T>).value = v }

    private fun shot(name: String, d: AppData = data, st: VpnState = VpnState(), tab: Int = 0, page: Page? = null, p: Map<String, Ping> = pings, ms: Long = 1800, scroll: Float = 0f, tail: Long = 400, tv: Boolean? = null, act: (ComponentActivity) -> Unit = {}) {
        val want = System.getenv("SHOTS").orEmpty(); if (want.isNotEmpty() && name !in want.split(',')) return
        set(Repo, "_data", d); set(Repo, "_pings", p)
        org.robolectric.shadows.ShadowChoreographer.setPaused(true); org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val c = Robolectric.buildActivity(ComponentActivity::class.java); val a = c.get()
        Engine.state.value = VpnState(); Engine.exit.value = Repo.Where()
        a.enableEdgeToEdge(); c.setup()
        a.setContent { CompositionLocalProvider(LocalTvOverride provides tv) { App({}, {}, {}, { _, _ -> }, tab, page) } }
        fun run(t: Long) { val l = shadowOf(Looper.getMainLooper()); var x = 0L; while (x < t) { l.idleFor(Duration.ofMillis(16)); x += 16 } }
        run(300); Engine.state.value = st
        if (st.phase == Phase.On) { Engine.exit.value = Repo.Where("185.12.44.7", "NL"); val line = List(60) { (900_000 + 2_600_000 * kotlin.math.abs(kotlin.math.sin(it * .31) * kotlin.math.sin(it * .11 + 1))).toFloat() }; Engine.traffic.value = Traffic(420_000, 5_300_000, 61_000_000, 1_830_000_000, line.map { it * .22f }, line) }
        win = a.window; run(ms); frame(); act(a); run(tail)
        var v = a.window.decorView
        if (scroll != 0f) { drag(v, scroll); run(900) }
        fun copy(w: android.view.Window): Bitmap { val x = Bitmap.createBitmap(w.decorView.width, w.decorView.height, Bitmap.Config.ARGB_8888); android.view.PixelCopy.request(w, x, {}, android.os.Handler(Looper.getMainLooper())); shadowOf(Looper.getMainLooper()).idle(); return x }
        val b = copy(a.window).copy(Bitmap.Config.ARGB_8888, true); val cv = android.graphics.Canvas(b)
        org.robolectric.shadows.ShadowDialog.getShownDialogs().filter { it.isShowing && it.window!!.decorView.isAttachedToWindow }.forEach { cv.drawColor(0x52000000); cv.drawBitmap(copy(it.window!!), 0f, 0f, null) }; org.robolectric.shadows.ShadowDialog.reset()
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; println("shot $name ${v.width}x${v.height}"); c.pause().stop().destroy()
        if (name == "tv-servers") {
            val preview = Bitmap.createScaledBitmap(b, 320, 180, true)
            val bytes = java.io.ByteArrayOutputStream()
            preview.compress(Bitmap.CompressFormat.JPEG, 35, bytes)
            println("PREVIEW_B64=" + android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP))
        }
    }
    @Suppress("UNCHECKED_CAST") private fun roots(): List<android.view.View> { val k = Class.forName("android.view.WindowManagerGlobal"); val i = k.getMethod("getInstance").invoke(null); val f = k.getDeclaredField("mViews"); f.isAccessible = true; return (f.get(i) as List<android.view.View>).toList() }
    private fun tap(a: ComponentActivity, fx: Float, fy: Float, hold: Long = 40, then: Long = 900) { val v = a.window.decorView; val t = android.os.SystemClock.uptimeMillis(); val l = shadowOf(Looper.getMainLooper())
        fun go(ms: Long) { var x = 0L; while (x < ms) { l.idleFor(Duration.ofMillis(16)); x += 16; if (x % 64 == 0L) frame() } }
        v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, 0, v.width * fx, v.height * fy, 0)); go(hold); v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + hold, 1, v.width * fx, v.height * fy, 0)); go(then); Thread.sleep(300); go(200) }
    /** настоящий телефон рисует каждый кадр — рисуем и мы */
    private var win: android.view.Window? = null
    private fun frame() { val w = win ?: return; val x = Bitmap.createBitmap(w.decorView.width, w.decorView.height, Bitmap.Config.ARGB_8888); android.view.PixelCopy.request(w, x, {}, android.os.Handler(Looper.getMainLooper())); x.recycle() }
    private fun drag(v: android.view.View, dy: Float) { val t = android.os.SystemClock.uptimeMillis(); val x = v.width / 2f; val y0 = v.height * .75f
        fun ev(a: Int, y: Float, dt: Long) { val e = android.view.MotionEvent.obtain(t, t + dt, a, x, y, 0); v.dispatchTouchEvent(e); e.recycle(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
        ev(0, y0, 0); for (i in 1..12) ev(2, y0 - dy * i / 12, i * 16L); ev(2, y0 - dy, 400); ev(1, y0 - dy, 500) }
    private fun S(f: Settings.() -> Settings) = data.copy(settings = data.settings.f())
    private val on = VpnState(Phase.On, System.currentTimeMillis() - 763_000, "")

    @Test @RC(sdk = [35], qualifiers = "ru-w1000dp-h640dp-land-hdpi") fun tablet() { if (!System.getenv("SHOTS").orEmpty().startsWith("t-")) return; Repo.init(RuntimeEnvironment.getApplication(), "/var/tmp/tc/host/liblaz.so"); shot("t-home", S { copy(theme = "aurora", dark = 2) }, on); shot("t-servers", S { copy(theme = "aurora") }, tab = 1) }
    @Test @RC(sdk = [35], qualifiers = "ru-w360dp-h640dp-xhdpi", fontScale = 1.3f) fun small() { if (!System.getenv("SHOTS").orEmpty().startsWith("s-")) return; Repo.init(RuntimeEnvironment.getApplication(), "/var/tmp/tc/host/liblaz.so"); shot("s-home", data, on); shot("s-servers", data, tab = 1) }

    @Test fun icon() { if (System.getenv("SHOTS") != "icon") return; val c = RuntimeEnvironment.getApplication(); val b = Bitmap.createBitmap(840, 420, Bitmap.Config.ARGB_8888); val cv = android.graphics.Canvas(b); cv.drawColor(-1)
        val fg = c.getDrawable(app.laz.R.drawable.ic_fg)!!; cv.save(); cv.clipPath(android.graphics.Path().apply { addCircle(210f, 210f, 190f, android.graphics.Path.Direction.CW) }); cv.drawColor(c.getColor(app.laz.R.color.ic_bg)); fg.setBounds(-75, -75, 495, 495); fg.draw(cv); cv.restore()
        val st = c.getDrawable(app.laz.R.drawable.ic_stat)!!; st.setTint(-0x1000000); st.setBounds(470, 60, 770, 360); st.draw(cv); File(out, "icon.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    @Test @RC(sdk = [35], qualifiers = "ru-w1280dp-h720dp-xhdpi") fun tv() {
        val want = System.getenv("SHOTS").orEmpty()
        if (want.isNotEmpty() && want.split(',').none { it.startsWith("tv-") }) return
        val ctx = RuntimeEnvironment.getApplication()
        val configuration = Configuration(ctx.resources.configuration)
        configuration.uiMode = (configuration.uiMode and Configuration.UI_MODE_TYPE_MASK.inv()) or Configuration.UI_MODE_TYPE_TELEVISION
        check(isTv(ctx, configuration)) { "TV configuration was not detected" }
        Repo.init(ctx, "/var/tmp/tc/host/liblaz.so")
        val tvData = data.copy(settings = data.settings.copy(tourDone = true, calm = true))
        shot("tv-home", tvData, tv = true)
        shot("tv-servers", tvData, tab = 1, tv = true)
        shot("tv-settings", tvData, tab = 2, tv = true)
    }

    @Test fun all() {
        val want = System.getenv("SHOTS").orEmpty()
        if (Regex("^[ts]-").containsMatchIn(want) || want.split(',').any { it.startsWith("tv-") }) return
        Repo.init(RuntimeEnvironment.getApplication(), "/var/tmp/tc/host/liblaz.so")
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        val pm = shadowOf(RuntimeEnvironment.getApplication().packageManager)
        for ((p, n, col) in listOf(Triple("com.vkontakte.android", "VK", 0xFF0077FF), Triple("com.avito.android", "Авито", 0xFF00AAFF), Triple("ru.ozon.app.android", "Ozon", 0xFF005BFF), Triple("com.wildberries.ru", "Wildberries", 0xFFCB11AB), Triple("ru.sberbankmobile", "СберБанк", 0xFF21A038), Triple("ru.rostel", "Госуслуги", 0xFF0D4CD3), Triple("org.telegram.messenger", "Telegram", 0xFF2AABEE), Triple("com.google.android.youtube", "YouTube", 0xFFFF0000), Triple("com.instagram.android", "Instagram", 0xFFE1306C))) {
            pm.installPackage(android.content.pm.PackageInfo().apply { packageName = p; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = p; nonLocalizedLabel = n; name = n } })
            pm.setApplicationIcon(p, android.graphics.drawable.ColorDrawable(col.toInt()))
        }
        shot("home-off"); shot("home-on", st = on); shot("home-dark", S { copy(dark = 2, theme = "bilberry") }, on); shot("home-connecting", S { copy(theme = "grass") }, VpnState(Phase.Connecting)); shot("home-failed", S { copy(theme = "ice") }, VpnState(Phase.Failed, note = "Амстердам: не отвечает", warn = true))
        shot("home-empty", data.copy(groups = data.groups.take(1), servers = emptyList(), selected = ""), p = emptyMap())
        shot("servers", tab = 1); shot("servers-dark", S { copy(dark = 2, theme = "sea", sort = 1) }, tab = 1, scroll = 500f); shot("servers-empty", data.copy(groups = data.groups.take(1), servers = emptyList()), tab = 1)
        shot("y-reveal", tab = 2, page = Page.Look, ms = 1200, tail = 0) { a -> val v = a.window.decorView; val t = android.os.SystemClock.uptimeMillis(); val l = shadowOf(Looper.getMainLooper()); for (k in 0..1) { v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + k * 32, k, v.width * .37f, v.height * .34f, 0)); l.idleFor(Duration.ofMillis(16)) }; Thread.sleep(700); repeat(22) { l.idleFor(Duration.ofMillis(16)); frame() } }
        shot("y-manual", tab = 1) { a -> tap(a, .92f, .87f, then = 1500); tap(a, .8f, .8f, then = 1500) }
        fun wait(ms: Int) { val l = shadowOf(Looper.getMainLooper()); Thread.sleep(500); repeat(ms / 16) { l.idleFor(Duration.ofMillis(16)); if (it % 20 == 0) Thread.sleep(20); if (it % 4 == 0) frame() } }
        shot("x-fab2", tab = 1) { tap(it, .92f, .87f); wait(4000) }; shot("x-apps2", tab = 2, page = Page.Apps) { wait(4000) }; shot("x-reveal2", tab = 2, page = Page.Look) { tap(it, .37f, .34f); wait(3000) }; shot("x-server2", tab = 1) { a -> val v = a.window.decorView; val t = android.os.SystemClock.uptimeMillis(); v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, 0, v.width * .4f, v.height * .63f, 0)); wait(1200); v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 1200, 1, v.width * .4f, v.height * .63f, 0)); wait(1500) }
        shot("x-fab", tab = 1) { tap(it, .92f, .87f) }; shot("x-server", tab = 1) { tap(it, .4f, .55f, 700) }; shot("x-group", tab = 1) { tap(it, .925f, .37f) }; shot("x-pick") { tap(it, .4f, .56f) }
        shot("x-manual", tab = 1) { tap(it, .92f, .87f); tap(it, .8f, .78f) }; shot("x-reveal", tab = 2, page = Page.Look) { tap(it, .37f, .34f, 40, 180) }
        shot("x-apps", tab = 2, page = Page.Apps) { Thread.sleep(800); val l = shadowOf(Looper.getMainLooper()); repeat(60) { l.idleFor(Duration.ofMillis(16)) } }; shot("x-only", S { copy(appsMode = 2) }, tab = 2, page = Page.Apps) { Thread.sleep(800); val l = shadowOf(Looper.getMainLooper()); repeat(60) { l.idleFor(Duration.ofMillis(16)) } }
        shot("settings", tab = 2); shot("look", S { copy(theme = "lilac") }, tab = 2, page = Page.Look); shot("look2", S { copy(theme = "custom", dark = 2) }, tab = 2, page = Page.Look, scroll = 900f)
        shot("apps", tab = 2, page = Page.Apps); shot("routes", tab = 2, page = Page.Routes); shot("net", tab = 2, page = Page.Net); shot("ping", tab = 2, page = Page.Ping); shot("subs", tab = 2, page = Page.Subs); shot("log", tab = 2, page = Page.Log); shot("about", tab = 2, page = Page.About)
    }
}
