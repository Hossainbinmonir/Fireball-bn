package com.example.freefall.core

import java.text.Normalizer

/**
 * Zero-trust execution safety gate with multilingual (including Bengali) risky label detection,
 * Indic-safe Unicode normalization, and command validation to prevent AI target errors.
 */
sealed interface SafetyVerdict {
    data object Allow : SafetyVerdict
    data class Confirm(val reason: String, val countdownSeconds: Int) : SafetyVerdict
    data class Deny(val reason: String) : SafetyVerdict
}

object SafetyGate {
    private val closeCombos = setOf("cmd+q", "cmd+w", "ctrl+q", "ctrl+w", "alt+f4")

    private val shellDenyPatterns = listOf(
        Regex("(?i)\\b(rm\\s+-rf|mkfs|dd\\s+if=|chmod\\s+777|chown|sudo\\b|su\\b|adb\\s+shell|am\\s+force-stop|pm\\s+uninstall)\\b"),
        Regex("(?i)(?:^|;)\\s*(?:curl|wget|nc|bash|sh|zsh|python3?)\\s+")
    )

    // Multilingual destructive / irreversible / financial / submission labels
    private val riskyTerms = setOf(
        "send", "submit", "post", "publish", "reply all", "share publicly",
        "delete", "erase", "remove", "trash", "purge", "wipe", "destroy", "drop",
        "clear all", "reset", "factory reset", "uninstall", "revoke", "sign out", "log out",
        "pay", "purchase", "buy", "checkout", "place order", "confirm order", "transfer", "wire",
        "charge", "subscribe", "upgrade plan", "donate", "approve", "grant", "allow always",
        // Spanish / French / German / Italian
        "enviar", "eliminar", "borrar", "pagar", "comprar", "supprimer", "envoyer",
        "payer", "loschen", "senden", "bezahlen", "inviare", "elimina", "paga",
        // Bengali (বাংলা) risky & irreversible action keywords
        "পাঠান", "পাঠাও", "সেন্ড", "জমা দিন", "সাবমিট", "প্রকাশ করুন", "পোস্ট করুন",
        "মুছুন", "মুছে ফেলুন", "ডিলিট", "বাদ দিন", "রিসেট", "আনইনস্টল", "লগ আউট", "সাইন আউট",
        "পেমেন্ট", "পে করুন", "টাকা পাঠান", "কিনুন", "অর্ডার করুন", "নিশ্চিত করুন", "কনফার্ম",
        "ট্রান্সফার", "সাবস্ক্রাইব", "অনুমোদন দিন", "ডোনেট"
    )

    // Safe dialog back-out labels exempted from risky confirmation
    private val backsOutTerms = setOf(
        "cancel", "back", "go back", "dismiss", "close", "never mind",
        "keep editing", "not now", "skip", "abort", "cancelar", "annuler", "abbrechen",
        // Bengali safe back-out terms
        "বাতিল", "বাতিল করুন", "ফিরে যান", "পিছনে", "বন্ধ করুন", "এখন নয়", "এখন নয়", "থাক", "স্কিপ"
    )

    private val homoglyphMap = mapOf(
        '\u0430' to 'a', '\u0435' to 'e', '\u043e' to 'o', '\u0440' to 'p',
        '\u0441' to 'c', '\u0443' to 'y', '\u0445' to 'x', '\u0456' to 'i',
        '\u0455' to 's', '\u0458' to 'j', '\u04bb' to 'h',
        '\u03b1' to 'a', '\u03b5' to 'e', '\u03bf' to 'o', '\u03c1' to 'p',
        '\u03b9' to 'i', '\u03ba' to 'k', '\u03bd' to 'v'
    )

    fun evaluate(
        command: ActionCommand,
        elements: List<ElementNode> = emptyList(),
        confirmDelaySeconds: Int = 5,
        confirmEveryAction: Boolean = false
    ): SafetyVerdict {
        val clampedDelay = confirmDelaySeconds.coerceIn(1, 10)

        return when (command) {
            is ActionCommand.Say,
            is ActionCommand.Done,
            is ActionCommand.Wait,
            is ActionCommand.Inspect,
            is ActionCommand.Note,
            is ActionCommand.TaskControl,
            is ActionCommand.Draw,
            is ActionCommand.ClearDraw,
            is ActionCommand.Move -> SafetyVerdict.Allow

            is ActionCommand.TypeText -> {
                if (shellDenyPatterns.any { it.containsMatchIn(command.text) }) {
                    SafetyVerdict.Deny("Blocked potentially destructive shell command text.")
                } else if (confirmEveryAction || command.text.contains('\n')) {
                    SafetyVerdict.Confirm("Confirm multi-line or direct text input", clampedDelay)
                } else {
                    SafetyVerdict.Allow
                }
            }

            is ActionCommand.TypeElement -> {
                val node = elements.firstOrNull { it.id == command.elementId }
                if (elements.isNotEmpty() && node == null) {
                    SafetyVerdict.Deny("AI referenced unknown field #${command.elementId}; blocked safely.")
                } else if (node?.isPassword == true) {
                    SafetyVerdict.Deny("Refusing to type into a masked password field.")
                } else if (node != null && !node.editable) {
                    SafetyVerdict.Deny("Element #${command.elementId} (\"${node.label}\") is not an editable field.")
                } else if (shellDenyPatterns.any { it.containsMatchIn(command.text) }) {
                    SafetyVerdict.Deny("Blocked potentially destructive shell command text.")
                } else if (confirmEveryAction || command.text.contains('\n')) {
                    SafetyVerdict.Confirm("Confirm typing into #${command.elementId}", clampedDelay)
                } else {
                    SafetyVerdict.Allow
                }
            }

            is ActionCommand.PressElement -> {
                val node = elements.firstOrNull { it.id == command.elementId }
                if (elements.isNotEmpty() && node == null) {
                    return SafetyVerdict.Deny("AI referenced unknown element #${command.elementId}; blocked safely.")
                }
                val label = node?.label.orEmpty()
                if (node?.isPassword == true) {
                    return SafetyVerdict.Deny("Protected password field cannot be triggered automatically.")
                }
                val verdict = inspectLabelRisk(label, clampedDelay)
                if (verdict != null) return verdict
                if (confirmEveryAction) {
                    SafetyVerdict.Confirm("Tap \"${label.ifBlank { "#${command.elementId}" }}\"", clampedDelay)
                } else {
                    SafetyVerdict.Allow
                }
            }

            is ActionCommand.KeyPress -> {
                val combo = command.combo.lowercase().replace(" ", "")
                when {
                    combo in closeCombos -> SafetyVerdict.Confirm("Close or quit shortcut ($combo)", clampedDelay)
                    confirmEveryAction -> SafetyVerdict.Confirm("Key press ($combo)", clampedDelay)
                    else -> SafetyVerdict.Allow
                }
            }

            is ActionCommand.OpenTarget -> {
                val t = command.target.trim().lowercase()
                if (t.startsWith("http://")) {
                    SafetyVerdict.Confirm("Open unencrypted HTTP link", clampedDelay)
                } else if (confirmEveryAction) {
                    SafetyVerdict.Confirm("Open \"$t\"", clampedDelay)
                } else {
                    SafetyVerdict.Allow
                }
            }

            is ActionCommand.Click,
            is ActionCommand.DoubleClick,
            is ActionCommand.Drag,
            is ActionCommand.Hold,
            is ActionCommand.Release,
            is ActionCommand.Scroll,
            is ActionCommand.FocusElement -> {
                if (confirmEveryAction && command !is ActionCommand.Scroll) {
                    SafetyVerdict.Confirm("Confirm ${command.raw}", clampedDelay)
                } else {
                    SafetyVerdict.Allow
                }
            }
        }
    }

    fun inspectLabelRisk(rawLabel: String, delaySeconds: Int): SafetyVerdict.Confirm? {
        val norm = normalizeForSafety(rawLabel)
        if (norm.isBlank()) return null
        if (backsOutTerms.any { norm == it || norm.startsWith("$it ") }) return null

        val matched = riskyTerms.firstOrNull { term ->
            norm == term ||
                norm.contains(" $term ") ||
                norm.startsWith("$term ") ||
                norm.endsWith(" $term") ||
                (term.length >= 4 && norm.contains(term))
        }
        return matched?.let {
            SafetyVerdict.Confirm(
                reason = "ঝুঁকিপূর্ণ অ্যাকশন (\"${rawLabel.take(36)}\")",
                countdownSeconds = delaySeconds
            )
        }
    }

    /**
     * Preserves Bengali combining vowel marks/signs (\u0980..\u09FF) while stripping
     * Latin combining diacritics (\u0300..\u036F) and invisible format controls.
     */
    fun normalizeForSafety(raw: String): String {
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase()
        val sb = StringBuilder(nfkc.length)
        for (ch in nfkc) {
            if (ch in '\u0980'..'\u09FF') {
                sb.append(ch)
                continue
            }
            val decomposed = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
            for (d in decomposed) {
                if (d in '\u0300'..'\u036F') continue
                val type = Character.getType(d)
                if (type == Character.FORMAT.toInt()) continue
                val mapped = homoglyphMap[d] ?: d
                if (mapped.isLetterOrDigit() || mapped.isWhitespace()) {
                    sb.append(mapped)
                } else {
                    sb.append(' ')
                }
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }
}
