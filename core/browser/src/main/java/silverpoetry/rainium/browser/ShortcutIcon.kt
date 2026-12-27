package silverpoetry.rainium.browser

import java.text.BreakIterator
import java.util.Locale

/** Explicit per-shortcut choices. Automatic follows the origin's favicon and keeps a local copy while pinned. */
sealed interface ShortcutIcon {
    data object Automatic : ShortcutIcon
    data class Letter(val tone: ShortcutTone) : ShortcutIcon
    data class Picture(val key: String) : ShortcutIcon {
        init { require(key.matches(KEY)) }
        private companion object { val KEY = Regex("[a-f0-9]{64}") }
    }
}

enum class ShortcutTone { BLUE, JADE, INDIGO, BERRY, RUST, SLATE }

val HomeLayout.pictureKeys: Set<String> get() = sites.mapNotNullTo(mutableSetOf()) {
    (it.icon as? ShortcutIcon.Picture)?.key
}

/** Use one visible grapheme, not the first UTF-16 code unit. Ignore leading punctuation. */
fun shortcutInitial(title: String): String {
    val clean = title.trim()
    if (clean.isBlank()) return "·"
    val it = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(clean) }
    var start = it.first()
    var end = it.next()
    while (end != BreakIterator.DONE) {
        val point = clean.codePointAt(start)
        if (Character.isLetterOrDigit(point) || Character.getType(point) == Character.OTHER_SYMBOL.toInt()) {
            return clean.substring(start, end).uppercase(Locale.ROOT)
        }
        start = end
        end = it.next()
    }
    return "·"
}
