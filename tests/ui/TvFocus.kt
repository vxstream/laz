import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import app.laz.data.AppData
import app.laz.data.Ping
import app.laz.data.Repo
import app.laz.data.Settings
import app.laz.data.Updates
import app.laz.ui.App
import app.laz.ui.LocalTvOverride
import app.laz.vpn.Engine
import app.laz.vpn.VpnState
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.rules.TestWatcher
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config as RC
import org.robolectric.annotation.GraphicsMode

/** Проверяет не только отрисовку, но и реальную навигацию Compose focus пультом. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RC(sdk = [35], qualifiers = "ru-w1280dp-h720dp-xhdpi")
class TvFocus {
    @get:Rule(order = 0) val registerComposeHost = object : TestWatcher() {
        override fun starting(description: Description?) {
            val ctx = RuntimeEnvironment.getApplication()
            shadowOf(ctx.packageManager).addActivityIfNotPresent(ComponentName(ctx, ComponentActivity::class.java))
        }
    }
    @get:Rule(order = 1) val rule = createComposeRule(ComposeUiTestConfig(inputMode = InputMode.Keyboard))

    @Suppress("UNCHECKED_CAST")
    private fun <T> set(name: String, value: T) {
        val field = Repo::class.java.getDeclaredField(name)
        field.isAccessible = true
        (field.get(Repo) as MutableStateFlow<T>).value = value
    }

    @Test fun remoteFocusMovesBetweenTabs() {
        Repo.init(RuntimeEnvironment.getApplication(), "/var/tmp/tc/host/liblaz.so")
        set("_data", AppData(settings = Settings(tourDone = true, calm = true)))
        set("_pings", emptyMap<String, Ping>())
        Engine.state.value = VpnState()
        Updates.dismiss()
        rule.setContent {
            CompositionLocalProvider(LocalTvOverride provides true) {
                App({}, {}, {}, { _, _ -> })
            }
        }
        fun tab(label: String) = rule.onNode(hasText(label) and hasClickAction())
        rule.waitForIdle()
        tab("Главная").assert(isFocused()) { "TV_HOME_NOT_FOCUSED" }
        tab("Главная").performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        tab("Серверы").assert(isFocused()) { "TV_SERVERS_NOT_FOCUSED" }
    }
}
