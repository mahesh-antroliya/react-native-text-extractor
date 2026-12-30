package com.textextractor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.facebook.common.references.CloseableReference
import com.facebook.datasource.BaseDataSubscriber
import com.facebook.datasource.DataSource
import com.facebook.drawee.backends.pipeline.Fresco
import com.facebook.imagepipeline.common.ResizeOptions
import com.facebook.imagepipeline.common.RotationOptions
import com.facebook.imagepipeline.image.CloseableBitmap
import com.facebook.imagepipeline.image.CloseableImage
import com.facebook.imagepipeline.image.CloseableStaticBitmap
import com.facebook.imagepipeline.request.ImageRequestBuilder
import java.io.Closeable
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

internal class ExtractorException(val code: String, message: String, cause: Throwable? = null) :
    Exception(message, cause)

/** Decoded pixels, borrowed from React Native's own image cache until closed. */
internal class LoadedImage(val bitmap: Bitmap, private val source: CloseableReference<CloseableImage>?) : Closeable {
  /** Another owner of the same pixels, which must be closed separately. */
  fun share() = LoadedImage(bitmap, source?.clone())

  override fun close() = CloseableReference.closeSafely(source)
}

internal object ImageLoader {
  /** Large enough to read small print, small enough to keep memory use reasonable. */
  private const val MAX_SIDE = 2048

  val background: Executor = Executors.newFixedThreadPool(2) { Thread(it, "text-extractor") }

  /** Loads any uri that React Native's Image accepts. Returns a function that cancels the load. */
  fun load(context: Context, uri: String, done: (Result<LoadedImage>) -> Unit): () -> Unit {
    val parsed =
        parse(context, uri)
            ?: run {
              done(Result.failure(ExtractorException("E_IMAGE", "No image found for \"$uri\"")))
              return {}
            }
    val request =
        ImageRequestBuilder.newBuilderWithSource(parsed)
            .setRotationOptions(RotationOptions.autoRotate())
            .setResizeOptions(ResizeOptions(MAX_SIDE, MAX_SIDE))
            .build()
    val source = Fresco.getImagePipeline().fetchDecodedImage(request, null)
    source.subscribe(
        object : BaseDataSubscriber<CloseableReference<CloseableImage>>() {
          override fun onNewResultImpl(data: DataSource<CloseableReference<CloseableImage>>) {
            if (!data.isFinished) return
            val reference = data.result
            done(
                runCatching { prepare(reference) }
                    .recoverCatching { throw it as? ExtractorException ?: failed(uri, it) }
            )
          }

          override fun onFailureImpl(data: DataSource<CloseableReference<CloseableImage>>) =
              done(Result.failure(failed(uri, data.failureCause)))
        },
        background,
    )
    return { source.close() }
  }

  private fun failed(uri: String, cause: Throwable?) =
      ExtractorException("E_IMAGE", "Could not load ${uri.take(200)}: ${cause?.message ?: "unknown error"}", cause)

  /** Images from require() are plain resource names in release builds. */
  private fun parse(context: Context, uri: String): Uri? {
    val parsed = Uri.parse(uri)
    if (parsed.scheme != null) return parsed
    val name = uri.lowercase(Locale.ROOT).replace("-", "_")
    val id = context.resources.getIdentifier(name, "drawable", context.packageName)
    return if (id == 0) null else Uri.parse("res:/$id")
  }

  /** Takes ownership of [reference]. */
  private fun prepare(reference: CloseableReference<CloseableImage>?): LoadedImage {
    val image = reference?.get()
    val bitmap = (image as? CloseableBitmap)?.underlyingBitmap
    if (bitmap == null) {
      CloseableReference.closeSafely(reference)
      throw ExtractorException("E_IMAGE", "This image format is not supported")
    }
    // Fresco does not always apply the camera's rotation or the size limit while decoding.
    val matrix = Matrix()
    if (image is CloseableStaticBitmap) {
      orientation(image.exifOrientation, matrix)
      if (image.rotationAngle > 0) matrix.postRotate(image.rotationAngle.toFloat())
    }
    val scale = MAX_SIDE.toFloat() / max(bitmap.width, bitmap.height)
    val tooBig = scale < 0.9f
    if (matrix.isIdentity && !tooBig) return LoadedImage(bitmap, reference)
    return try {
      val small =
          if (tooBig)
              Bitmap.createScaledBitmap(
                  bitmap,
                  max(1, (bitmap.width * scale).roundToInt()),
                  max(1, (bitmap.height * scale).roundToInt()),
                  true,
              )
          else bitmap
      LoadedImage(Bitmap.createBitmap(small, 0, 0, small.width, small.height, matrix, true), null)
    } finally {
      CloseableReference.closeSafely(reference)
    }
  }

  /** Only the mirrored orientations; Fresco reports plain rotations as an angle. */
  private fun orientation(exif: Int, matrix: Matrix) {
    when (exif) {
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
      ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
      ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(-90f); matrix.postScale(-1f, 1f) }
    }
  }
}
