package com.antigravity.ime.normal.core

enum class AutoSendFilterMode(val id: String, val label: String) {
    ALL("all", "すべてのアプリ"),
    ALLOWLIST("allowlist", "指定アプリのみON"),
    BLOCKLIST("blocklist", "指定アプリを除外");

    companion object {
        fun fromId(id: String?): AutoSendFilterMode =
            entries.firstOrNull { it.id == id } ?: ALL
    }
}

object AutoSendAppFilter {
    fun normalizePackages(raw: Iterable<String>): List<String> {
        return raw.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
    }

    fun shouldAutoSend(
        autoSendEnabled: Boolean,
        mode: AutoSendFilterMode,
        packages: Set<String>,
        currentPackageName: String?
    ): Boolean {
        if (!autoSendEnabled) return false
        val pkg = currentPackageName?.trim().orEmpty()
        return when (mode) {
            AutoSendFilterMode.ALL -> true
            AutoSendFilterMode.ALLOWLIST -> pkg.isNotEmpty() && pkg in packages
            AutoSendFilterMode.BLOCKLIST -> pkg.isEmpty() || pkg !in packages
        }
    }
}
