package app.laz.ui

import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.laz.data.*
import app.laz.vpn.Engine
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SORTS = listOf("Как в подписке", "Сначала быстрые", "По странам", "По имени")

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun PingAll(testing: Boolean, onClick: (Boolean) -> Unit) = FilledTonalIconButton({ onClick(testing) }, modifier = Modifier.tvFocusRing(), shapes = IconButtonDefaults.shapes()) {
    AnimatedContent(testing, transitionSpec = { (scaleIn(spring(.5f, 400f)) + fadeIn()) togetherWith (scaleOut() + fadeOut()) }, label = "pa") { if (it) LoadingIndicator(Modifier.size(30.dp), color = LocalContentColor.current) else Ic(Ico.Speed, "Проверить пинг") }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable fun Servers(d: AppData, pings: Map<String, Ping>, act: Actions) {
    val s = d.settings; val busy by Repo.busy.collectAsState(); val tap = rememberTap(); val c = MaterialTheme.colorScheme; val tv = LocalTv.current
    var q by rememberSaveable { mutableStateOf("") }; var find by rememberSaveable { mutableStateOf(false) }
    var fab by remember { mutableStateOf(false) }; var sheet by remember { mutableStateOf<String?>(null) }; var gsheet by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    // пока идёт пинг, список не прыгает: пересортировка — когда проверка группы закончилась
    val testing = remember(d.servers, pings) { d.servers.filter { pings[it.id]?.state == Ping.TEST }.map { it.group }.toSet() }
    val frozen = remember { HashMap<String, List<String>>() }
    fun rows(g: Group): List<Server> {
        val all = d.servers.filter { it.group == g.id && (q.isBlank() || it.name.contains(q, true) || Countries.name(iso(it, pings[it.id], s.flagSource)).contains(q, true) || it.kind().contains(q, true) || it.desc.contains(q, true)) }
        if (s.sort == 1 && g.id in testing) frozen[g.id]?.let { o -> val ix = o.withIndex().associate { it.value to it.index }; return all.sortedBy { ix[it.id] ?: 9999 } }
        fun rank(x: Server) = pings[x.id].let { p -> when (p?.state) { Ping.OK -> if (s.pingFull) p.full else p.rtt; Ping.DEAD -> 1_000_000; else -> 500_000 } }
        val r = when (s.sort) { 1 -> all.sortedBy(::rank); 2 -> all.sortedWith(compareBy({ Countries.name(iso(it, pings[it.id], s.flagSource)).ifEmpty { "яя" } }, ::rank)); 3 -> all.sortedBy { Countries.stripFlag(it.name).lowercase() }; else -> all }.sortedByDescending { it.starred }
        frozen[g.id] = r.map { it.id }; return r
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 112.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            item("top") {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    AnimatedContent(find, Modifier.weight(1f), transitionSpec = { fadeIn() + slideInHorizontally(spring(.7f, 300f)) { it / 4 } togetherWith fadeOut() }, label = "find") { f ->
                        if (f) { val fr = remember { FocusRequester() }
                            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().focusRequester(fr), placeholder = { Text("Страна, имя, протокол") }, singleLine = true, shape = CircleShapeBig, leadingIcon = { Ic(Ico.Search) }, trailingIcon = { IconButton({ q = ""; find = false }, modifier = Modifier.tvFocusRing()) { Ic(Ico.Close, "Закрыть поиск") } }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search))
                            LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
                        } else Text("Серверы", style = MaterialTheme.typography.headlineMedium)
                    }
                    if (tv) {
                        IconButton({ act.paste() }, modifier = Modifier.tvFocusRing(), shapes = IconButtonDefaults.shapes()) { Ic(Ico.ContentPaste, "Вставить из буфера") }
                        IconButton({ act.manual() }, modifier = Modifier.tvFocusRing(), shapes = IconButtonDefaults.shapes()) { Ic(Ico.Add, "Добавить вручную") }
                    }
                    if (!find && d.servers.isNotEmpty()) {
                        IconButton({ find = true }, modifier = Modifier.tvFocusRing(), shapes = IconButtonDefaults.shapes()) { Ic(Ico.Search, "Поиск") }
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            IconButton({ menu = true }, modifier = Modifier.tvFocusRing(), shapes = IconButtonDefaults.shapes()) { Ic(Ico.Sort, "Порядок") }
                            if (menu) {
                                if (tv) {
                                    TvDialog({ menu = false }) {
                                        SORTS.forEachIndexed { i, t ->
                                            SegmentedListItem(
                                                onClick = { Repo.settings { it.copy(sort = i) }; menu = false },
                                                modifier = Modifier.tvFocusRing(),
                                                shapes = ListItemDefaults.segmentedShapes(i, SORTS.size),
                                                colors = ListItemDefaults.segmentedColors(containerColor = c.surfaceContainerHigh),
                                                trailingContent = { if (s.sort == i) Ic(Ico.Check, size = 20.dp) },
                                            ) { Text(t) }
                                        }
                                    }
                                } else {
                                    DropdownMenu(true, { menu = false }, shape = MaterialTheme.shapes.medium) {
                                        SORTS.forEachIndexed { i, t ->
                                            DropdownMenuItem({ Text(t) }, { Repo.settings { it.copy(sort = i) }; menu = false }, modifier = Modifier.tvFocusRing(), trailingIcon = { if (s.sort == i) Ic(Ico.Check, size = 20.dp) })
                                        }
                                    }
                                }
                            }
                        }
                        PingAll(testing.isNotEmpty()) { if (it) Repo.stopPing() else { tap(HapticFeedbackType.ContextClick); Repo.pingAll() } }
                    }
                }
            }
            for (g in d.groups) {
                val mine = rows(g)
                if (g.isLocal && d.servers.none { it.group == LOCAL } || (q.isNotBlank() && mine.isEmpty())) continue
                val expanded = !g.collapsed || q.isNotBlank()
                val hasRows = expanded && mine.isNotEmpty()
                val topShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = if (hasRows) 0.dp else 28.dp, bottomEnd = if (hasRows) 0.dp else 28.dp)
                item("h" + g.id) {
                    GroupHead(g, d.servers.filter { it.group == g.id }, pings, g.id in busy, g.id in testing,
                        Modifier.fillMaxWidth().clip(topShape).background(c.surfaceContainerLow).padding(horizontal = 8.dp),
                        { gsheet = g.id })
                }
                if (hasRows) items(mine.size, { mine[it].id }) { i ->
                    val sv = mine[i]
                    val bottomShape = RoundedCornerShape(bottomStart = if (i == mine.lastIndex) 28.dp else 0.dp, bottomEnd = if (i == mine.lastIndex) 28.dp else 0.dp)
                    Box(Modifier.animateItem().fillMaxWidth().clip(bottomShape).background(c.surfaceContainerLow).padding(horizontal = 8.dp, vertical = 2.dp)) {
                        ServerRow(
                            sv, pings[sv.id] ?: Ping(), sv.id == d.current?.id, i, mine.size, s.pingFull,
                            Modifier.fillMaxWidth(),
                            { tap(HapticFeedbackType.ContextClick); act.choose(sv) },
                            { tap(HapticFeedbackType.LongPress); sheet = sv.id },
                            s.flagSource,
                            s.serverSize,
                        )
                    }
                }
                item("f" + g.id) { Spacer(Modifier.height(18.dp)) }
            }
            if (d.servers.isEmpty() && d.groups.size == 1) item("empty") { Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Blob(Ico.Dns, MaterialShapes.Flower, c.tertiaryContainer, c.onTertiaryContainer, 120.dp); Spacer(Modifier.height(20.dp))
                Text("Здесь появятся ваши серверы", style = MaterialTheme.typography.titleLarge); Spacer(Modifier.height(6.dp))
                Text(if (tv) "Используйте кнопки добавления выше" else "Нажмите «+» и вставьте ссылку", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            } }
        }
        AnimatedVisibility(fab, enter = fadeIn(), exit = fadeOut()) { Box(Modifier.fillMaxSize().background(c.surface.copy(alpha = .72f)).clickable(null, null) { fab = false }) }
        if (!tv) FloatingActionButtonMenu(fab, { ToggleFloatingActionButton(fab, { fab = it; tap(HapticFeedbackType.ContextClick) }) {
            Icon(Ico.Add, if (fab) "Закрыть" else "Добавить сервер", Modifier.rotate(checkedProgress * 135f).size(28.dp), tint = lerp(c.onPrimaryContainer, c.onPrimary, checkedProgress.coerceIn(0f, 1f)))
        } }, Modifier.align(Alignment.BottomEnd)) {
            FloatingActionButtonMenuItem({ fab = false; act.paste() }, { Text("Из буфера") }, { Ic(Ico.ContentPaste) })
            FloatingActionButtonMenuItem({ fab = false; act.scan() }, { Text("QR-код") }, { Ic(Ico.QrCodeScanner) })
            FloatingActionButtonMenuItem({ fab = false; act.manual() }, { Text("Вручную") }, { Ic(Ico.Edit) })
        }
    }
    sheet?.let { id -> d.servers.firstOrNull { it.id == id }?.let { ServerSheet(it, pings[id] ?: Ping(), it.id == d.current?.id, s.flagSource, { sheet = null }, act) } }
    gsheet?.let { id -> d.group(id)?.let { GroupSheet(it, d.servers.filter { x -> x.group == id }, pings, { gsheet = null }) } }
}

val CircleShapeBig = RoundedCornerShape(28.dp)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun ServerRow(sv: Server, p: Ping, sel: Boolean, i: Int, n: Int, full: Boolean, m: Modifier, onClick: () -> Unit, onLong: () -> Unit, source: String = "country", size: Int = 1) {
    val c = MaterialTheme.colorScheme
    val cardSize = size.coerceIn(0, 2)
    SegmentedListItem(
        selected = sel, onClick = onClick, shapes = ListItemDefaults.segmentedShapes(i, n),
        modifier = m.tvFocusRing().fillMaxWidth().heightIn(min = when (cardSize) { 0 -> 52.dp; 2 -> 92.dp; else -> 68.dp }),
        onLongClick = onLong, onLongClickLabel = "Действия",
        colors = ListItemDefaults.segmentedColors(containerColor = c.surfaceContainer, selectedContainerColor = c.secondaryContainer),
        leadingContent = { Flag(iso(sv, p, source), 42.dp, sel, extras = Countries.emojis(sv.name)) },
        supportingContent = {
            val err = p.state == Ping.DEAD && p.err.isNotEmpty()
            Column(verticalArrangement = Arrangement.spacedBy(if (cardSize == 2) 6.dp else 0.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (sv.open || sv.insecure) { Ic(Ico.Warning, if (sv.open) "Без шифрования" else "Сертификат не проверяется", tint = c.error, size = 14.dp); Spacer(Modifier.width(4.dp)) }
                    Text(if (err) p.err else sv.desc.ifEmpty { sv.kind() }, color = if (err) c.error else if (sel) c.onSecondaryContainer else c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = if (cardSize == 2) 2 else 1, overflow = TextOverflow.Ellipsis)
                }
                if (cardSize == 2 && sv.info.isNotBlank()) Text(sv.info, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
                if (cardSize == 2 && sv.banner.isNotBlank()) RemoteImage(sv.banner, Modifier.fillMaxWidth().height(104.dp))
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PingBadge(p, full, { Repo.ping(listOf(sv.id)) })
                if (LocalTv.current) {
                    Spacer(Modifier.width(4.dp))
                    IconButton(onLong, modifier = Modifier.tvFocusRing(), shapes = IconButtonDefaults.shapes()) { Ic(Ico.MoreVert, "Действия") }
                }
            }
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Countries.stripFlag(sv.name), Modifier.weight(1f, false), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sv.starred) { Spacer(Modifier.width(6.dp)); Ic(Ico.StarFill, "В избранном", tint = c.primary, size = 16.dp) }
        }
    }
}

/** Outline-звёздочка без круглой подложки. Она живёт на контейнере подписки,
 *  а не поверх логотипа; нажатие открывает сведения о провайдере. */
@Composable private fun ProviderStar(label: String, accent: Color, onClick: () -> Unit, m: Modifier = Modifier) {
    val (outline, _) = contrastBadgeColors()
    val outlineLayer = Modifier.graphicsLayer {
        scaleX = 1.16f
        scaleY = 1.16f
        colorFilter = ColorFilter.tint(outline, BlendMode.SrcIn)
    }
    Box(
        m.size(24.dp)
            .clickable(onClickLabel = label, onClick = onClick).tvFocusRing()
            .semantics { contentDescription = label },
        Alignment.Center,
    ) {
        Ic(Ico.Star, tint = outline, size = 20.dp, m = outlineLayer)
        Ic(Ico.Star, tint = accent, size = 16.dp)
    }
}

/** Аватар провайдера без звёздочки: логотип не перекрывается. */
@Composable private fun ProviderAvatar(g: Group, accent: Color, size: Dp) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.size(size)) {
        if (g.logo.isNotEmpty()) {
            RemoteImage(g.logo, Modifier.fillMaxSize())
        } else {
            Box(Modifier.matchParentSize().clip(CircleShape).background(c.surfaceContainerHighest), Alignment.Center) {
                Ic(Ico.Dns, tint = accent, size = size * .5f)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable private fun GroupHead(g: Group, all: List<Server>, pings: Map<String, Ping>, busy: Boolean, testing: Boolean, m: Modifier, more: () -> Unit) {
    val c = MaterialTheme.colorScheme; val ty = MaterialTheme.typography
    val featured = g.featured
    val accent = brandColor(g.brand) ?: c.primary
    val ok = all.count { pings[it.id]?.state == Ping.OK }; val seen = all.count { pings[it.id]?.state.let { x -> x == Ping.OK || x == Ping.DEAD } }
    Column(m.fillMaxWidth().padding(bottom = 6.dp)) {
        Box(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { Repo.patchGroup(g.id) { it.copy(collapsed = !it.collapsed) } }.tvFocusRing().padding(start = 4.dp, end = if (featured) 24.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                val rot by animateFloatAsState(if (g.collapsed) -90f else 0f, spring(.5f, 300f), label = "rot")
                Ic(Ico.ExpandMore, if (g.collapsed) "Развернуть" else "Свернуть", Modifier.rotate(rot), tint = c.onSurfaceVariant); Spacer(Modifier.width(8.dp))
                if (g.logo.isNotEmpty() || featured) {
                    ProviderAvatar(g, accent, 40.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(g.title, style = ty.titleLarge, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    AnimatedContent(if (testing) "Проверено $seen из ${all.size}" else if (seen > 0) "Работают $ok из ${all.size}" else "${all.size} ${Repo.plural(all.size, "сервер", "сервера", "серверов")}", transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "cnt") { Text(it, style = ty.bodyMedium, color = c.onSurfaceVariant) }
                }
                if (g.url.isNotEmpty()) IconButton({ Repo.updateSub(g.id) }, modifier = Modifier.tvFocusRing(), enabled = !busy, shapes = IconButtonDefaults.shapes()) { if (busy) LoadingIndicator(Modifier.size(32.dp)) else Ic(Ico.Refresh, "Обновить подписку") }
                if (all.isNotEmpty()) PingAll(testing) { if (it) Repo.stopPing() else Repo.pingGroup(g.id) }
                IconButton(more, modifier = Modifier.tvFocusRing(), shapes = IconButtonDefaults.shapes()) { Ic(Ico.MoreVert, "Ещё") }
            }
            if (featured) {
                val label = "Проверенный провайдер: ${g.title}. Открыть информацию"
                ProviderStar(label, accent, more, Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp))
            }
        }
        if (g.total > 0 || g.expire > 0 || g.used > 0) Column(Modifier.padding(start = 36.dp, end = 12.dp, top = 2.dp, bottom = 8.dp)) {
            if (g.total > 0) { val f by animateFloatAsState((g.used.toFloat() / g.total).coerceIn(0f, 1f), spring(.8f, 60f), label = "tr"); LinearWavyProgressIndicator({ f }, Modifier.fillMaxWidth().padding(vertical = 6.dp), color = if (f > .9f) c.error else accent, trackColor = c.surfaceContainerHighest) }
            Text(listOfNotNull(
                if (g.total > 0) "${bytes(g.used)} из ${bytes(g.total)}" else if (g.used > 0) "${bytes(g.used)}, без ограничений" else null,
                if (g.expire > 0) expireText(g.expire) else null,
            ).joinToString(" · "), style = ty.bodyMedium, color = c.onSurfaceVariant)
        }
        if (g.error.isNotEmpty()) Note("Не обновилась: ${g.error}", c.errorContainer, c.onErrorContainer, Ico.Error, Modifier.padding(bottom = 6.dp), "Ещё раз") { Repo.updateSub(g.id) }
        GroupNotes(g)
    }
}

private val DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru"))
fun expireText(sec: Long): String { val left = sec * 1000 - System.currentTimeMillis(); return if (left < 0) "закончилась" else "до " + Instant.ofEpochSecond(sec).atZone(ZoneId.systemDefault()).format(DATE) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Sheet(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (LocalTv.current) {
        TvDialog(close) { Column(Modifier.padding(horizontal = 16.dp), content = content) }
    } else {
        ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(true), containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), content = content)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable fun Rows(vararg r: Triple<androidx.compose.ui.graphics.vector.ImageVector, String, () -> Unit>?, danger: String = "") = Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
    val l = r.filterNotNull(); val c = MaterialTheme.colorScheme
    l.forEachIndexed { i, (ic, t, f) -> SegmentedListItem(onClick = f, modifier = Modifier.tvFocusRing(), shapes = ListItemDefaults.segmentedShapes(i, l.size), colors = ListItemDefaults.segmentedColors(containerColor = c.surfaceContainerHigh), leadingContent = { Ic(ic, tint = if (t == danger) c.error else c.onSurfaceVariant) }) { Text(t, color = if (t == danger) c.error else c.onSurface) } }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable private fun ServerSheet(sv: Server, p: Ping, current: Boolean, source: String, close: () -> Unit, act: Actions) {
    val c = MaterialTheme.colorScheme; val ty = MaterialTheme.typography; val ctx = LocalContext.current; val sp by Repo.speeding.collectAsState()
    var qr by remember { mutableStateOf(false) }; var name by remember { mutableStateOf<String?>(null) }
    Sheet(close) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Flag(iso(sv, p, source), 64.dp, current, extras = Countries.emojis(sv.name)); Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) { Text(Countries.stripFlag(sv.name), style = ty.headlineSmall); Text(sv.kind() + if (sv.host.isNotEmpty()) " · ${sv.host}" else "", style = ty.bodyMedium, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (sv.desc.isNotEmpty()) Text(sv.desc, Modifier.padding(top = 10.dp, start = 4.dp), style = ty.bodyLarge, color = c.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        if (sv.open) Note("Соединение не шифруется: провайдер и сеть видят, что вы открываете", c.errorContainer, c.onErrorContainer, Ico.Warning, Modifier.padding(bottom = 8.dp))
        else if (sv.insecure) Note("Сертификат сервера не проверяется, так задано в ссылке", c.errorContainer, c.onErrorContainer, Ico.Warning, Modifier.padding(bottom = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            @Composable fun cell(t: String, v: String, m: Modifier) = Column(m.clip(MaterialTheme.shapes.medium).background(c.surfaceContainerHigh).padding(14.dp)) { OneLine(v, ty.titleLarge, c.onSurface); Text(t, style = ty.bodySmall, color = c.onSurfaceVariant) }
            cell("Пинг, мс", if (p.state == Ping.OK) "${p.rtt}" else if (p.state == Ping.TEST) "…" else "—", Modifier.weight(1f))
            cell("С рукопожатием", if (p.state == Ping.OK) "${p.full}" else if (p.state == Ping.TEST) "…" else "—", Modifier.weight(1f))
            cell("Мбит/с", if (p.mbps > 0) "%.0f".format(p.mbps) else "—", Modifier.weight(1f))
        }
        if (p.state == Ping.DEAD) Text("Не отвечает: ${p.err}", Modifier.padding(top = 10.dp, start = 4.dp), color = c.error, style = ty.bodyMedium)
        else if (p.loc.isNotEmpty()) Text("Выход в интернет: ${Countries.name(p.loc)}, ${p.ip}", Modifier.padding(top = 10.dp, start = 4.dp), color = c.onSurfaceVariant, style = ty.bodyMedium)
        AnimatedVisibility(sp == sv.id) { LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(top = 14.dp)) }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ act.choose(sv, connect = true); close() }, ButtonDefaults.shapes(), Modifier.weight(1f).height(54.dp).tvFocusRing()) { Text(if (current && Engine.isOn) "Переподключить" else "Подключить") }
            FilledTonalIconButton({ Repo.ping(listOf(sv.id)) }, IconButtonDefaults.shapes(), Modifier.size(54.dp).tvFocusRing()) { Ic(Ico.Speed, "Проверить пинг") }
            FilledTonalIconButton({ Repo.speed(sv.id) }, IconButtonDefaults.shapes(), Modifier.size(54.dp).tvFocusRing(), enabled = sp.isEmpty()) { Ic(Ico.RocketLaunch, "Измерить скорость") }
        }
        Spacer(Modifier.height(14.dp))
        AnimatedVisibility(qr) { Qr(sv.link) }
        name?.let { n -> OutlinedTextField(n, { name = it }, Modifier.fillMaxWidth().padding(bottom = 10.dp), singleLine = true, shape = CircleShapeBig, label = { Text("Название") }, trailingIcon = { IconButton({ if (n.isNotBlank()) Repo.rename(sv.id, n.trim()); name = null }, modifier = Modifier.tvFocusRing()) { Ic(Ico.Check, "Сохранить") } }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { if (n.isNotBlank()) Repo.rename(sv.id, n.trim()); name = null })) }
        val local = sv.group == LOCAL
        Rows(
            Triple(if (sv.starred) Ico.StarFill else Ico.Star, if (sv.starred) "Убрать из избранного" else "В избранное", { Repo.star(sv.id) }),
            if (sv.link.isNotEmpty()) Triple(Ico.QrCode, if (qr) "Скрыть QR-код" else "Показать QR-код", { qr = !qr }) else null,
            if (sv.link.isNotEmpty()) Triple(Ico.Share, "Поделиться ссылкой", { runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, sv.link), null)) }; Unit }) else null,
            if (!local) Triple(Ico.ContentCopy, "Сохранить в «Мои серверы»", { Repo.copyToLocal(sv); close() }) else null,
            if (local) Triple(Ico.Edit, "Переименовать", { name = sv.name }) else null,
            if (local) Triple(Ico.Delete, "Удалить", { Repo.removeServers(setOf(sv.id)); close() }) else null,
            danger = "Удалить",
        )
    }
}

@Composable private fun Qr(text: String) {
    val img = remember(text) { runCatching {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L)); m
    }.getOrNull() }
    Box(Modifier.fillMaxWidth().padding(bottom = 14.dp), Alignment.Center) {
        if (img == null) Text("Ссылка слишком длинная для QR-кода") else Canvas(Modifier.size(260.dp).clip(MaterialTheme.shapes.large).background(Color.White).padding(18.dp)) {
            val u = size.width / img.width
            for (y in 0 until img.height) for (x in 0 until img.width) if (img[x, y]) drawRect(Color.Black, androidx.compose.ui.geometry.Offset(x * u, y * u), androidx.compose.ui.geometry.Size(u + .6f, u + .6f))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable private fun GroupSheet(g: Group, all: List<Server>, pings: Map<String, Ping>, close: () -> Unit) {
    val c = MaterialTheme.colorScheme; val ty = MaterialTheme.typography; val uri = LocalUriHandler.current; val ctx = LocalContext.current
    var name by remember { mutableStateOf(g.title) }; var sure by remember { mutableStateOf(false) }
    var customHeaders by remember(g.id) { mutableStateOf(g.headers.entries.joinToString("\n") { "${it.key}: ${it.value}" }) }
    val dead = all.filter { pings[it.id]?.state == Ping.DEAD }
    fun open(u: String) { runCatching { uri.openUri(u) }.onFailure { Repo.say("Нечем открыть ссылку") } }
    Sheet(close) {
        if (g.logo.isNotEmpty() || g.featured) {
            val accent = brandColor(g.brand) ?: c.primary
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                ProviderAvatar(g, accent, 52.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(g.title, style = ty.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (g.featured) Text("Проверенный провайдер", style = ty.bodySmall, color = accent)
                }
            }
        }
        OutlinedTextField(name, { name = it; Repo.patchGroup(g.id) { x -> x.copy(customName = it.trim()) } }, Modifier.fillMaxWidth(), singleLine = true, shape = CircleShapeBig, label = { Text("Название") })
        Spacer(Modifier.height(10.dp))
        if (!g.isLocal) {
            Text("Обновлена ${ago(g.updatedAt)}" + (if (g.updateHours > 0) ", просит обновлять раз в ${g.updateHours} ч" else "") + if (g.skipped > 0) ". Пропущено серверов: ${g.skipped}, их протокол не поддерживается" else "", Modifier.padding(horizontal = 4.dp), style = ty.bodyMedium, color = c.onSurfaceVariant)
            g.routing?.let { Text("Прислала свои маршруты: «${it.Name.ifEmpty { "без имени" }}»", Modifier.padding(4.dp), style = ty.bodyMedium, color = c.onSurfaceVariant) }
            if (g.appsMode in listOf("on", "bypass") && g.apps.isNotEmpty()) Text("Прислала список приложений: ${g.apps.size}", Modifier.padding(4.dp), style = ty.bodyMedium, color = c.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) { Text("Обновлять саму", Modifier.weight(1f), style = ty.titleMedium); Switch(g.autoUpdate, { v -> Repo.patchGroup(g.id) { it.copy(autoUpdate = v) } }, modifier = Modifier.tvFocusRing()) }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                customHeaders, { customHeaders = it }, Modifier.fillMaxWidth(),
                label = { Text("Дополнительные HTTP-заголовки") },
                placeholder = { Text("X-Example: value") },
                supportingText = { Text("По одному на строку; свои значения заменяют стандартные с тем же именем.") },
                minLines = 2, maxLines = 6, shape = MaterialTheme.shapes.medium,
            )
            TextButton({
                val parsed = Repo.parseCustomHeaders(customHeaders)
                if (parsed == null) Repo.say("Заголовки должны быть в формате «Имя: значение»")
                else { Repo.patchGroup(g.id) { it.copy(headers = parsed) }; Repo.say("Заголовки сохранены") }
            }, modifier = Modifier.tvFocusRing()) { Text("Сохранить заголовки") }
            Spacer(Modifier.height(8.dp))
        }
        Rows(
            if (g.web.isNotEmpty()) Triple(Ico.OpenInNew, "Личный кабинет", { open(g.web) }) else null,
            if (g.support.isNotEmpty()) Triple(Ico.SupportAgent, "Поддержка", { open(g.support) }) else null,
            if (g.url.isNotEmpty()) Triple(Ico.Share, "Поделиться подпиской", { runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, g.url), null)) }; Unit }) else null,
            if (g.isLocal && dead.isNotEmpty()) Triple(Ico.Close, "Убрать неработающие: ${dead.size}", { Repo.removeServers(dead.map { it.id }.toSet()); close() }) else null,
            if (g.isLocal && all.isEmpty()) null else Triple(Ico.Delete, if (sure) "Точно удалить?" else if (g.isLocal) "Удалить все серверы" else "Удалить подписку", { if (!sure) sure = true else { if (g.isLocal) Repo.removeServers(all.map { it.id }.toSet()) else Repo.removeGroup(g.id); close() } }),
            danger = if (sure) "Точно удалить?" else if (g.isLocal) "Удалить все серверы" else "Удалить подписку",
        )
    }
}
