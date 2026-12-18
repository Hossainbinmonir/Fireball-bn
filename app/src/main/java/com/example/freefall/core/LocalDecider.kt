package com.example.freefall.core

/**
 * Deterministic local heuristic planner over the visible ElementTable (#1..#N).
 * Supports both English and Bengali goal cues cleanly without network calls.
 */
object LocalDecider {
    fun decide(
        goal: String,
        elements: List<ElementNode>,
        mode: RunMode
    ): Pair<List<ActionCommand>, String> {
        val lower = goal.trim().lowercase()

        val bestMatch = scoreBestElement(lower, elements)
        if (mode == RunMode.GUIDE && bestMatch != null) {
            val cmd = ActionCommand.Draw(
                kind = DrawKind.CIRCLE,
                spec = "#${bestMatch.id} \"${bestMatch.label}\"",
                elementId = bestMatch.id,
                label = bestMatch.label,
                raw = "circle #${bestMatch.id} \"${bestMatch.label}\""
            )
            return listOf(
                cmd,
                ActionCommand.Say("${bestMatch.label} (#${bestMatch.id}) বাটনটি দেখুন।", "say \"Look at ${bestMatch.label}.\""),
                ActionCommand.Done("Highlighted #${bestMatch.id}.", "done \"Highlighted #${bestMatch.id}.\"")
            ) to "ক্লিক না করে \"${bestMatch.label}\" হাইলাইট করা হয়েছে।"
        }

        val quoted = Regex("\"([^\"]+)\"").find(goal)?.groupValues?.getOrNull(1)
        if (quoted != null) {
            val preferSearch = lower.contains("search") || lower.contains("খুঁজ") || lower.contains("সার্চ")
            val field = elements.firstOrNull {
                it.editable && !it.isPassword && (if (preferSearch) it.label.contains("search", true) else !it.label.contains("search", true))
            } ?: elements.firstOrNull { it.editable && !it.isPassword }

            if (field != null) {
                val cmds = mutableListOf<ActionCommand>(
                    ActionCommand.TypeElement(field.id, quoted, "type #${field.id} \"$quoted\"")
                )
                val wantSubmit = lower.contains("send") || lower.contains("save") || lower.contains("search") ||
                    lower.contains("add") || lower.contains("সেভ") || lower.contains("পাঠা")
                if (wantSubmit) {
                    val submit = elements.firstOrNull {
                        it.clickable && !it.isPassword && (
                            it.label.contains("save", true) ||
                                it.label.contains("search", true) ||
                                it.label.contains("send", true)
                            )
                    }
                    if (submit != null) cmds += ActionCommand.PressElement(submit.id, "press #${submit.id}")
                }
                cmds += ActionCommand.Done("Entered \"$quoted\".", "done \"Entered $quoted.\"")
                return cmds to "${field.label.ifBlank { "#${field.id}" }}-এ \"$quoted\" লেখা হয়েছে।"
            }
        }

        if (bestMatch != null) {
            return listOf(
                ActionCommand.PressElement(bestMatch.id, "press #${bestMatch.id}"),
                ActionCommand.Done("Activated ${bestMatch.label}.", "done \"Activated ${bestMatch.label}.\"")
            ) to "#${bestMatch.id} (\"${bestMatch.label}\") চালু করা হয়েছে।"
        }

        if (lower.contains("scroll") || lower.contains("স্ক্রল") || lower.contains("নিচে") || lower.contains("উপরে")) {
            val dy = if (lower.contains("up") || lower.contains("top") || lower.contains("উপরে")) 320 else -320
            return listOf(
                ActionCommand.Scroll(500, 500, 0, dy, "scroll 0 $dy"),
                ActionCommand.Done("Scrolled.", "done \"Scrolled.\"")
            ) to "তালিকা স্ক্রল করা হয়েছে।"
        }

        if (lower in setOf("হ্যালো", "হাই", "সালাম", "আসসালামু আলাইকুম", "কেমন আছো", "কেমন আছেন", "hello", "hi", "hey", "how are you", "তুমি কি করতে পারো", "সাহায্য")) {
            val reply = "হ্যালো! আমি প্রস্তুত আছি—বলুন কোন অ্যাপে যাব বা কী করতে হবে?"
            return listOf(
                ActionCommand.Say(reply, "say \"$reply\""),
                ActionCommand.Done(reply, "done \"$reply\"")
            ) to reply
        }

        return listOf(
            ActionCommand.Inspect("screen", "inspect screen"),
            ActionCommand.Say("দৃশ্যমান এলিমেন্টের সাথে সরাসরি মিল পাওয়া যায়নি। জটিল বা কথোপকথনের কাজের জন্য Groq, Grok বা Custom AI ব্যবহার করুন।", "say \"No offline match.\"")
        ) to "দৃশ্যমান ${elements.size}টি এলিমেন্টের মধ্যে সরাসরি মিল পাওয়া যায়নি।"
    }

    private fun scoreBestElement(goalLower: String, elements: List<ElementNode>): ElementNode? {
        val tokens = goalLower
            .split(Regex("[\\s,.!?\"']+"))
            .filter { it.length >= 2 && it !in stopWords }
        if (tokens.isEmpty()) return null

        var best: ElementNode? = null
        var bestScore = 0
        for (el in elements) {
            if (el.isPassword || !el.enabled) continue
            val lbl = el.label.lowercase()
            if (lbl.isBlank()) continue
            var score = 0
            if (goalLower.contains(lbl) && lbl.length >= 3) score += 10
            for (t in tokens) {
                if (lbl.contains(t)) score += 3
                else if (bengaliLabelAliases[t]?.any { lbl.contains(it) } == true) score += 4
            }
            if (el.clickable) score += 1
            if (score > bestScore && score >= 3) {
                bestScore = score
                best = el
            }
        }
        return best
    }

    private val bengaliLabelAliases = mapOf(
        "নোট" to listOf("note", "quick note"),
        "সেভ" to listOf("save"),
        "সংরক্ষণ" to listOf("save", "bookmark"),
        "বুকমার্ক" to listOf("bookmark"),
        "ইনভয়েস" to listOf("invoice", "send invoice"),
        "পাঠান" to listOf("send"),
        "মুছুন" to listOf("delete"),
        "ডিলিট" to listOf("delete"),
        "খুঁজুন" to listOf("search"),
        "সার্চ" to listOf("search"),
        "সব" to listOf("all")
    )

    private val stopWords = setOf(
        "the", "and", "for", "with", "this", "that", "into", "from",
        "please", "tap", "click", "press", "open", "select", "button", "field",
        "করো", "করুন", "ফিল্টার", "বাটন", "চাপুন", "দাও", "দিন", "লিখুন", "একটি"
    )
}
