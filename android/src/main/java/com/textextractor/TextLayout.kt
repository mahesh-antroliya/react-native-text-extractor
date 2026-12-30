package com.textextractor

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Plain Kotlin with no Android classes, so it can be unit tested on the JVM.

internal data class Point(val x: Float, val y: Float)

/** Corners in image pixels, clockwise from the text's own top left. Text may be tilted. */
internal class Quad(val topLeft: Point, val topRight: Point, val bottomRight: Point, val bottomLeft: Point) {
  val center get() = middle(topLeft, bottomRight)
  val height get() = distance(topLeft, bottomLeft)
  val points get() = listOf(topLeft, topRight, bottomRight, bottomLeft)
}

internal class Glyph(val text: String, val quad: Quad)

internal class Line(val text: String, val quad: Quad, val words: List<List<Glyph>>) {
  /** Chinese and Japanese are not written with spaces, so whether a word has one comes from [text]. */
  fun spacesBeforeWords(): List<Boolean> {
    var at = 0
    return words.map { word ->
      val value = word.joinToString("") { it.text }
      val found = text.indexOf(value, at)
      // Not found should not happen; a space is the safer guess.
      val spaced = found < 0 || (found > 0 && text[found - 1].isWhitespace())
      if (found >= 0) at = found + value.length
      spaced
    }
  }

  /** Two characters stand for a word where words are not separated. */
  val length get() = words.size + text.count { isHan(it) || isKana(it) } / 2
}

/** A word that can be tapped. [first] and [last] are glyph indexes. */
internal class Link(val type: String, val text: String, val url: String, val first: Int, val last: Int)

internal fun middle(a: Point, b: Point) = Point((a.x + b.x) / 2, (a.y + b.y) / 2)

internal fun distance(a: Point, b: Point) = hypot(a.x - b.x, a.y - b.y)

private fun distanceToSegment(p: Point, a: Point, b: Point): Float {
  val dx = b.x - a.x
  val dy = b.y - a.y
  val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / max(1f, dx * dx + dy * dy)).coerceIn(0f, 1f)
  return distance(p, Point(a.x + t * dx, a.y + t * dy))
}

/** The text of one image, in reading order, with everything needed to select parts of it. */
internal class TextLayout(blocks: List<List<Line>>, val width: Int, val height: Int) {
  val lines: List<Line>
  val glyphs = ArrayList<Glyph>()

  /** What separates each glyph from the one before it: nothing, a space, a tab or a new line. */
  private val separators = ArrayList<String>()
  private val lineOf = ArrayList<Int>()
  private val wordOf = ArrayList<Int>()

  /** First and last glyph of each line. */
  private val ranges = ArrayList<IntRange>()
  val text: String
  val links: List<Link>

  init {
    val ordered = readingOrder(blocks)
    lines = ordered.map { it.line }
    var word = 0
    ordered.forEachIndexed { index, item ->
      val start = glyphs.size
      val spaced = item.line.spacesBeforeWords()
      item.line.words.forEachIndexed { position, letters ->
        letters.forEachIndexed { i, glyph ->
          separators +=
              when {
                i > 0 || glyphs.isEmpty() -> ""
                position > 0 -> if (spaced[position]) " " else ""
                item.continuesRow -> "\t"
                else -> "\n"
              }
          glyphs += glyph
          lineOf += index
          wordOf += word
        }
        word++
      }
      ranges += start until glyphs.size
    }
    text = textBetween(0, glyphs.lastIndex)
    links = ranges.flatMap(::linksIn)
  }

  fun textBetween(first: Int, last: Int): String {
    if (first < 0 || first > last) return ""
    return buildString {
      for (i in first..last) {
        if (i > first) append(separators[i])
        append(glyphs[i].text)
      }
    }
  }

  fun wordAt(glyph: Int): IntRange {
    val word = wordOf[glyph]
    var first = glyph
    var last = glyph
    while (first > 0 && wordOf[first - 1] == word) first--
    while (last < glyphs.lastIndex && wordOf[last + 1] == word) last++
    return first..last
  }

  /** The one link that a selection touches, or null if there are none or several. */
  fun linkIn(first: Int, last: Int): Link? = links.filter { first <= it.last && last >= it.first }.singleOrNull()

  fun linkAt(glyph: Int): Link? = links.firstOrNull { glyph in it.first..it.last }

  /**
   * The glyph nearest to [p], or -1 if no line is within [reach]. The nearest line wins first, so
   * dragging past the end of a line stays on that line.
   */
  fun glyphAt(p: Point, reach: Float): Int {
    var best = -1
    var bestDistance = Float.MAX_VALUE
    ranges.forEachIndexed { index, range ->
      if (range.isEmpty()) return@forEachIndexed
      val q = lines[index].quad
      val d =
          max(
              0f,
              distanceToSegment(p, middle(q.topLeft, q.bottomLeft), middle(q.topRight, q.bottomRight)) -
                  q.height / 2,
          )
      if (d < bestDistance) {
        bestDistance = d
        best = range.minByOrNull { distance(glyphs[it].quad.center, p) } ?: -1
      }
    }
    return if (bestDistance <= reach) best else -1
  }

  /** One highlight shape per selected line. */
  fun highlight(first: Int, last: Int): List<Quad> =
      ranges.mapIndexedNotNull { index, range ->
        val from = max(first, range.first)
        val to = min(last, range.last)
        if (from > to) return@mapIndexedNotNull null
        // Whole lines use the line's own corners, which are more exact than single letters.
        val line = lines[index].quad
        val start = if (from == range.first) line else glyphs[from].quad
        val end = if (to == range.last) line else glyphs[to].quad
        Quad(start.topLeft, end.topRight, end.bottomRight, start.bottomLeft)
      }

  private fun linksIn(range: IntRange): List<Link> {
    if (range.isEmpty()) return emptyList()
    // Maps each character of the line back to its glyph; separators belong to no glyph.
    val content = StringBuilder()
    val owner = ArrayList<Int>()
    for (i in range) {
      if (i > range.first) separators[i].forEach { c -> content.append(c); owner += -1 }
      glyphs[i].text.forEach { c -> content.append(c); owner += i }
    }
    val found = ArrayList<Link>()
    for ((type, pattern) in PATTERNS) {
      for (match in pattern.findAll(content)) {
        val value = if (type == "url") trimUrl(match.value) else match.value
        val first = owner[match.range.first]
        val last = owner[match.range.first + value.length - 1]
        if (first < 0 || last < 0 || found.any { first <= it.last && last >= it.first }) continue
        found += Link(type, value, toUrl(type, value), first, last)
      }
    }
    return found
  }

  private companion object {
    val PATTERNS =
        listOf(
            "email" to Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,}"""),
            // Not every character: Chinese and Japanese go on right after a link, without a space.
            "url" to Regex("""(?:https?://|www\.)[!#-;=?-~\u00C0-\u024F]+""", RegexOption.IGNORE_CASE),
            // Only numbers with a country code: receipts are full of other long numbers.
            "phone" to Regex("""\+\d(?:[ ()-]{0,2}\d){7,14}"""),
        )

    fun trimUrl(url: String): String {
      var end = url.length
      while (end > 0) {
        val c = url[end - 1]
        val unopened = c == ')' && url.take(end).count { it == ')' } > url.take(end).count { it == '(' }
        if (c in ".,;:!?'\u2019\u201D" || unopened) end-- else break
      }
      return url.take(max(1, end))
    }

    fun toUrl(type: String, value: String) =
        when (type) {
          "email" -> "mailto:$value"
          "phone" -> "tel:" + value.filter { it.isDigit() || it == '+' }
          else -> if (value.startsWith("www.", ignoreCase = true)) "https://$value" else value
        }
  }
}

internal class OrderedLine(val line: Line, val continuesRow: Boolean)

/**
 * ML Kit groups text by block, which reads tables and receipts column by column. This sorts pieces
 * into visual rows instead, allowing for a tilted photo, but keeps paragraphs in one piece so that
 * newspaper columns are not mixed together.
 */
internal fun readingOrder(blocks: List<List<Line>>): List<OrderedLine> {
  val angles =
      blocks
          .flatten()
          .map { atan2((it.quad.topRight.y - it.quad.topLeft.y).toDouble(), (it.quad.topRight.x - it.quad.topLeft.x).toDouble()) }
          .sorted()
  if (angles.isEmpty()) return emptyList()
  val tilt = angles[angles.size / 2]

  class Piece(val lines: List<Line>) {
    private val corners = lines.flatMap { it.quad.points }
    private val ys = corners.map { -it.x * sin(tilt) + it.y * cos(tilt) }
    val left = corners.minOf { it.x * cos(tilt) + it.y * sin(tilt) }
    val top = ys.min()
    val bottom = ys.max()
    val height = bottom - top

    fun sharesRowWith(other: Piece): Boolean =
        min(bottom, other.bottom) - max(top, other.top) > 0.5 * min(height, other.height)
  }

  val pieces =
      blocks.flatMap { block ->
        val words = block.sumOf { it.length }
        val paragraph = block.size >= 3 && words >= block.size * 3
        if (paragraph) listOf(Piece(block)) else block.map { Piece(listOf(it)) }
      }

  val rows = ArrayList<ArrayList<Piece>>()
  for (piece in pieces.sortedBy { it.top }) {
    val row = rows.lastOrNull()
    if (row != null && piece.sharesRowWith(row.maxBy { it.height })) row += piece else rows += arrayListOf(piece)
  }

  return rows.flatMap { row ->
    row.sortBy { it.left }
    row.flatMapIndexed { index, piece ->
      piece.lines.mapIndexed { i, line ->
        val single = piece.lines.size == 1 && index > 0 && row[index - 1].lines.size == 1
        OrderedLine(line, continuesRow = i == 0 && single)
      }
    }
  }
}
