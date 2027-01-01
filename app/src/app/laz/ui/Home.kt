package app.laz.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as ACanvas
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import app.laz.data.*
import app.laz.ui.theme.*
import app.laz.vpn.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.log10

@Composable fun Home(d: AppData, pings: Map<String, Ping>, act: Actions) {
    val st by Engine.state.collectAsState(); val exit by Engine.exit.collectAsState(); val here by Repo.here.collectAsState()
    val c = MaterialTheme.colorScheme; val tap = rememberTap(); val s = d.settings; val cur = d.current
    val g = cur?.let { d.group(it.group) }
    var pick by remember { mutableStateOf(false) }
    val on = st.phase == Phase.On

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 640.dp
        val portalSize = min(if (wide) maxWidth * .42f else maxWidth * .74f, maxHeight * .42f).coerceIn(190.dp, 340.dp)
        val tour = LocalTour.current
        val hero = @Composable { hm: Modifier ->
            Column(hm.onGloballyPositioned { c -> tour?.map?.set("portal", c.boundsInRoot()) }, horizontalAlignment = Alignment.CenterHorizontally) {
                HeroPortal(st, s, exit.iso.ifEmpty { cur?.let { iso(it, pings[it.id], s.flagSource) }.orEmpty() }, Modifier.size(portalSize)) {
                    tap(if (Engine.active) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn); act.toggle()
                }
                Spacer(Modifier.height(10.dp))
                Status(st, cur != null)
            }
        }
        val cards = @Composable { cm: Modifier ->
            Column(cm, Arrangement.spacedBy(10.dp)) {
                if (cur == null) Empty(act) else {
                    ServerCard(cur, pings[cur.id] ?: Ping(), s.pingFull, d.servers.size, s.flagSource, { pick = true }) { Repo.ping(listOf(cur.id)) }
                    AnimatedVisibility(on || st.phase == Phase.Reconnecting, enter = expandVertically(spring(.7f, 300f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) { TrafficCard(exit) }
                    BypassCard(d, act)
                    if (g != null) GroupNotes(g)
                }
            }
        }
        if (wide) Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            hero(Modifier.weight(1f)); Spacer(Modifier.width(24.dp))
            cards(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 24.dp))
        } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            TopLine(d, here)
            Spacer(Modifier.height(6.dp))
            hero(Modifier.fillMaxWidth())
            Spacer(Modifier.height(20.dp))
            cards(Modifier.fillMaxWidth())
        }
    }
    if (pick) QuickPick(d, pings, { pick = false }, act)
}

@Composable private fun HeroPortal(st: VpnState, s: Settings, iso: String, m: Modifier, onClick: () -> Unit) {
    val t by Engine.traffic.collectAsState()
    val bps = (t.down + t.up).toFloat()
    val load = if (bps < 2000) 0f else ((log10(bps) - 3.3f) / 3.7f).coerceIn(0f, 1f)
    Portal(st.phase, st.since, load, s.portal, iso, onClick, m)
}

@Composable private fun TopLine(d: AppData, here: Repo.Where) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, start = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text("Лаз", style = MaterialTheme.typography.headlineMedium, color = c.onSurface)
        val home = here.iso.ifEmpty { d.home }
        AnimatedVisibility(home.isNotEmpty(), enter = fadeIn() + scaleIn(spring(.5f, 300f), .6f)) {
            Row(Modifier.clip(CircleShape).background(c.surfaceContainer).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Countries.flag(home), fontSize = 16.sp); Spacer(Modifier.width(8.dp))
                Text("Вы здесь: ${Countries.name(home)}", style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
            }
        }
    }
}

@Composable private fun Status(st: VpnState, has: Boolean) {
    val c = MaterialTheme.colorScheme; val ty = MaterialTheme.typography
    val title = when (st.phase) { Phase.Off -> "Лаз закрыт"; Phase.Connecting -> "Открываю"; Phase.Reconnecting -> "Возвращаю связь"; Phase.On -> "Лаз открыт"; Phase.Failed -> "Не вышло"; Phase.Paused -> "Пауза" }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedContent(title, transitionSpec = { fadeIn(tween(80)) togetherWith (fadeOut(tween(140)) + slideOutVertically { -it / 3 }) }, contentAlignment = Alignment.Center, label = "st") { Letters(it, if (it.length > 12) ty.headlineMedium else ty.displaySmall, c.onSurface) }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.heightIn(min = 30.dp).padding(horizontal = 12.dp), Alignment.Center) {
            var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(st.phase) { while (st.phase == Phase.On || st.phase == Phase.Paused) { now = System.currentTimeMillis(); delay(1000 - now % 1000) } }
            when {
                st.phase == Phase.On && !st.warn && st.since > 0 -> Rolling(clock((now - st.since).coerceAtLeast(0)), ty.titleLarge.copy(fontFamily = Digits), c.primary)
                st.phase == Phase.Paused -> Text("Вернусь через ${clock((st.since - now).coerceAtLeast(0)).drop(3)}, нажмите, чтобы раньше", style = ty.bodyLarge, color = c.onSurfaceVariant)
                else -> Text(
                    st.note.ifEmpty { when (st.phase) { Phase.Off -> if (has) "Нажмите, чтобы подключиться" else "Сначала нужен сервер или подписка"; Phase.Connecting -> "Проверяю, что сервер правда отвечает"; else -> "" } },
                    style = ty.bodyLarge, color = if (st.warn) c.error else c.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable private fun Empty(act: Actions) {
    val c = MaterialTheme.colorScheme; val tv = LocalTv.current
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(c.surfaceContainer).padding(20.dp), Arrangement.spacedBy(8.dp)) {
        Text("Добавьте подписку", style = MaterialTheme.typography.titleLarge)
        Text("Скопируйте ссылку от своего провайдера: подойдёт подписка, VLESS, Hysteria 2, Trojan, VMess или Shadowsocks.", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Button(act.paste, ButtonDefaults.shapes(), Modifier.fillMaxWidth().tvFocusRing().height(56.dp)) { Ic(Ico.ContentPaste, size = 20.dp); Spacer(Modifier.width(10.dp)); Text("Вставить из буфера") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // На TV камеры нет — QR скрыт, остаётся ручной ввод
            if (!tv) FilledTonalButton(act.scan, ButtonDefaults.shapes(), Modifier.weight(1f).tvFocusRing().height(56.dp)) { Ic(Ico.QrCodeScanner, size = 20.dp); Spacer(Modifier.width(8.dp)); Text("QR-код") }
            FilledTonalButton(act.manual, ButtonDefaults.shapes(), Modifier.weight(1f).tvFocusRing().height(56.dp)) { Ic(Ico.Link, size = 20.dp); Spacer(Modifier.width(8.dp)); Text("Вручную") }
        }
    }
}

@Composable private fun ServerCard(sv: Server, p: Ping, full: Boolean, count: Int, source: String, onClick: () -> Unit, onPing: () -> Unit) {
    val c = MaterialTheme.colorScheme
    AnimatedContent(sv.id, transitionSpec = { (slideInVertically(spring(.65f, 300f)) { it / 3 } + fadeIn()) togetherWith (slideOutVertically { -it / 3 } + fadeOut(tween(120))) }, label = "srv") { id ->
        if (id != sv.id) return@AnimatedContent Spacer(Modifier.height(76.dp))
        Surface(onClick, Modifier.fillMaxWidth().tvFocusRing(), shape = MaterialTheme.shapes.extraLarge, color = c.surfaceContainer) {
            Row(Modifier.padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Flag(iso(sv, p, source), 48.dp, extras = Countries.emojis(sv.name)); Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(Countries.stripFlag(sv.name), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(sv.desc.ifEmpty { sv.kind() }, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp)); PingBadge(p, full, onPing)
                if (count > 1) { Spacer(Modifier.width(6.dp)); Ic(Ico.ExpandMore, "Сменить сервер", tint = c.onSurfaceVariant) }
            }
        }
    }
}

@Composable private fun TrafficCard(exit: Repo.Where) {
    val t by Engine.traffic.collectAsState(); val c = MaterialTheme.colorScheme; val ty = MaterialTheme.typography
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(c.surfaceContainer)) {
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)) {
            @Composable fun one(icon: @Composable () -> Unit, v: Long, total: Long, m: Modifier) = Column(m) {
                Row(verticalAlignment = Alignment.CenterVertically) { icon(); Spacer(Modifier.width(6.dp)); Rolling(speed(v), ty.titleLarge.copy(fontFamily = Digits), c.onSurface) }
                Text("всего ${bytes(total)}", style = ty.bodySmall, color = c.onSurfaceVariant)
            }
            one({ Ic(Ico.ArrowDownward, "Загрузка", tint = c.primary, size = 20.dp) }, t.down, t.downTotal, Modifier.weight(1f))
            one({ Ic(Ico.ArrowUpward, "Отдача", tint = c.tertiary, size = 20.dp) }, t.up, t.upTotal, Modifier.weight(1f))
        }
        Graph(t.downLine, t.upLine, Modifier.fillMaxWidth().height(64.dp))
        AnimatedVisibility(exit.ip.isNotEmpty()) {
            Text("Сайты видят вас так: ${Countries.name(exit.iso)}, ${exit.ip}", Modifier.fillMaxWidth().background(c.surfaceContainerHigh).padding(horizontal = 20.dp, vertical = 12.dp), style = ty.bodyMedium, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

fun appIcon(ctx: Context, pkg: String): ImageBitmap? = runCatching {
    val dr = ctx.packageManager.getApplicationIcon(pkg)
    val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888); dr.setBounds(0, 0, 96, 96); dr.draw(ACanvas(b)); b.asImageBitmap()
}.getOrNull()

private val iconCache = object : android.util.LruCache<String, ImageBitmap>(160) {}
@Composable fun AppIcon(pkg: String, size: Dp, m: Modifier = Modifier) {
    val ctx = LocalContext.current
    val b by produceState(iconCache.get(pkg), pkg) { if (value == null) value = withContext(Dispatchers.IO) { appIcon(ctx, pkg)?.also { iconCache.put(pkg, it) } } }
    Box(m.size(size).clip(androidx.compose.foundation.shape.RoundedCornerShape(size * .28f)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) { b?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
}

/** Самые «капризные» приложения показываем первыми. */
private val FAMOUS = listOf("com.vkontakte.android", "com.avito.android", "ru.ozon.app.android", "com.wildberries.ru", "ru.oneme.app", "ru.sberbankmobile", "com.idamob.tinkoff.android", "ru.rostel", "ru.yandex")
@Composable private fun BypassCard(d: AppData, act: Actions) {
    val ctx = LocalContext.current; val c = MaterialTheme.colorScheme; val s = d.settings
    val list by produceState<List<String>?>(null, s.appsMode, s.autoRu, s.bypass, s.only, s.ruKeep, d.home, s.region) {
        value = withContext(Dispatchers.IO) { runCatching {
            val l = if (s.appsMode == 2) s.only else if (s.appsMode == 1) Apps.bypassed(ctx, d) else emptySet()
            val inst = ctx.packageManager.getInstalledApplications(0).map { it.packageName }.toHashSet()
            l.filter { it in inst }.sortedBy { p -> FAMOUS.indexOfFirst { p.startsWith(it) }.let { if (it < 0) 99 else it } }
        }.getOrDefault(emptyList()) }
    }
    val l = list ?: return
    Surface(act.apps, Modifier.fillMaxWidth().tvFocusRing(), shape = MaterialTheme.shapes.extraLarge, color = c.surfaceContainer) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(when (s.appsMode) { 0 -> "Все приложения через VPN"; 1 -> if (l.isEmpty()) "Все приложения через VPN" else "Мимо VPN: ${l.size} ${Repo.plural(l.size, "приложение", "приложения", "приложений")}"; else -> "Через VPN: ${l.size} ${Repo.plural(l.size, "приложение", "приложения", "приложений")}" }, style = MaterialTheme.typography.titleMedium)
                Text(when (s.appsMode) { 1 -> if (l.isEmpty()) "Местных приложений не нашлось" else "У них ваш обычный адрес"; 0 -> "Обход выключен"; else -> "Остальные идут напрямую" }, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) { l.take(4).forEach { AppIcon(it, 36.dp, Modifier.border(2.dp, c.surfaceContainer, androidx.compose.foundation.shape.RoundedCornerShape(10.dp))) } }
            if (l.isEmpty()) Ic(Ico.ChevronRight, tint = c.onSurfaceVariant)
        }
    }
}

/** Объявления и сроки подписки: то, что провайдер прислал в хедерах. */
@Composable fun GroupNotes(g: Group, m: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme; val uri = LocalUriHandler.current
    fun open(u: String) { runCatching { uri.openUri(u) }.onFailure { Repo.say("Нечем открыть ссылку") } }
    val left = if (g.expire > 0) (g.expire * 1000 - System.currentTimeMillis()) else Long.MAX_VALUE
    val renew = g.renewLink.ifEmpty { g.web.ifEmpty { g.support } }
    Column(m, Arrangement.spacedBy(8.dp)) {
        when {
            left < 0 -> Note("Подписка «${g.title}» закончилась", c.errorContainer, c.onErrorContainer, Ico.Warning, action = if (renew.isNotEmpty()) "Продлить" else "", onAction = { open(renew) })
            left < 3 * 86_400_000L -> Note("Подписка заканчивается " + if (left < 86_400_000L) "сегодня" else "через ${days(left / 86_400_000L + 1)}", c.tertiaryContainer, c.onTertiaryContainer, Ico.Timer, action = if (renew.isNotEmpty()) "Продлить" else "", onAction = { open(renew) })
            g.total > 0 && g.used >= g.total * .9 -> Note(if (g.used >= g.total) "Трафик закончился" else "Осталось ${bytes(g.total - g.used)} трафика", c.tertiaryContainer, c.onTertiaryContainer, Ico.Speed, action = if (renew.isNotEmpty()) "Продлить" else "", onAction = { open(renew) })
        }
        if (g.infoText.isNotEmpty()) {
            val (bg, fg) = when (g.infoColor) { "red" -> c.errorContainer to c.onErrorContainer; "green" -> quality(1); else -> c.secondaryContainer to c.onSecondaryContainer }
            Note(g.infoText, bg, fg, Ico.Info, action = if (g.infoLink.isNotEmpty()) g.infoButton.ifEmpty { "Открыть" } else "", onAction = { open(g.infoLink) })
        }
        if (g.announce.isNotEmpty()) Note(g.announce, c.secondaryContainer, c.onSecondaryContainer, Ico.Campaign, action = if (g.announceUrl.isNotEmpty()) "Открыть" else "", onAction = { open(g.announceUrl) })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun QuickPick(d: AppData, pings: Map<String, Ping>, close: () -> Unit, act: Actions) {
    val g = d.current?.group; val sheet = rememberModalBottomSheetState(true)
    AdaptiveSheet(close, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surfaceContainerLow, scrollContent = false) {
        val list = remember(d.servers, pings, g) { d.servers.filter { it.group == g }.sortedWith(compareBy({ !it.starred }, { pings[it.id]?.takeIf { p -> p.state != Ping.DEAD }?.rtt?.takeIf { r -> r > 0 } ?: if (pings[it.id]?.state == Ping.DEAD) 99999 else 9999 })) }
        Row(Modifier.padding(start = 24.dp, end = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(d.group(g.orEmpty())?.title.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            PingAll(list.any { pings[it.id]?.state == Ping.TEST }) { if (it) Repo.stopPing() else Repo.ping(list.map { s -> s.id }) }
        }
        val best = Repo.best(g)
        if (best != null && best.id != d.current?.id) FilledTonalButton({ act.choose(best); close() }, ButtonDefaults.shapes(), Modifier.padding(horizontal = 16.dp).fillMaxWidth().tvFocusRing().height(52.dp)) { Ic(Ico.Bolt, size = 20.dp); Spacer(Modifier.width(8.dp)); Text("Самый быстрый: ${Countries.stripFlag(best.name)}", maxLines = 1, overflow = TextOverflow.Ellipsis) }
        androidx.compose.foundation.lazy.LazyColumn(Modifier.padding(horizontal = 16.dp), contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            items(list.size, { list[it].id }) { i -> ServerRow(list[i], pings[list[i].id] ?: Ping(), list[i].id == d.current?.id, i, list.size, d.settings.pingFull, Modifier.animateItem(), { act.choose(list[i]); close() }, {}, d.settings.flagSource, d.settings.serverSize) }
        }
    }
}
