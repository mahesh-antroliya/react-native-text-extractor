package com.textextractor

import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.WritableMap

class TextExtractorModule(private val context: ReactApplicationContext) : NativeTextExtractorSpec(context) {
  override fun getName() = NAME

  override fun extractText(uri: String, script: String, promise: Promise) {
    fun reject(error: Throwable) = promise.reject((error as? ExtractorException)?.code ?: "E_TEXT", error.message, error)
    ImageLoader.load(context, uri) { loaded ->
      loaded.onFailure(::reject)
      loaded.onSuccess { image ->
        Recognizer.read(context, uri, Script.of(script), image) { result ->
          image.close()
          result.fold({ promise.resolve(toMap(it)) }, ::reject)
        }
      }
    }
  }

  private fun toMap(layout: TextLayout): WritableMap =
      Arguments.createMap().apply {
        putString("text", layout.text)
        putInt("width", layout.width)
        putInt("height", layout.height)
        putArray(
            "lines",
            Arguments.createArray().apply {
              for (line in layout.lines) {
                pushMap(
                    Arguments.createMap().apply {
                      putString("text", line.text)
                      putArray(
                          "corners",
                          Arguments.createArray().apply {
                            for (p in line.quad.points) {
                              pushMap(
                                  Arguments.createMap().apply {
                                    putDouble("x", p.x.toDouble())
                                    putDouble("y", p.y.toDouble())
                                  }
                              )
                            }
                          },
                      )
                    }
                )
              }
            },
        )
      }

  companion object {
    const val NAME = "TextExtractor"
  }
}
