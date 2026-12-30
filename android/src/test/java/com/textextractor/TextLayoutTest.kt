package com.textextractor

import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextLayoutTest {
  /** A line of 10x20 letters starting at (x, y), rotated around the origin by [tilt] radians. */
  private fun line(text: String, x: Float, y: Float, tilt: Double = 0.0): Line {
    fun p(px: Float, py: Float) =
        Point((px * cos(tilt) - py * sin(tilt)).toFloat(), (px * sin(tilt) + py * cos(tilt)).toFloat())
    fun box(from: Int, to: Int) =
        Quad(p(x + from * 10, y), p(x + to * 10, y), p(x + to * 10, y + 20), p(x + from * 10, y + 20))
    var at = 0
    val words =
        text.split(" ").map { word ->
          word.map { c -> Glyph(c.toString(), box(at, ++at)) }.also { at++ }
        }
    return Line(text, box(0, text.length), words)
  }

  private fun layout(vararg blocks: List<Line>) = TextLayout(blocks.toList(), 1000, 1000)

  private fun receipt(tilt: Double = 0.0) =
      layout(
          listOf(line("Masala dosa", 0f, 0f, tilt), line("Filter coffee", 0f, 40f, tilt)),
          listOf(line("Total 570", 0f, 90f, tilt)),
          listOf(line("x2", 200f, 2f, tilt), line("x3", 200f, 41f, tilt)),
          listOf(line("360", 300f, 1f, tilt), line("210", 300f, 39f, tilt)),
      )

  @Test
  fun readsTablesRowByRow() =
      assertEquals("Masala dosa\tx2\t360\nFilter coffee\tx3\t210\nTotal 570", receipt().text)

  @Test
  fun readsTiltedAndUpsideDownTables() {
    for (tilt in listOf(0.2, -0.4, 1.5, Math.PI)) assertEquals(receipt().text, receipt(tilt).text)
  }

  @Test
  fun keepsNewspaperColumnsApart() {
    val left = listOf("one two three", "four five six", "seven eight nine")
    val right = listOf("ten eleven twelve", "alpha beta gamma", "delta epsilon zeta")
    val page =
        layout(
            listOf(line("HEADLINE", 0f, 0f)),
            right.mapIndexed { i, t -> line(t, 300f, 40f + i * 25) },
            left.mapIndexed { i, t -> line(t, 0f, 40f + i * 25) },
        )
    assertEquals((listOf("HEADLINE") + left + right).joinToString("\n"), page.text)
  }

  @Test
  fun addsNoSpacesToChineseAndEndsLinksThere() {
    val words = line("今天 天气 www.example.com/a ，好", 0f, 0f).words
    val page = layout(listOf(Line("今天天气 www.example.com/a，好", line("x", 0f, 0f).quad, words)))
    assertEquals("今天天气 www.example.com/a，好", page.text)
    assertEquals("https://www.example.com/a", page.links.single().url)
  }

  @Test
  fun findsTheNearestLetterAndItsWord() {
    val page = layout(listOf(line("Last seen", 0f, 0f), line("near", 0f, 60f)))
    val s = page.glyphAt(Point(55f, 10f), 0f)
    assertEquals("s", page.glyphs[s].text)
    assertEquals("seen", page.wordAt(s).let { page.textBetween(it.first, it.last) })
    assertEquals(-1, page.glyphAt(Point(400f, 10f), 20f))
    assertEquals("n", page.glyphs[page.glyphAt(Point(400f, 10f), Float.MAX_VALUE)].text)
  }

  @Test
  fun highlightsOneShapePerLine() {
    val page = layout(listOf(line("Last seen", 0f, 0f), line("near", 0f, 60f)))
    val shapes = page.highlight(4, 9)
    assertEquals(2, shapes.size)
    assertEquals(50f, shapes[0].topLeft.x, 0.01f)
    assertEquals(90f, shapes[0].topRight.x, 0.01f)
    assertEquals(20f, shapes[1].topRight.x, 0.01f)
  }

  @Test
  fun findsLinks() {
    val page =
        layout(
            listOf(
                line("Mail biscuit@example.org.", 0f, 0f),
                line("See (www.example.com/a_(b)), or", 0f, 40f),
                line("call +91 22 5550 0199 now", 0f, 80f),
                line("Order 123456789012", 0f, 120f),
            )
        )
    assertEquals(
        listOf("mailto:biscuit@example.org", "https://www.example.com/a_(b)", "tel:+912255500199"),
        page.links.map { it.url },
    )
    assertEquals("+91 22 5550 0199", page.links[2].let { page.textBetween(it.first, it.last) })
    assertNull(page.linkAt(0))
    // Selecting part of a link is enough to open it, but only when it is clear which one.
    val email = page.links[0]
    assertEquals(email, page.linkIn(email.first + 3, email.first + 5))
    assertEquals(email, page.linkIn(0, email.last))
    assertNull(page.linkIn(0, email.first - 1))
    assertNull(page.linkIn(0, page.glyphs.lastIndex))
  }

  @Test
  fun handlesImagesWithoutText() {
    val page = layout()
    assertEquals("", page.text)
    assertEquals(-1, page.glyphAt(Point(0f, 0f), Float.MAX_VALUE))
    assertTrue(page.highlight(0, 5).isEmpty())
  }
}
