package com.textextractor

// Plain Kotlin with no Android classes, so it can be unit tested on the JVM.

/** ML Kit has a separate model for each of these. All of them also read English. */
internal enum class Script(private val native: (Char) -> Boolean) {
  LATIN({ false }),
  CHINESE(::isHan),
  JAPANESE({ isHan(it) || isKana(it) }),
  KOREAN({ it in '\uAC00'..'\uD7AF' || it in '\u1100'..'\u11FF' || it in '\u3130'..'\u318F' }),
  DEVANAGARI({ it in '\u0900'..'\u097F' });

  /** How much of [lines] is surely written in this script. Unsure readings are mostly made up. */
  fun evidence(lines: List<Reading>): Float {
    // Kanji alone reads the same as Chinese. Only kana show that it is Japanese.
    if (this == JAPANESE && lines.none { it.confidence >= SURE && it.text.any(::isKana) }) return 0f
    return lines.filter { it.confidence >= SURE }.sumOf { (it.text.count(native) * it.confidence).toDouble() }.toFloat()
  }

  /** One line as read by a model, with how sure it was from 0 to 1. */
  class Reading(val text: String, val confidence: Float)

  companion object {
    private const val SURE = 0.5f

    fun of(name: String?) = entries.firstOrNull { it.name.equals(name, ignoreCase = true) }

    /** Which script an image uses, given what every model made of it. */
    fun detect(readings: Map<Script, List<Reading>>): Script? {
      val best = readings.maxByOrNull { (script, lines) -> script.evidence(lines) } ?: return null
      // The Latin model is the best for Latin, as only it knows all the accents.
      return if (best.key.evidence(best.value) >= 2 || LATIN !in readings) best.key else LATIN
    }
  }
}

internal fun isHan(c: Char) = c in '\u4E00'..'\u9FFF' || c in '\u3400'..'\u4DBF'

internal fun isKana(c: Char) = c in '\u3041'..'\u30FA' || c == '\u30FC'
