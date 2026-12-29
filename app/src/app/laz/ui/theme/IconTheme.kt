package app.laz.ui.theme

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/** Иконка в лаунчере под выбранную тему: переключаем activity-alias из манифеста. */
object IconTheme {
    val IDS = listOf("laz", "peach", "cherry", "melon", "grass", "lime", "mint", "moss", "sea", "ice", "sky", "bilberry", "lilac", "lavender", "neon", "aurora", "sunset", "honey", "sand", "coffee", "smoke", "graphite")

    fun apply(ctx: Context, theme: String) {
        val id = if (theme in IDS) theme else "laz"
        val pm = ctx.packageManager
        for (t in IDS) {
            val cn = ComponentName(ctx, ctx.packageName + ".Icon" + t.replaceFirstChar { it.uppercase() })
            val want = if (t == id) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            if (pm.getComponentEnabledSetting(cn) != want) runCatching { pm.setComponentEnabledSetting(cn, want, PackageManager.DONT_KILL_APP) }
        }
    }
}
