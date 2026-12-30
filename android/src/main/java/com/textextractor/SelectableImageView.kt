package com.textextractor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.view.ActionMode
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.WritableMap
import com.facebook.react.uimanager.ThemedReactContext
import com.facebook.react.uimanager.UIManagerHelper
import com.facebook.react.uimanager.events.Event
import com.facebook.react.uimanager.events.NativeGestureUtil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Shows an image and lets the user select, copy and tap the text inside it. */
class SelectableImageView(private val reactContext: ThemedReactContext) : View(reactContext) {
  private enum class Handle { START, END }

  private var uri: String? = null
  /** Null to detect it. */
  private var script: Script? = null
  private var resizeMode = "contain"
  private var textSelectable = true
  private var links = true

  private var image: LoadedImage? = null
  private var cancelLoad: (() -> Unit)? = null
  /** Bumped for every new image, so late results for an old one are ignored. */
  private var generation = 0

  private var layout: TextLayout? = null
  private var first = -1
  private var last = -1
  private var dragged: Handle? = null
  private var menu: ActionMode? = null
  private var downX = 0f
  private var downY = 0f
  private var moved = false

  private val toView = Matrix()
  private val toImage = Matrix()
  private val dp = resources.displayMetrics.density
  private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
  private val knobRadius = 8 * dp
  private val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG)
  private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val path = Path()

  private val hasSelection
    get() = first >= 0

  init {
    setSelectionColor(null)
  }

  fun setUri(value: String?) {
    if (value == uri) return
    uri = value
    val current = ++generation
    cancelLoad?.invoke()
    cancelLoad = null
    clearSelection()
    image?.close()
    image = null
    layout = null
    invalidate()
    if (value.isNullOrEmpty()) return
    cancelLoad =
        ImageLoader.load(context, value) { result ->
          result.onFailure { error -> MAIN.post { if (current == generation) emitError(error) } }
          result.onSuccess { loaded ->
            MAIN.post {
              if (current != generation) return@post loaded.close()
              image = loaded
              place()
              invalidate()
              readText(value, loaded, current)
            }
          }
        }
  }

  fun setScript(value: String?) {
    val next = Script.of(value)
    if (next == script) return
    script = next
    // Read the image again. Before the first image there is nothing to do.
    val current = uri ?: return
    setUri(null)
    setUri(current)
  }

  private fun readText(uri: String, loaded: LoadedImage, current: Int) =
      Recognizer.read(context, uri, script, loaded) { result ->
        MAIN.post {
          if (current != generation) return@post
          result.fold(
              {
                layout = it
                emit("topTextExtracted") { putString("text", it.text) }
              },
              ::emitError,
          )
        }
      }

  fun setResizeMode(value: String) {
    resizeMode = value
    place()
    invalidate()
  }

  fun setTextSelectable(value: Boolean) {
    textSelectable = value
    if (!value) clearSelection()
  }

  fun setLinksEnabled(value: Boolean) {
    links = value
  }

  fun setSelectionColor(value: Int?) {
    val color = value ?: DEFAULT_COLOR
    knobPaint.color = color or (0xFF shl 24)
    highlightPaint.color = (color and 0xFFFFFF) or (0x59 shl 24)
    invalidate()
  }

  // Drawing

  private fun place() {
    val bitmap = image?.bitmap ?: return
    if (width == 0 || height == 0) return
    var sx = width.toFloat() / bitmap.width
    var sy = height.toFloat() / bitmap.height
    if (resizeMode != "stretch") {
      sx = if (resizeMode == "cover") max(sx, sy) else min(sx, sy)
      sy = sx
    }
    toView.setScale(sx, sy)
    toView.postTranslate((width - bitmap.width * sx) / 2, (height - bitmap.height * sy) / 2)
    toView.invert(toImage)
  }

  override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
    super.onSizeChanged(w, h, oldw, oldh)
    place()
    menu?.invalidateContentRect()
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    val bitmap = image?.bitmap ?: return
    canvas.save()
    canvas.clipRect(0, 0, width, height)
    canvas.drawBitmap(bitmap, toView, imagePaint)
    val shapes = if (hasSelection) layout?.highlight(first, last) else null
    if (!shapes.isNullOrEmpty()) {
      path.rewind()
      for (shape in shapes) {
        shape.points.map(::toView).forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
        path.close()
      }
      canvas.drawPath(path, highlightPaint)
      for (handle in Handle.entries) knob(handle)?.let { canvas.drawCircle(it.x, it.y, knobRadius, knobPaint) }
    }
    canvas.restore()
  }

  private fun map(matrix: Matrix, x: Float, y: Float) = floatArrayOf(x, y).let { matrix.mapPoints(it); Point(it[0], it[1]) }

  private fun toView(p: Point) = map(toView, p.x, p.y)

  /** Where a handle is drawn, kept inside the view so it can always be reached. */
  private fun knob(handle: Handle): Point? {
    val shapes = layout?.highlight(first, last) ?: return null
    if (shapes.isEmpty()) return null
    val p = toView(if (handle == Handle.START) shapes.first().bottomLeft else shapes.last().bottomRight)
    return Point(clamp(p.x, width), clamp(p.y + knobRadius, height))
  }

  private fun clamp(value: Float, size: Int) = max(knobRadius, min(size - knobRadius, value))

  // Touch

  private fun glyphAt(x: Float, y: Float, reach: Float): Int {
    val page = layout ?: return -1
    val scale = toImage.mapRadius(1f)
    return page.glyphAt(map(toImage, x, y), if (reach == Float.MAX_VALUE) reach else reach * scale)
  }

  private fun linkAt(x: Float, y: Float): Link? {
    if (!links) return null
    val glyph = glyphAt(x, y, 10 * dp)
    return if (glyph < 0) null else layout?.linkAt(glyph)
  }

  private val gestures =
      GestureDetector(
          context,
          object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true

            override fun onLongPress(e: MotionEvent) {
              if (!textSelectable) return
              val glyph = glyphAt(e.x, e.y, TEXT_REACH * dp)
              if (glyph < 0) return
              takeGesture(e)
              performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
              dragged = Handle.END
              layout?.wordAt(glyph)?.let { select(it.first, it.last) }
            }

            override fun onSingleTapUp(e: MotionEvent): Boolean {
              if (hasSelection) {
                clearSelection()
                return true
              }
              val link = linkAt(e.x, e.y) ?: return false
              playSoundEffect(android.view.SoundEffectConstants.CLICK)
              open(link)
              return true
            }
          },
      )

  private fun open(link: Link) =
      emit("topLinkPress") {
        putString("type", link.type)
        putString("text", link.text)
        putString("url", link.url)
      }

  /** Stops scroll views and React Native pressables around this view from using the same touch. */
  private fun takeGesture(e: MotionEvent) {
    parent?.requestDisallowInterceptTouchEvent(true)
    NativeGestureUtil.notifyNativeGestureStarted(this, e)
  }

  private fun handleAt(x: Float, y: Float): Handle? {
    if (!hasSelection) return null
    return Handle.entries
        .mapNotNull { h -> knob(h)?.let { h to hypot(x - it.x, y - it.y) } }
        .filter { it.second < 26 * dp }
        .minByOrNull { it.second }
        ?.first
  }

  @android.annotation.SuppressLint("ClickableViewAccessibility")
  override fun onTouchEvent(event: MotionEvent): Boolean {
    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
      downX = event.x
      downY = event.y
      moved = false
      dragged = handleAt(event.x, event.y)
      if (dragged != null) {
        takeGesture(event)
        return true
      }
      val onLink = linkAt(event.x, event.y) != null
      if (hasSelection || onLink) NativeGestureUtil.notifyNativeGestureStarted(this, event)
      // A Pressable around this view would otherwise take the touch before a long press is noticed.
      if (onLink || (textSelectable && glyphAt(event.x, event.y, TEXT_REACH * dp) >= 0)) {
        parent?.requestDisallowInterceptTouchEvent(true)
      }
    } else if (event.actionMasked == MotionEvent.ACTION_MOVE && dragged == null && !moved) {
      // Moving before the long press means scrolling, so hand the touch back.
      if (hypot(event.x - downX, event.y - downY) >= touchSlop) {
        moved = true
        parent?.requestDisallowInterceptTouchEvent(false)
      }
    }
    if (dragged != null && hasSelection) {
      when (event.actionMasked) {
        MotionEvent.ACTION_MOVE -> drag(event)
        MotionEvent.ACTION_UP,
        MotionEvent.ACTION_CANCEL -> {
          dragged = null
          val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
          gestures.onTouchEvent(cancel)
          cancel.recycle()
          NativeGestureUtil.notifyNativeGestureEnded(this, event)
          showMenu()
        }
      }
      return true
    }
    gestures.onTouchEvent(event)
    return true
  }

  private fun drag(event: MotionEvent) {
    // A resting finger jitters; only a real drag may change the selection.
    if (!moved && hypot(event.x - downX, event.y - downY) < touchSlop) return
    moved = true
    menu?.hide(200)
    val glyph = glyphAt(event.x, event.y - 12 * dp, Float.MAX_VALUE)
    if (glyph < 0) return
    if (dragged == Handle.START) select(min(glyph, last), last) else select(first, max(glyph, first))
  }

  // Selection

  private fun select(from: Int, to: Int) {
    if (from == first && to == last) return
    first = from
    last = to
    invalidate()
    emit("topSelectionChange") { putString("text", selectedText()) }
  }

  private fun selectedText() = layout?.textBetween(first, last).orEmpty()

  private fun selectedLink() = if (links && hasSelection) layout?.linkIn(first, last) else null

  private fun clearSelection() {
    menu?.finish()
    menu = null
    dragged = null
    if (!hasSelection) return
    first = -1
    last = -1
    invalidate()
    emit("topSelectionChange") { putString("text", "") }
  }

  private fun showMenu() {
    val open = menu
    if (open != null) {
      open.hide(0)
      open.invalidate()
      open.invalidateContentRect()
      return
    }
    menu = startActionMode(menuCallback, ActionMode.TYPE_FLOATING)
  }

  private val menuCallback =
      object : ActionMode.Callback2() {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
          menu.add(Menu.NONE, android.R.id.copy, 0, android.R.string.copy)
          menu.add(Menu.NONE, OPEN, 1, "Open")
          menu.add(Menu.NONE, android.R.id.selectAll, 2, android.R.string.selectAll)
          return true
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
          menu.findItem(OPEN).isVisible = selectedLink() != null
          return true
        }

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
          if (item.itemId == android.R.id.selectAll) {
            select(0, (layout?.glyphs?.size ?: 0) - 1)
            mode.invalidate()
            mode.invalidateContentRect()
            return true
          }
          if (item.itemId == OPEN) {
            selectedLink()?.let(::open)
            clearSelection()
            return true
          }
          val text = selectedText()
          val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
          clipboard.setPrimaryClip(ClipData.newPlainText(null, text))
          emit("topTextCopied") { putString("text", text) }
          clearSelection()
          return true
        }

        override fun onDestroyActionMode(mode: ActionMode) {
          // Closed by the system, for example with the back button.
          if (menu === mode) {
            menu = null
            clearSelection()
          }
        }

        override fun onGetContentRect(mode: ActionMode, view: View, out: Rect) {
          val points = layout?.highlight(first, last).orEmpty().flatMap { it.points }.map(::toView)
          if (points.isEmpty()) return
          val box = RectF(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x }, points.maxOf { it.y } + 3 * knobRadius)
          box.intersect(0f, 0f, width.toFloat(), height.toFloat())
          box.roundOut(out)
        }
      }

  // Events

  private fun emitError(error: Throwable) =
      emit("topExtractError") {
        putString("code", (error as? ExtractorException)?.code ?: "E_TEXT")
        putString("message", error.message ?: "Could not read text")
      }

  private fun emit(name: String, fill: WritableMap.() -> Unit) {
    val data = Arguments.createMap().apply(fill)
    UIManagerHelper.getEventDispatcherForReactTag(reactContext, id)
        ?.dispatchEvent(ViewEvent(UIManagerHelper.getSurfaceId(this), id, name, data))
  }

  private class ViewEvent(surface: Int, view: Int, private val name: String, private val data: WritableMap) :
      Event<ViewEvent>(surface, view) {
    override fun getEventName() = name

    override fun canCoalesce() = false

    override fun getEventData() = data
  }

  private companion object {
    /** Menu item id; the others use Android's own. */
    const val OPEN = 1

    /** How far from a line a touch still counts as on it, in dp. */
    const val TEXT_REACH = 20
    const val DEFAULT_COLOR = 0xFF2F7BF6.toInt()
    val MAIN = android.os.Handler(android.os.Looper.getMainLooper())
  }
}
