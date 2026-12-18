package com.example.freefall.core

/**
 * ~1ms deterministic offline command matcher supporting English and Bengali commands.
 */
object InstantCommandMatcher {
    private const val AGAIN_WINDOW_MS = 15_000L

    data class InstantResult(
        val commands: List<ActionCommand>,
        val description: String,
        val isRepeatableScroll: Boolean = false
    )

    private var lastScrollDelta: Int? = null
    private var lastScrollEpochMs: Long = 0L

    private val scrollRegex = Regex("^(?:scroll\\s+)?(up|down)(?:\\s+(\\d+))?(?:\\s+(?:ticks?|times?|lines?))?$")
    private val pageScrollRegex = Regex("^scroll\\s+(up|down)\\s+(?:a\\s+|one\\s+)?page$")
    private val typeRegex = Regex("^(?:type|লিখুন|লিখো|টাইপ(?:\\s+করো| করুন)?)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val openRegex = Regex("^(?:open|খুলুন|খোলো)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val openSuffixBnRegex = Regex("^(.+?)\\s+(?:খুলুন|খোলো|চালু\\s+করো|চালু\\s+করুন|ওপেন\\s+করো|ওপেন\\s+করুন|এ\\s+যাও|এ\\s+যান|যাও|যান)$", RegexOption.IGNORE_CASE)
    private val elementIdRegex = Regex("^(?:press|tap|click)\\s+#(\\d+)$", RegexOption.IGNORE_CASE)
    private val tapLabelRegex = Regex(
        "^(?:tap|click|press|select|hit|চাপুন|চাপো|ক্লিক(?:\\s+করো| করুন)?)\\s+(?:the\\s+)?(.+?)(?:\\s+(?:button|বাটন|বাটনে))?$",
        RegexOption.IGNORE_CASE
    )

    fun match(
        rawPrompt: String,
        elements: List<ElementNode> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ): InstantResult? {
        val normalized = rawPrompt.trim()
        if (normalized.isEmpty()) return null
        val lower = normalized.lowercase()

        if (lower in setOf("again", "more", "a little more", "keep going", "same again", "আবার", "আরেকটু")) {
            val prevDelta = lastScrollDelta
            if (prevDelta != null && (nowMs - lastScrollEpochMs) <= AGAIN_WINDOW_MS) {
                lastScrollEpochMs = nowMs
                return InstantResult(
                    commands = listOf(ActionCommand.Scroll(500, 500, 0, prevDelta, "scroll 0 $prevDelta")),
                    description = "Instant repeat scroll",
                    isRepeatableScroll = true
                )
            }
        }

        if (lower in setOf("নিচে স্ক্রল", "নিচে স্ক্রল করো", "নিচে স্ক্রল করুন", "নিচে যান", "নিচে যাও", "স্ক্রল ডাউন", "নিচে নামুন", "নিচে নামো")) {
            rememberScroll(-260, nowMs)
            return InstantResult(
                commands = listOf(ActionCommand.Scroll(500, 500, 0, -260, "scroll 0 -260")),
                description = "Scroll down",
                isRepeatableScroll = true
            )
        }

        if (lower in setOf("উপরে স্ক্রল", "উপরে স্ক্রল করো", "উপরে স্ক্রল করুন", "উপরে যান", "উপরে যাও", "স্ক্রল আপ", "উপরে উঠুন", "উপরে ওঠো")) {
            rememberScroll(260, nowMs)
            return InstantResult(
                commands = listOf(ActionCommand.Scroll(500, 500, 0, 260, "scroll 0 260")),
                description = "Scroll up",
                isRepeatableScroll = true
            )
        }

        pageScrollRegex.matchEntire(lower)?.let { m ->
            val dir = m.groupValues[1]
            val delta = if (dir == "up") 480 else -480
            rememberScroll(delta, nowMs)
            return InstantResult(
                commands = listOf(ActionCommand.Scroll(500, 500, 0, delta, "scroll 0 $delta")),
                description = "Scroll $dir one page",
                isRepeatableScroll = true
            )
        }

        scrollRegex.matchEntire(lower)?.let { m ->
            val dir = m.groupValues[1]
            val count = m.groupValues[2].toIntOrNull()?.coerceIn(1, 20) ?: 2
            val step = count * 130
            val delta = if (dir == "up") step else -step
            rememberScroll(delta, nowMs)
            return InstantResult(
                commands = listOf(ActionCommand.Scroll(500, 500, 0, delta, "scroll 0 $delta")),
                description = "Scroll $dir",
                isRepeatableScroll = true
            )
        }

        when (lower) {
            "go back", "back", "navigate back", "পিছনে যান", "পেছনে যান", "পিছনে যাও", "পেছনে যাও", "ব্যাক", "ব্যাক করো", "ব্যাক করুন" -> return InstantResult(
                commands = listOf(ActionCommand.KeyPress("android_back", "press android_back")),
                description = "Navigate back"
            )
            "go home", "home", "home screen", "হোম", "হোম স্ক্রিন", "হোমে যাও", "হোমে যান" -> return InstantResult(
                commands = listOf(ActionCommand.KeyPress("android_home", "press android_home")),
                description = "Go to Home screen"
            )
            "recents", "recent apps", "app switcher", "রিসেন্ট", "সাম্প্রতিক অ্যাপ" -> return InstantResult(
                commands = listOf(ActionCommand.KeyPress("android_recents", "press android_recents")),
                description = "Open recent apps"
            )
            "go forward", "forward" -> return InstantResult(
                commands = listOf(ActionCommand.KeyPress("alt+right", "press alt+right")),
                description = "Navigate forward"
            )
            "reload", "refresh", "রিফ্রেশ" -> return InstantResult(
                commands = listOf(ActionCommand.KeyPress("ctrl+r", "press ctrl+r")),
                description = "Reload"
            )
            "next tab", "switch tab" -> return InstantResult(
                commands = listOf(ActionCommand.KeyPress("ctrl+tab", "press ctrl+tab")),
                description = "Next tab"
            )
            "previous tab", "prev tab" -> return InstantResult(
                commands = listOf(ActionCommand.KeyPress("ctrl+shift+tab", "press ctrl+shift+tab")),
                description = "Previous tab"
            )
            "new tab" -> return InstantResult(
                commands = listOf(ActionCommand.KeyPress("ctrl+t", "press ctrl+t")),
                description = "New tab"
            )
            "zoom in" -> return InstantResult(
                commands = listOf(ActionCommand.KeyPress("ctrl+=", "press ctrl+=")),
                description = "Zoom in"
            )
            "zoom out" -> return InstantResult(
                commands = listOf(ActionCommand.KeyPress("ctrl+-", "press ctrl+-")),
                description = "Zoom out"
            )
            "find", "search page" -> return InstantResult(
                commands = listOf(ActionCommand.KeyPress("ctrl+f", "press ctrl+f")),
                description = "Find on page"
            )
            "undo", "আনডু" -> return InstantResult(
                commands = listOf(ActionCommand.KeyPress("ctrl+z", "press ctrl+z")),
                description = "Undo"
            )
            "click", "tap" -> return InstantResult(
                commands = listOf(ActionCommand.Click(500, 500, "left", "click 500 500")),
                description = "Tap center"
            )
            "double click", "double tap" -> return InstantResult(
                commands = listOf(ActionCommand.DoubleClick(500, 500, "double 500 500")),
                description = "Double tap center"
            )
        }

        typeRegex.matchEntire(normalized)?.let { m ->
            val payload = m.groupValues[1].trim().removeSurrounding("\"")
            if (payload.isNotEmpty()) {
                val editableNode = elements.firstOrNull {
                    it.editable && !it.isPassword &&
                        (lower.contains("নোট") || lower.contains("note") || !it.label.contains("search", true))
                } ?: elements.firstOrNull { it.editable && !it.isPassword }
                val cmd = if (editableNode != null) {
                    ActionCommand.TypeElement(editableNode.id, payload, "type #${editableNode.id} \"$payload\"")
                } else {
                    ActionCommand.TypeText(payload, "type \"$payload\"")
                }
                return InstantResult(
                    commands = listOf(cmd),
                    description = "Type \"$payload\""
                )
            }
        }

        openRegex.matchEntire(normalized)?.let { m ->
            val target = m.groupValues[1].trim().removeSurrounding("\"")
            if (target.isNotEmpty() && target.split(" ").size <= 4) {
                return InstantResult(
                    commands = listOf(ActionCommand.OpenTarget(target, "open \"$target\"")),
                    description = "Open $target"
                )
            }
        }

        openSuffixBnRegex.matchEntire(normalized)?.let { m ->
            val target = m.groupValues[1].trim().removeSurrounding("\"")
            if (target.isNotEmpty() && target.split(" ").size <= 3 && !target.contains("নিচে") && !target.contains("উপরে") && !target.contains("পিছনে") && !target.contains("পেছনে") && !target.contains("হোম")) {
                return InstantResult(
                    commands = listOf(ActionCommand.OpenTarget(target, "open \"$target\"")),
                    description = "Open $target"
                )
            }
        }

        elementIdRegex.matchEntire(normalized)?.let { m ->
            val id = m.groupValues[1].toIntOrNull()
            if (id != null && (elements.isEmpty() || elements.any { it.id == id })) {
                val lbl = elements.firstOrNull { it.id == id }?.label ?: "#$id"
                return InstantResult(
                    commands = listOf(ActionCommand.PressElement(id, "press #$id")),
                    description = lbl
                )
            }
        }

        tapLabelRegex.matchEntire(normalized)?.let { m ->
            val wanted = m.groupValues[1].trim().lowercase()
            if (wanted.isNotEmpty() && wanted.length <= 40) {
                val exact = elements.firstOrNull {
                    !it.isPassword && (it.clickable || it.editable) &&
                        it.label.trim().lowercase() == wanted
                }
                val contains = exact ?: elements.firstOrNull {
                    !it.isPassword && (it.clickable || it.editable) &&
                        it.label.lowercase().contains(wanted)
                }
                if (contains != null) {
                    return InstantResult(
                        commands = listOf(ActionCommand.PressElement(contains.id, "press #${contains.id}")),
                        description = "Tap \"${contains.label}\""
                    )
                }
            }
        }

        return null
    }

    private fun rememberScroll(delta: Int, nowMs: Long) {
        lastScrollDelta = delta
        lastScrollEpochMs = nowMs
    }
}
