package expo.modules.cleanslate

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Starts a message or voice call in another app: opens its deep link behind the curtain, then has
 * the accessibility service press the button. Main thread only.
 *
 * Before typing, sending or calling it checks that the right person's chat is on screen. When it
 * cannot confirm that, it presses nothing and leaves the app open for the user to finish.
 */
internal object OutboundEngine {
  enum class Outcome {
    /** Sent, or the call was started. */
    DONE,

    /** The app is open and the user has to finish there. */
    MANUAL,

    /** Nothing was opened. */
    FAILED
  }

  data class Request(
    val call: Boolean,
    val app: CommApp,
    val name: String,
    val handle: String,
    val text: String
  )

  private sealed interface Step {
    /** The person's name or number is showing in the top [area] of the screen. */
    class Recipient(val name: String, val handle: String, val area: Float) : Step

    /** The message box already contains the text, which the deep link filled in. */
    class Draft(val text: String) : Step
    class Type(val text: String) : Step
    class Tap(val labels: List<String>, val ids: List<String> = emptyList(), val optional: Boolean = false) : Step
    class Send(val text: String, val labels: List<String>, val ids: List<String> = emptyList()) : Step
  }

  private class Plan(val intent: Intent, val packageName: String, val steps: List<Step>)

  private class Run(
    val packageName: String,
    val steps: List<Step>,
    val done: (Boolean) -> Unit
  ) {
    var index = 0
    var stepStartedAt = SystemClock.uptimeMillis()
  }

  private const val POLL_MS = 250L

  /** Covers the other app starting from cold, which can take a while on older phones. */
  private const val OPEN_TIMEOUT_MS = 15_000L
  private const val STEP_TIMEOUT_MS = 6_000L
  private const val OPTIONAL_TIMEOUT_MS = 1_500L
  private const val CALL_START_TIMEOUT_MS = 5_000L

  private var run: Run? = null
  private val poll = Runnable { tick() }

  private val SEND = listOf("Send", "Send message", "Send SMS", "Send encrypted message", "Send end-to-end encrypted message")
  private val CALL = listOf("Voice call", "Audio call", "Start voice call", "Start audio call", "Start a voice call", "Call")

  fun start(context: Context, request: Request, done: (Outcome, String?) -> Unit) {
    if (run != null) return done(Outcome.FAILED, "Still finishing the last one.")
    val packageName = request.app.installedPackage(context)
      ?: return done(Outcome.FAILED, "${request.app.label} isn't installed.")
    val plan = plan(context, request, packageName)
      ?: return done(Outcome.FAILED, "That ${request.app.label} contact detail doesn't look right.")

    if (request.call && request.app == CommApp.PHONE && isEmergency(context, request.handle)) {
      // Never put anything between the user and an emergency call.
      val opened = AppFront.start(context, dial(request.handle))
      return done(if (opened) Outcome.MANUAL else Outcome.FAILED, null)
    }

    val service = CleanSlateAccessibilityService.instance
    val automated = service != null || plan.steps.isEmpty()
    if (automated) {
      val verb = if (request.call) "Calling" else "Messaging"
      CurtainOverlayManager.show(
        context, "Connecting…", "$verb ${request.name} on ${request.app.label}"
      ) {
        AppFront.bring(context)
        // Once the button is pressed the result has been reported and there is nothing to cancel.
        if (run != null) {
          stop()
          done(Outcome.FAILED, "Cancelled.")
        }
      }
    }
    if (!AppFront.start(context, plan.intent)) {
      CurtainOverlayManager.dismiss()
      return done(Outcome.FAILED, "${request.app.label} couldn't be opened.")
    }
    if (!automated) {
      return done(Outcome.MANUAL, "Turn on the Accessibility Service to finish this automatically.")
    }

    begin(plan.packageName, plan.steps) { ok ->
      if (!ok) {
        CurtainOverlayManager.dismiss()
        val stopped = if (request.call) "no call was placed" else "nothing was sent"
        done(Outcome.MANUAL, "Couldn't confirm the right chat or button, so $stopped. Finish in ${request.app.label}.")
        return@begin
      }
      if (request.call) {
        CallSession.markDialing(context, request.app, plan.packageName, request.name)
        returnOnceCallStarts(context, SystemClock.uptimeMillis() + CALL_START_TIMEOUT_MS)
      } else {
        comeBack(context)
      }
      done(Outcome.DONE, null)
    }
  }

  /**
   * The calling app opens its own call screen at some point after the tap. Coming back before that
   * would leave its screen on top, so wait for its call notification.
   */
  private fun returnOnceCallStarts(context: Context, deadline: Long) {
    if (CallSession.state.status == CallSession.Status.ONGOING || SystemClock.uptimeMillis() > deadline) {
      comeBack(context)
    } else {
      mainHandler.postDelayed({ returnOnceCallStarts(context, deadline) }, POLL_MS)
    }
  }

  /** Gives the app a moment to act on the tap before covering it with Clean Slate. */
  private fun comeBack(context: Context) {
    mainHandler.postDelayed({ AppFront.bring(context) }, 900)
    mainHandler.postDelayed({ CurtainOverlayManager.dismiss() }, 1_400)
  }

  /** Opens an app that is already in a call and presses one of its buttons. */
  fun tapInOpenApp(
    context: Context,
    packageName: String,
    open: PendingIntent?,
    detail: String,
    labels: List<String>,
    done: (Boolean) -> Unit
  ) {
    if (run != null || open == null || CleanSlateAccessibilityService.instance == null) return done(false)
    CurtainOverlayManager.show(context, "One moment…", detail) {
      AppFront.bring(context)
      if (run != null) {
        stop()
        done(false)
      }
    }
    if (!open.fire(context)) {
      CurtainOverlayManager.dismiss()
      return done(false)
    }
    begin(packageName, listOf(Step.Tap(labels))) { ok ->
      mainHandler.postDelayed({ AppFront.bring(context) }, 300)
      mainHandler.postDelayed({ CurtainOverlayManager.dismiss() }, 800)
      done(ok)
    }
  }

  private fun begin(packageName: String, steps: List<Step>, done: (Boolean) -> Unit) {
    run = Run(packageName, steps, done)
    mainHandler.postDelayed(poll, POLL_MS)
  }

  private fun stop() {
    mainHandler.removeCallbacks(poll)
    run = null
  }

  private fun tick() {
    val current = run ?: return
    val step = current.steps.getOrNull(current.index)
    if (step == null) {
      stop()
      current.done(true)
      return
    }
    val service = CleanSlateAccessibilityService.instance
    val finished = service?.screenOf(current.packageName)?.let { perform(step, it, current.packageName) } ?: false
    val waited = SystemClock.uptimeMillis() - current.stepStartedAt
    // Never logs names, numbers or message text.
    Log.d(TAG, "${current.packageName} step ${current.index} (${step.javaClass.simpleName}) done=$finished after ${waited}ms")
    val skip = step is Step.Tap && step.optional && waited > OPTIONAL_TIMEOUT_MS
    when {
      finished || skip -> {
        current.index++
        current.stepStartedAt = SystemClock.uptimeMillis()
      }
      waited > (if (current.index == 0) OPEN_TIMEOUT_MS else STEP_TIMEOUT_MS) -> {
        stop()
        current.done(false)
        return
      }
    }
    mainHandler.postDelayed(poll, POLL_MS)
  }

  private fun perform(step: Step, screen: ScreenReader, packageName: String): Boolean = when (step) {
    is Step.Recipient -> screen.showsPerson(step.name, step.handle, step.area)
    is Step.Draft -> screen.messageBox()?.text?.toString()?.trim() == step.text.trim()
    is Step.Type -> screen.messageBox()?.let { screen.type(it, step.text) } ?: false
    is Step.Tap -> screen.tap(step.labels, step.ids.map { "$packageName:id/$it" })
    is Step.Send -> {
      // Only press send while the box holds exactly this message.
      val box = screen.messageBox()
      box?.text?.toString()?.trim() == step.text.trim() &&
        (screen.tap(step.labels, step.ids.map { "$packageName:id/$it" }) || screen.pressEnter(box))
    }
  }

  private fun plan(context: Context, r: Request, packageName: String): Plan? {
    val digits = r.handle.filter(Char::isDigit)
    fun view(uri: String) = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(packageName)

    /** Chat screens show the name in the header; profile screens show it further down. */
    fun chat(area: Float = 0.25f) = Step.Recipient(r.name, r.handle, area)
    fun typeAndSend() = listOf(Step.Type(r.text), Step.Send(r.text, SEND))
    fun callSteps() = listOf(Step.Tap(CALL), Step.Tap(listOf("Call", "Start call"), optional = true))

    return when (r.app) {
      CommApp.PHONE -> {
        if (!r.call || digits.isEmpty()) return null
        val number = Uri.fromParts("tel", r.handle.trim(), null)
        val canCall = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
          PackageManager.PERMISSION_GRANTED
        if (canCall) {
          Plan(Intent(Intent.ACTION_CALL, number), packageName, emptyList())
        } else {
          Plan(
            dial(r.handle), packageName,
            listOf(
              Step.Recipient(r.name, r.handle, 1f),
              Step.Tap(listOf("Call", "Dial", "Voice call"), listOf("dialpad_floating_action_button"))
            )
          )
        }
      }
      CommApp.SMS -> {
        if (r.call || digits.isEmpty()) return null
        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", r.handle.trim(), null))
          .setPackage(packageName).putExtra("sms_body", r.text)
        Plan(intent, packageName, listOf(Step.Draft(r.text), Step.Send(r.text, SEND)))
      }
      CommApp.WHATSAPP -> {
        if (digits.length < 7) return null
        if (r.call) {
          Plan(view("whatsapp://send?phone=$digits"), packageName, listOf(chat()) + callSteps())
        } else {
          Plan(
            view("whatsapp://send?phone=$digits&text=${Uri.encode(r.text)}"), packageName,
            listOf(Step.Draft(r.text), Step.Send(r.text, SEND, listOf("send")))
          )
        }
      }
      CommApp.DISCORD -> {
        // A direct-message channel ID, or a pasted https://discord.com/channels/@me/<id> link.
        val channel = Regex("\\d{15,22}").findAll(r.handle).lastOrNull()?.value ?: return null
        Plan(
          view("discord://-/channels/@me/$channel"), packageName,
          listOf(chat()) + if (r.call) callSteps() else typeAndSend()
        )
      }
      CommApp.SNAPCHAT -> {
        val user = username(r.handle) ?: return null
        val action = if (r.call) callSteps()
        else listOf(Step.Tap(listOf("Chat", "Send Chat"))) + chat() + typeAndSend()
        Plan(view("snapchat://add/$user"), packageName, listOf(chat(0.6f)) + action)
      }
      CommApp.MESSENGER -> {
        val user = username(r.handle) ?: return null
        val link = if (user.all(Char::isDigit)) "fb-messenger://user-thread/$user" else "https://m.me/$user"
        Plan(view(link), packageName, listOf(chat()) + if (r.call) callSteps() else typeAndSend())
      }
      CommApp.INSTAGRAM -> {
        if (r.call) return null
        val user = username(r.handle) ?: return null
        Plan(view("https://ig.me/m/$user"), packageName, listOf(chat()) + typeAndSend())
      }
    }
  }

  /** Accepts "name", "@name" or a pasted profile link. */
  private fun username(handle: String): String? =
    handle.trim().trimEnd('/').substringAfterLast('/').removePrefix("@").substringBefore('?')
      .takeIf { Regex("[A-Za-z0-9._-]{2,64}").matches(it) }

  private fun dial(number: String) = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number.trim(), null))

  private fun isEmergency(context: Context, number: String): Boolean {
    val short = number.filter(Char::isDigit)
    if (short in setOf("112", "911", "999", "000", "988")) return true
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return false
    return runCatching {
      context.getSystemService(TelephonyManager::class.java).isEmergencyNumber(number)
    }.getOrDefault(false)
  }
}
