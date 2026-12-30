package com.textextractor

import org.junit.Assert.assertEquals
import org.junit.Test

class ScriptTest {
  private fun detect(vararg found: Pair<Script, List<Pair<String, Float>>>) =
      Script.detect(found.associate { (script, lines) -> script to lines.map { Script.Reading(it.first, it.second) } })

  @Test
  fun picksTheModelThatFoundItsOwnScript() {
    val noise = Script.LATIN to listOf("3RdRT" to 0.3f)
    assertEquals(Script.DEVANAGARI, detect(noise, Script.DEVANAGARI to listOf("नमस्ते" to 0.9f)))
    assertEquals(Script.KOREAN, detect(noise, Script.KOREAN to listOf("안녕하세요" to 0.9f), Script.CHINESE to listOf("人" to 0.6f)))
  }

  @Test
  fun usesLatinForLatinAndForNothing() {
    val latin = Script.LATIN to listOf("Crème brûlée" to 0.9f)
    assertEquals(Script.LATIN, detect(latin, Script.CHINESE to listOf("Creme brulee" to 0.9f)))
    assertEquals(Script.LATIN, detect(latin, Script.KOREAN to listOf("그림이다" to 0.2f)))
    assertEquals(Script.LATIN, detect(Script.LATIN to emptyList(), Script.KOREAN to emptyList()))
    assertEquals(null, detect())
  }

  @Test
  fun tellsJapaneseFromChinese() {
    fun both(text: String) = detect(Script.CHINESE to listOf(text to 0.8f), Script.JAPANESE to listOf(text to 0.8f), Script.LATIN to emptyList())
    assertEquals(Script.JAPANESE, both("東京駅はどこですか"))
    assertEquals(Script.CHINESE, both("今天天气很好"))
  }

  @Test
  fun worksWithoutTheLatinModel() =
      assertEquals(Script.KOREAN, detect(Script.KOREAN to listOf("Menu" to 0.9f)))
}
