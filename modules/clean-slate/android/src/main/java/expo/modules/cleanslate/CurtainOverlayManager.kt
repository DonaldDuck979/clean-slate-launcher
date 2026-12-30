package expo.modules.cleanslate

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The matte-black cover shown while Clean Slate works in another app on the user's behalf.
 *
 * It is only raised by something the user just tapped, always says what is happening, can be
 * cancelled with a tap, and removes itself after [MAX_VISIBLE_MS] whatever happens.
 * Main thread only.
 */
internal object CurtainOverlayManager {
  private const val MAX_VISIBLE_MS = 30_000L

  private var view: View? = null
  private var windowManager: WindowManager? = null
  private val timeout = Runnable { dismiss() }

  val isShowing: Boolean get() = view != null

  /** Returns false when "Display over other apps" is not allowed. */
  @SuppressLint("ClickableViewAccessibility")
  fun show(context: Context, title: String, detail: String, onCancel: () -> Unit): Boolean {
    dismiss()
    if (!Settings.canDrawOverlays(context)) return false
    val app = context.applicationContext
    val content = LinearLayout(app).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER
      setBackgroundColor(Color.BLACK)
      addView(line(app, title, 26f, "#E8E6E1"))
      addView(line(app, detail, 16f, "#8A8883"))
      addView(line(app, "Tap to cancel", 14f, "#8A8883").apply { setPadding(0, dp(app, 48), 0, 0) })
      setOnClickListener {
        dismiss()
        onCancel()
      }
    }
    // Not focusable, so the app underneath stays the active window and its buttons can be found.
    val params = overlayParams(
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
    )
    val manager = app.getSystemService(WindowManager::class.java)
    return try {
      manager.addView(content, params)
      view = content
      windowManager = manager
      mainHandler.postDelayed(timeout, MAX_VISIBLE_MS)
      true
    } catch (e: RuntimeException) {
      Log.w(TAG, "Could not show the curtain", e)
      false
    }
  }

  fun dismiss() {
    mainHandler.removeCallbacks(timeout)
    view?.let { shown -> runCatching { windowManager?.removeView(shown) } }
    view = null
    windowManager = null
  }

  fun overlayParams(type: Int, extraFlags: Int) = WindowManager.LayoutParams(
    ViewGroup.LayoutParams.MATCH_PARENT,
    ViewGroup.LayoutParams.MATCH_PARENT,
    type,
    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
      WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or extraFlags,
    PixelFormat.OPAQUE
  ).apply {
    layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    } else {
      WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
  }

  fun line(context: Context, text: String, sizeSp: Float, color: String) = TextView(context).apply {
    this.text = text
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    setTextColor(Color.parseColor(color))
    typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    gravity = Gravity.CENTER
    setPadding(dp(context, 32), dp(context, 6), dp(context, 32), dp(context, 6))
  }

  fun dp(context: Context, value: Int): Int =
    (value * context.resources.displayMetrics.density).toInt()
}
