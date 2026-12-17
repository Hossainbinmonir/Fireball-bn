package com.example.freefall.core

/**
 * Parses Freefall action lines and streaming assistant responses.
 * Ported from app/Sources/FreefallCore/Commands.swift.
 */
object CommandParser {
    private val elementRefRegex = Regex("^#(\\d+)$")
    private val quotedArgRegex = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"")

    fun parseLine(rawLine: String): ActionCommand? {
        val line = rawLine.trim()
        if (line.isEmpty() || line.startsWith("//") || line.startsWith("```")) return null

        val clean = if (line.startsWith("- ")) line.removePrefix("- ").trim() else line
        val parts = tokenize(clean)
        if (parts.isEmpty()) return null

        val verb = parts[0].lowercase()
        val rest = clean.drop(parts[0].length).trim()

        return when (verb) {
            "move" -> {
                val (x, y) = parseXY(parts.drop(1)) ?: return null
                ActionCommand.Move(x, y, clean)
            }
            "click", "tap" -> {
                val ref = parts.getOrNull(1)?.let { parseElementId(it) }
                if (ref != null) {
                    ActionCommand.PressElement(ref, clean)
                } else {
                    val (x, y) = parseXY(parts.drop(1)) ?: return null
                    val btn = parts.getOrNull(3)?.lowercase() ?: "left"
                    ActionCommand.Click(x, y, btn, clean)
                }
            }
            "double", "doubleclick", "double_click" -> {
                val (x, y) = parseXY(parts.drop(1)) ?: return null
                ActionCommand.DoubleClick(x, y, clean)
            }
            "drag" -> {
                if (parts.size < 5) return null
                val x1 = parts[1].toIntOrNull() ?: return null
                val y1 = parts[2].toIntOrNull() ?: return null
                val x2 = parts[3].toIntOrNull() ?: return null
                val y2 = parts[4].toIntOrNull() ?: return null
                ActionCommand.Drag(x1, y1, x2, y2, clean)
            }
            "scroll" -> {
                val nums = parts.drop(1).mapNotNull { it.toIntOrNull() }
                when {
                    nums.size >= 4 -> ActionCommand.Scroll(nums[0], nums[1], nums[2], nums[3], clean)
                    nums.size == 2 -> ActionCommand.Scroll(500, 500, nums[0], nums[1], clean)
                    nums.size == 1 -> ActionCommand.Scroll(500, 500, 0, nums[0], clean)
                    rest.contains("up", ignoreCase = true) -> ActionCommand.Scroll(500, 500, 0, 260, clean)
                    rest.contains("down", ignoreCase = true) -> ActionCommand.Scroll(500, 500, 0, -260, clean)
                    else -> null
                }
            }
            "type" -> {
                val first = parts.getOrNull(1)
                val ref = first?.let { parseElementId(it) }
                if (ref != null) {
                    val afterRef = rest.removePrefix("#$ref").trim()
                    val txt = unquote(afterRef)
                    ActionCommand.TypeElement(ref, txt, clean)
                } else {
                    ActionCommand.TypeText(unquote(rest), clean)
                }
            }
            "press" -> {
                val first = parts.getOrNull(1)
                val ref = first?.let { parseElementId(it) }
                if (ref != null) {
                    ActionCommand.PressElement(ref, clean)
                } else if (rest.isNotEmpty()) {
                    ActionCommand.KeyPress(rest.lowercase(), clean)
                } else {
                    null
                }
            }
            "focus" -> {
                val ref = parts.getOrNull(1)?.let { parseElementId(it) } ?: return null
                ActionCommand.FocusElement(ref, clean)
            }
            "hold" -> ActionCommand.Hold(parts.getOrNull(1)?.lowercase() ?: "left", clean)
            "release" -> ActionCommand.Release(parts.getOrNull(1)?.lowercase() ?: "left", clean)
            "wait" -> {
                val ms = parts.getOrNull(1)?.toLongOrNull()?.coerceIn(50L, 10_000L) ?: 500L
                ActionCommand.Wait(ms, clean)
            }
            "inspect" -> ActionCommand.Inspect(rest.ifEmpty { "screen" }, clean)
            "open" -> ActionCommand.OpenTarget(unquote(rest), clean)
            "say" -> ActionCommand.Say(unquote(rest), clean)
            "done" -> ActionCommand.Done(unquote(rest), clean)
            "note" -> {
                val app = parts.getOrNull(1)?.let { unquote(it) } ?: "Current App"
                val body = parts.drop(2).joinToString(" ").let { unquote(it) }
                ActionCommand.Note(app, body, clean)
            }
            "task" -> {
                val sub = parts.getOrNull(1)?.lowercase() ?: "add"
                val detail = parts.drop(2).joinToString(" ").let { unquote(it) }
                ActionCommand.TaskControl(sub, detail, clean)
            }
            "point" -> parseDraw(DrawKind.POINT, rest, clean)
            "circle" -> parseDraw(DrawKind.CIRCLE, rest, clean)
            "arrow" -> parseDraw(DrawKind.ARROW, rest, clean)
            "highlight" -> parseDraw(DrawKind.HIGHLIGHT, rest, clean)
            "box" -> parseDraw(DrawKind.BOX, rest, clean)
            "clear" -> ActionCommand.ClearDraw(clean)
            else -> null
        }
    }

    private val thinkBlockRegex = Regex("(?s)<think>.*?</think>")
    private val codeFenceRegex = Regex("^```.*$")

    fun parseScript(text: String): List<ActionCommand> {
        val cleaned = thinkBlockRegex.replace(text, "")
        return cleaned.lineSequence()
            .filterNot { codeFenceRegex.matches(it.trim()) }
            .mapNotNull { parseLine(it) }
            .toList()
    }

    private fun parseDraw(kind: DrawKind, rest: String, raw: String): ActionCommand.Draw {
        val tokens = tokenize(rest)
        val ref = tokens.firstOrNull()?.let { parseElementId(it) }
        val label = quotedArgRegex.find(rest)?.groupValues?.getOrNull(1)
        return ActionCommand.Draw(kind, rest, ref, label, raw)
    }

    private fun parseElementId(token: String): Int? =
        elementRefRegex.matchEntire(token.trim())?.groupValues?.getOrNull(1)?.toIntOrNull()

    private fun parseXY(tokens: List<String>): Pair<Int, Int>? {
        if (tokens.size < 2) return null
        val x = tokens[0].trimEnd(',').toIntOrNull() ?: return null
        val y = tokens[1].trimEnd(',').toIntOrNull() ?: return null
        return x.coerceIn(0, 1000) to y.coerceIn(0, 1000)
    }

    private fun unquote(text: String): String {
        val trimmed = text.trim()
        return if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            trimmed.substring(1, trimmed.length - 1)
                .replace("\\\"", "\"")
                .replace("\\n", "\n")
                .replace("\\\\", "\\")
        } else {
            trimmed
        }
    }

    private fun tokenize(line: String): List<String> {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var escaped = false
        for (ch in line) {
            when {
                escaped -> {
                    current.append(ch)
                    escaped = false
                }
                ch == '\\' && inQuotes -> {
                    current.append(ch)
                    escaped = true
                }
                ch == '"' -> {
                    inQuotes = !inQuotes
                    current.append(ch)
                }
                ch.isWhitespace() && !inQuotes -> {
                    if (current.isNotEmpty()) {
                        tokens.add(current.toString())
                        current.clear()
                    }
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) tokens.add(current.toString())
        return tokens
    }
}

/**
 * Incremental line parser for streaming AI output chunks.
 */
class LineParser {
    private val buffer = StringBuilder()

    fun feed(chunk: String): List<ActionCommand> {
        buffer.append(chunk)
        val emitted = mutableListOf<ActionCommand>()
        while (true) {
            val nl = buffer.indexOf('\n')
            if (nl < 0) break
            val line = buffer.substring(0, nl)
            buffer.delete(0, nl + 1)
            CommandParser.parseLine(line)?.let { emitted.add(it) }
        }
        return emitted
    }

    fun flush(): List<ActionCommand> {
        val rem = buffer.toString()
        buffer.clear()
        return listOfNotNull(CommandParser.parseLine(rem))
    }
}
