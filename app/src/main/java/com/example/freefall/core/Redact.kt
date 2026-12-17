package com.example.freefall.core

/**
 * Redacts API keys, bearer tokens, and sensitive filesystem paths before logging or diagnostic export.
 * Ported from BrainLogs.swift and DiagnosticReport.swift.
 */
object Redact {
    private val patterns = listOf(
        Regex("AIza[0-9A-Za-z_\\-]{20,}") to "AIza***",
        Regex("sk-(?:ant-|or-|proj-|svcacct-)?[A-Za-z0-9_\\-]{16,}") to "sk-***",
        Regex("gh[pousr]_[A-Za-z0-9_]{16,}") to "gh*_***",
        Regex("xox[baprs]-[A-Za-z0-9\\-]{10,}") to "xox*-***",
        Regex("(?i)(bearer\\s+)[A-Za-z0-9._\\-]{12,}") to "$1***",
        Regex("(?i)((?:api[_\\-]?key|token|secret|password)\\s*[:=]\\s*)[^\\s,;\"']+") to "$1***",
        Regex("/data/user/\\d+/[^/\\s]+") to "/app-data",
        Regex("/Users/[^/\\s]+") to "/Users/~"
    )

    fun scrub(input: String): String {
        var result = input
        for ((regex, replacement) in patterns) {
            result = regex.replace(result, replacement)
        }
        return result
    }
}
