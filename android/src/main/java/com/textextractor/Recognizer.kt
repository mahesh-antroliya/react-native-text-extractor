package com.textextractor

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.LruCache
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Reads text with ML Kit, on the device. */
internal object Recognizer {
  private const val DOWNLOAD_TIMEOUT_MS = 60_000L
  private const val RETRY_DOWNLOAD_MS = 60_000L

  private val included = BuildConfig.SCRIPTS.split(",").mapNotNull(Script::of)
  private val clients = ConcurrentHashMap<Script, TextRecognizer>()

  @Volatile private var downloadFailedAt = -RETRY_DOWNLOAD_MS

  /** So that scrolling a list back and forth does not read the same image again. */
  private val cache = LruCache<String, TextLayout>(30)

  private fun client(script: Script) =
      clients.getOrPut(script) {
        TextRecognition.getClient(
            when (script) {
              Script.LATIN -> TextRecognizerOptions.DEFAULT_OPTIONS
              Script.CHINESE -> ChineseTextRecognizerOptions.Builder().build()
              Script.JAPANESE -> JapaneseTextRecognizerOptions.Builder().build()
              Script.KOREAN -> KoreanTextRecognizerOptions.Builder().build()
              Script.DEVANAGARI -> DevanagariTextRecognizerOptions.Builder().build()
            }
        )
      }

  /** Without a [script], reads with every model in the app and keeps the best result. Calls [done] on a background thread. */
  fun read(context: Context, uri: String, script: Script?, image: LoadedImage, done: (Result<TextLayout>) -> Unit) {
    val key = "$script $uri@${image.bitmap.width}x${image.bitmap.height}"
    cache.get(key)?.let { return done(Result.success(it)) }
    if (script != null && script !in included) {
      val name = script.name.lowercase()
      return done(
          Result.failure(ExtractorException("E_MODEL", "This app was built without $name. Add it to TextExtractor_scripts.", null))
      )
    }
    val pixels = image.share()
    val wanted = if (script != null) listOf(script) else included
    process(context.applicationContext, pixels, wanted, mayDownload = true) { result, complete ->
      pixels.close()
      // Without every model the choice may be wrong, so try again next time.
      if (complete) result.onSuccess { cache.put(key, it) }
      done(result)
    }
  }

  private fun process(
      context: Context,
      image: LoadedImage,
      scripts: List<Script>,
      mayDownload: Boolean,
      done: (result: Result<TextLayout>, complete: Boolean) -> Unit,
  ) {
    val bitmap = image.bitmap
    val input = InputImage.fromBitmap(bitmap, 0)
    val tasks = scripts.associateWith { client(it).process(input) }
    Tasks.whenAllComplete(tasks.values).addOnCompleteListener(ImageLoader.background) {
      val read = tasks.filterValues { it.isSuccessful }.mapValues { it.value.result }
      val errors = tasks.values.mapNotNull { if (it.isSuccessful) null else it.exception }
      val missing =
          tasks.filterValues { (it.exception as? MlKitException)?.errorCode == MlKitException.UNAVAILABLE }.keys
      val retry = read.isEmpty() || SystemClock.elapsedRealtime() - downloadFailedAt > RETRY_DOWNLOAD_MS
      if (missing.isNotEmpty() && mayDownload && retry) {
        download(context, missing.map(::client)) { problem ->
          if (problem != null) downloadFailedAt = SystemClock.elapsedRealtime()
          if (problem == null || read.isNotEmpty()) process(context, image, scripts, mayDownload = false, done)
          else done(Result.failure(problem), false)
        }
        return@addOnCompleteListener
      }
      val best = Script.detect(read.mapValues { (_, text) -> readings(text) })
      val result =
          when {
            best != null -> runCatching { layout(read.getValue(best), bitmap.width, bitmap.height) }
            missing.isNotEmpty() -> Result.failure(modelError(errors.firstOrNull()))
            else -> {
              val error = errors.firstOrNull()
              Result.failure(ExtractorException("E_TEXT", error?.message ?: "Could not read text", error))
            }
          }
      done(result, errors.isEmpty())
    }
  }

  private fun readings(text: Text) =
      text.textBlocks.flatMap { it.lines }.map { Script.Reading(it.text, it.confidence) }

  private fun modelError(cause: Throwable?) =
      ExtractorException(
          "E_MODEL",
          "The text model is not available. It is downloaded by Google Play services, so check the connection, " +
              "or set TextExtractor_bundledModel=true to ship it inside the app.",
          cause,
      )

  /** The small build of ML Kit gets its model from Google Play services the first time. */
  private fun download(context: Context, clients: List<TextRecognizer>, done: (ExtractorException?) -> Unit) {
    val installer = ModuleInstall.getClient(context)
    val main = Handler(Looper.getMainLooper())
    val finished = AtomicBoolean(false)
    var listener: InstallStatusListener? = null
    fun finish(problem: ExtractorException?) {
      if (!finished.compareAndSet(false, true)) return
      main.removeCallbacksAndMessages(null)
      listener?.let(installer::unregisterListener)
      ImageLoader.background.execute { done(problem) }
    }
    listener = InstallStatusListener { update ->
      when (update.installState) {
        InstallState.STATE_COMPLETED -> finish(null)
        InstallState.STATE_FAILED,
        InstallState.STATE_CANCELED -> finish(modelError(null))
      }
    }
    main.postDelayed({ finish(modelError(null)) }, DOWNLOAD_TIMEOUT_MS)
    installer
        .installModules(ModuleInstallRequest.newBuilder().apply { clients.forEach(::addApi) }.setListener(listener).build())
        .addOnSuccessListener { if (it.areModulesAlreadyInstalled()) finish(null) }
        .addOnFailureListener { finish(modelError(it)) }
  }

  private fun layout(text: Text, width: Int, height: Int): TextLayout {
    val blocks =
        text.textBlocks.map { block ->
          block.lines.mapNotNull { line ->
            val quad = quad(line.cornerPoints) ?: return@mapNotNull null
            val words =
                line.elements
                    .map { word -> word.symbols.mapNotNull { s -> quad(s.cornerPoints)?.let { Glyph(s.text, it) } } }
                    .filter { it.isNotEmpty() }
            if (words.isEmpty()) null else Line(line.text, quad, words)
          }
        }
    return TextLayout(blocks, width, height)
  }

  private fun quad(corners: Array<android.graphics.Point>?): Quad? {
    if (corners == null || corners.size < 4) return null
    val (a, b, c, d) = corners.map { Point(it.x.toFloat(), it.y.toFloat()) }
    return Quad(a, b, c, d)
  }
}
