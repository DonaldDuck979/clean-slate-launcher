package expo.modules.cleanslate

import android.content.Context
import android.graphics.Color
import android.provider.Settings
import android.text.InputType
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import androidx.core.widget.doAfterTextChanged

/** The 5-second pause that asks for one sentence of intent. Main thread only. */
internal class FrictionOverlay(private val service: Context) {
  private var root: LinearLayout? = null
  private val manager = service.getSystemService(WindowManager::class.java)
  private var countdown: Runnable? = null

  /** The app that is paused, or null when nothing is showing. */
  var pausedPackage: String? = null
    private set

  fun show(packageName: String, reason: String, onContinue: () -> Unit, onLeave: () -> Unit) {
    if (root != null) return
    var secondsLeft = PAUSE_SECONDS

    val intent = EditText(service).apply {
      hint = "In one sentence, what are you here to do?"
      setHintTextColor(Color.parseColor("#8A8883"))
      setTextColor(Color.parseColor("#E8E6E1"))
      setBackgroundColor(Color.parseColor("#141414"))
      textSize = 17f
      inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
      imeOptions = EditorInfo.IME_ACTION_DONE
      val pad = CurtainOverlayManager.dp(service, 16)
      setPadding(pad, pad, pad, pad)
    }
    val next = button("Continue", "#E8E6E1")
    val leave = button("Leave", "#E8E6E1")

    fun refresh() {
      val answered = intent.text.trim().length >= MIN_ANSWER
      next.isEnabled = secondsLeft == 0 && answered
      next.alpha = if (next.isEnabled) 1f else 0.4f
      next.text = if (secondsLeft > 0) "Continue in $secondsLeft" else "Continue"
    }

    val content = object : LinearLayout(service) {
      override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP) leave.performClick()
        return true
      }
    }.apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER
      setBackgroundColor(Color.BLACK)
      val pad = CurtainOverlayManager.dp(service, 28)
      setPadding(pad, pad, pad, pad)
      addView(CurtainOverlayManager.line(service, "Pause", 30f, "#E8E6E1"))
      addView(CurtainOverlayManager.line(service, reason, 16f, "#8A8883"))
      addView(intent, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
        topMargin = CurtainOverlayManager.dp(service, 28)
        bottomMargin = CurtainOverlayManager.dp(service, 20)
      })
      addView(next)
      addView(leave)
    }

    next.setOnClickListener {
      dismiss()
      onContinue()
    }
    leave.setOnClickListener {
      dismiss()
      onLeave()
    }
    intent.doAfterTextChanged { refresh() }
    refresh()

    // Focusable, so the keyboard works. Without "Display over other apps" the accessibility
    // service can still draw its own overlay type.
    val type = if (Settings.canDrawOverlays(service)) {
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
      WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
    }
    val params = CurtainOverlayManager.overlayParams(type, 0).apply {
      flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
      @Suppress("DEPRECATION")
      softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
    }
    try {
      manager.addView(content, params)
    } catch (e: RuntimeException) {
      Log.w(TAG, "Could not show the pause", e)
      return
    }
    root = content
    pausedPackage = packageName

    countdown = object : Runnable {
      override fun run() {
        secondsLeft--
        refresh()
        if (secondsLeft > 0) mainHandler.postDelayed(this, 1_000)
      }
    }.also { mainHandler.postDelayed(it, 1_000) }
  }

  fun dismiss() {
    countdown?.let(mainHandler::removeCallbacks)
    countdown = null
    root?.let { shown -> runCatching { manager.removeView(shown) } }
    root = null
    pausedPackage = null
  }

  private fun button(label: String, color: String) = Button(service, null, android.R.attr.borderlessButtonStyle).apply {
    text = label
    isAllCaps = false
    textSize = 18f
    setTextColor(Color.parseColor(color))
  }

  private companion object {
    const val PAUSE_SECONDS = 5
    const val MIN_ANSWER = 3
  }
}
