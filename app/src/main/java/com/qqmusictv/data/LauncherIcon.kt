package com.qqmusictv.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.qqmusictv.R
import com.qqmusictv.i18n.tr

enum class LauncherIcon(private val titleId: Int, val resource: Int, val alias: String) {
    Dark(R.string.msg_melo_dark, R.mipmap.ic_launcher_dark, "com.qqmusictv.DarkLauncher"),
    Red(R.string.msg_303, R.mipmap.ic_launcher, "com.qqmusictv.RedLauncher"),
    White(R.string.msg_304, R.mipmap.ic_launcher_white, "com.qqmusictv.WhiteLauncher");
    val title: String get() = tr(titleId)
}

/** Only aliases are toggled. The real Activity stays enabled, including on Android 6. */
class LauncherIconManager(private val context: Context) {
    private val pm get() = context.packageManager
    private fun component(icon: LauncherIcon) = ComponentName(context.packageName, icon.alias)

    fun current(): LauncherIcon = when {
        pm.getComponentEnabledSetting(component(LauncherIcon.Red)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> LauncherIcon.Red
        pm.getComponentEnabledSetting(component(LauncherIcon.White)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> LauncherIcon.White
        else -> LauncherIcon.Dark
    }

    fun select(icon: LauncherIcon) {
        val old = current()
        if (old == icon) return
        pm.setComponentEnabledSetting(component(icon), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        try {
            LauncherIcon.entries.filter { it != icon }.forEach { other ->
                pm.setComponentEnabledSetting(component(other), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
        } catch (e: RuntimeException) {
            pm.setComponentEnabledSetting(component(old), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            pm.setComponentEnabledSetting(component(icon), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            throw e
        }
    }
}
