package app.laz.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.laz.data.Repo
import app.laz.data.UpdateState
import app.laz.data.Updates
import kotlinx.coroutines.launch

/** Карточка необязательного обновления: что нового, «Позже» и «Обновить». */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable fun UpdateSheet(st: UpdateState) {
    val info = when (st) {
        is UpdateState.Ready -> st.info
        is UpdateState.Downloading -> st.info
        is UpdateState.ReadyToInstall -> st.info
        is UpdateState.Failed -> st.info
        UpdateState.Idle -> null
    } ?: return
    val c = MaterialTheme.colorScheme; val ty = MaterialTheme.typography; val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = { if (st !is UpdateState.Downloading) Updates.dismiss() }, sheetState = rememberModalBottomSheetState(true), containerColor = c.surfaceContainerLow) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Blob(Ico.RocketLaunch, MaterialShapes.Cookie9Sided, c.primaryContainer, c.onPrimaryContainer, 48.dp)
                Spacer(Modifier.width(12.dp))
                Column { Text("Доступно обновление", style = ty.titleLarge); Text("Лаз ${info.version} · у вас ${Repo.VERSION}", style = ty.bodyMedium, color = c.onSurfaceVariant) }
            }
            if (info.notes.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(c.surfaceContainerHigh).padding(14.dp)) {
                Text("Что нового", style = ty.titleSmall)
                Spacer(Modifier.height(6.dp))
                Text(info.notes, style = ty.bodyMedium, color = c.onSurfaceVariant)
            }
            when (st) {
                is UpdateState.Downloading -> {
                    LinearProgressIndicator({ st.progress / 100f }, Modifier.fillMaxWidth())
                    Text("Скачиваю… ${st.progress}%", style = ty.bodyMedium, color = c.onSurfaceVariant)
                }
                is UpdateState.Failed -> Note(st.why, c.errorContainer, c.onErrorContainer, Ico.Error)
                is UpdateState.ReadyToInstall -> Text("Файл скачан. Если установщик не открылся — нажмите «Установить».", style = ty.bodyMedium, color = c.onSurfaceVariant)
                else -> {}
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton({ Updates.dismiss() }, Modifier.weight(1f).tvFocusRing().height(52.dp), enabled = st !is UpdateState.Downloading) { Text("Позже") }
                Button({
                    when (st) {
                        is UpdateState.Ready -> scope.launch { Updates.download(info) }
                        is UpdateState.ReadyToInstall -> Updates.install(ctx, st.file)
                        is UpdateState.Failed -> scope.launch { Updates.download(info) }
                        else -> {}
                    }
                }, ButtonDefaults.shapes(), Modifier.weight(1.4f).tvFocusRing().height(52.dp), enabled = st !is UpdateState.Downloading) {
                    Text(if (st is UpdateState.Failed) "Ещё раз" else if (st is UpdateState.ReadyToInstall) "Установить" else "Обновить")
                }
            }
        }
    }
}
