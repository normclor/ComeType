package com.antigravity.ime.normal.core

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

enum class AppIconPreset(
    val id: String,
    val label: String,
    val aliasClassName: String,
    val bgColorHex: Long,
    val accentColorHex: Long
) {
    DEFAULT(
        id = "default",
        label = "標準ネイビー",
        aliasClassName = "com.antigravity.ime.normal.LauncherDefault",
        bgColorHex = 0xFF1A237E,
        accentColorHex = 0xFF00E5FF
    ),
    MONO(
        id = "mono",
        label = "モノトーン",
        aliasClassName = "com.antigravity.ime.normal.LauncherMono",
        bgColorHex = 0xFF141414,
        accentColorHex = 0xFF9E9E9E
    ),
    SKY(
        id = "sky",
        label = "スカイライト",
        aliasClassName = "com.antigravity.ime.normal.LauncherSky",
        bgColorHex = 0xFFF8FAFC,
        accentColorHex = 0xFF0284C7
    ),
    EMERALD(
        id = "emerald",
        label = "エメラルド",
        aliasClassName = "com.antigravity.ime.normal.LauncherEmerald",
        bgColorHex = 0xFF064E3B,
        accentColorHex = 0xFF34D399
    ),
    SAKURA(
        id = "sakura",
        label = "サクラ",
        aliasClassName = "com.antigravity.ime.normal.LauncherSakura",
        bgColorHex = 0xFFFFF1F2,
        accentColorHex = 0xFFF43F5E
    );

    companion object {
        fun fromId(id: String?): AppIconPreset =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

object AppIconManager {
    fun applyIcon(context: Context, preset: AppIconPreset) {
        val pm = context.packageManager
        val pkg = context.packageName
        for (item in AppIconPreset.entries) {
            val state = if (item == preset) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            pm.setComponentEnabledSetting(
                ComponentName(pkg, item.aliasClassName),
                state,
                PackageManager.DONT_KILL_APP
            )
        }
    }
}
