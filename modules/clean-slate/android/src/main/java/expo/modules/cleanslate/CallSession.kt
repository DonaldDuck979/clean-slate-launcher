package expo.modules.cleanslate

import android.app.KeyguardManager
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat

/**
 * The current call, read from the calling app's notification. Main thread only.
 *
 * Each control tries the calling app's own notification action first, then Android's audio or
 * telecom service, and last the matching button inside the calling app, behind the curtain.
 */
internal object CallSession {
  enum class Status { IDLE, DIALING, INCOMING, ONGOING }

  data class State(
    val status: Status = Status.IDLE,
    val app: CommApp? = null,
    val packageName: String? = null,
    val caller: String = "",
    val startedAt: Long? = null,
    val muted: Boolean = false,
    val speaker: Boolean = false
  )

  private class Actions(
    val answer: PendingIntent? = null,
    val decline: PendingIntent? = null,
    val hangUp: PendingIntent? = null,
    val mute: PendingIntent? = null,
    val speaker: PendingIntent? = null,
    val open: PendingIntent? = null
  )

  var state = State()
    private set
  private var actions = Actions()
  private var notificationKey: String? = null
  private var micMutedHere = false
  private var speakerSetHere = false

  private val ANSWER = Regex("^(answer|accept)\\b", RegexOption.IGNORE_CASE)
  private val DECLINE = Regex("^(decline|reject|ignore)\\b", RegexOption.IGNORE_CASE)
  private val HANG_UP = Regex("^(hang ?up|end|end call|disconnect|leave|leave call)$", RegexOption.IGNORE_CASE)
  private val MUTE = Regex("^(un)?mute\\b", RegexOption.IGNORE_CASE)
  private val SPEAKER = Regex("^speaker", RegexOption.IGNORE_CASE)

  private const val DIAL_TIMEOUT_MS = 20_000L
  private const val END_GRACE_MS = 1_500L

  private val endCall = Runnable { appContext?.let(::finish) }
  private var appContext: Context? = null

  /** Returns true when the notification is a call, whether or not it changed anything. */
  fun onNotificationPosted(context: Context, sbn: StatusBarNotification): Boolean {
    val app = CommApp.forPackage(context, sbn.packageName) ?: return false
    val notification = sbn.notification
    val extras = notification.extras
    val found = readActions(notification)
    val callType = extras.getInt("android.callType", 0)
    val isCall = notification.category == Notification.CATEGORY_CALL ||
      callType != 0 ||
      (sbn.isOngoing && (found.answer != null || found.hangUp != null))
    if (!isCall) return false

    val incoming = callType == 1 || callType == 3 || found.answer != null
    // A "call ended" or similar notice in the call category has nothing to control.
    if (!incoming && !sbn.isOngoing && found.hangUp == null) return true

    // A second call waits its turn; the first one keeps the screen.
    val busy = state.status == Status.ONGOING && state.packageName != sbn.packageName
    if (busy) return true

    appContext = context.applicationContext
    mainHandler.removeCallbacks(endCall)

    val previous = state
    val sameCall = previous.packageName == sbn.packageName && previous.status != Status.IDLE
    val status = if (incoming) Status.INCOMING else Status.ONGOING
    val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
    val caller = if (sameCall && previous.caller.isNotBlank()) previous.caller else title

    actions = found
    notificationKey = sbn.key
    state = previous.copy(
      status = status,
      app = app,
      packageName = sbn.packageName,
      caller = caller.ifBlank { app.label },
      startedAt = when {
        status != Status.ONGOING -> null
        sameCall && previous.startedAt != null -> previous.startedAt
        else -> System.currentTimeMillis()
      },
      // Phones without an earpiece, and some video calls, start on the speaker.
      speaker = if (status == Status.ONGOING && previous.status != Status.ONGOING) {
        isOnSpeaker(context.getSystemService(AudioManager::class.java))
      } else {
        previous.speaker
      }
    )
    if (state != previous) Bus.emit(Bus.Topic.CALL)

    if (status == Status.INCOMING && !(sameCall && previous.status == Status.INCOMING)) raise(context)
    // The calling app brings its own screen forward when a call we placed connects, which can be
    // long after the curtain has gone.
    if (previous.status == Status.DIALING && status == Status.ONGOING) {
      mainHandler.postDelayed({ raise(context) }, 900)
    }
    return true
  }

  fun onNotificationRemoved(context: Context, key: String) {
    if (key != notificationKey) return
    appContext = context.applicationContext
    // Apps swap the ringing notification for an in-call one, so wait briefly for it.
    mainHandler.removeCallbacks(endCall)
    mainHandler.postDelayed(endCall, END_GRACE_MS)
  }

  fun markDialing(context: Context, app: CommApp, packageName: String, name: String) {
    if (state.status != Status.IDLE) return
    appContext = context.applicationContext
    state = State(Status.DIALING, app, packageName, name)
    Bus.emit(Bus.Topic.CALL)
    mainHandler.removeCallbacks(endCall)
    mainHandler.postDelayed(endCall, DIAL_TIMEOUT_MS)
  }

  fun answer(context: Context, done: (Boolean) -> Unit) {
    val packageName = state.packageName
    if (state.status != Status.INCOMING || packageName == null) return done(false)
    val answered = actions.answer?.fire(context) == true ||
      (state.app == CommApp.PHONE && withTelecom(context) { it.acceptRingingCall() })
    if (!answered) {
      return tapInCallApp(context, listOf("Answer", "Accept", "Answer call", "Accept call"), done)
    }
    // Answering opens the calling app. Cover it, then come back to the calm call screen.
    CurtainOverlayManager.show(context, "Connecting…", state.caller) { }
    mainHandler.postDelayed({ AppFront.bring(context) }, 1_500)
    mainHandler.postDelayed({ CurtainOverlayManager.dismiss() }, 2_000)
    done(true)
  }

  fun decline(context: Context, done: (Boolean) -> Unit) = end(
    context, actions.decline ?: actions.hangUp, listOf("Decline", "Reject", "Decline call"), done
  )

  fun hangUp(context: Context, done: (Boolean) -> Unit) = end(
    context,
    actions.hangUp ?: actions.decline,
    listOf("End call", "End", "Hang up", "Leave call", "Leave", "Disconnect"),
    done
  )

  private fun end(context: Context, action: PendingIntent?, labels: List<String>, done: (Boolean) -> Unit) {
    if (state.status == Status.IDLE) return done(false)
    val ended = action?.fire(context) == true ||
      (state.app == CommApp.PHONE && withTelecom(context) { @Suppress("DEPRECATION") it.endCall() })
    if (ended) done(true) else tapInCallApp(context, labels, done)
  }

  fun setMuted(context: Context, muted: Boolean, done: (Boolean) -> Unit) {
    if (state.muted == muted) return done(true)
    val finish = { ok: Boolean ->
      if (ok) update { it.copy(muted = muted) }
      done(ok)
    }
    if (actions.mute?.fire(context) == true) return finish(true)

    val audio = context.getSystemService(AudioManager::class.java)
    audio.isMicrophoneMute = muted
    if (audio.isMicrophoneMute == muted) {
      micMutedHere = muted
      return finish(true)
    }
    tapInCallApp(
      context,
      if (muted) listOf("Mute", "Mute microphone", "Mute mic") else listOf("Unmute", "Unmute microphone", "Mute"),
      finish
    )
  }

  fun setSpeaker(context: Context, on: Boolean, done: (Boolean) -> Unit) {
    if (state.speaker == on) return done(true)
    val finish = { ok: Boolean ->
      if (ok) update { it.copy(speaker = on) }
      done(ok)
    }
    if (actions.speaker?.fire(context) == true) return finish(true)

    val audio = context.getSystemService(AudioManager::class.java)
    routeToSpeaker(audio, on)
    // Android 12+ may ignore routing requests from an app that does not own the call, and applies
    // accepted ones asynchronously. Look before reporting success.
    mainHandler.postDelayed({
      if (isOnSpeaker(audio) == on) {
        speakerSetHere = on
        finish(true)
      } else {
        tapInCallApp(context, listOf("Speaker", "Speakerphone", "Speaker phone", "Turn on speaker", "Turn off speaker"), finish)
      }
    }, 400)
  }

  private fun routeToSpeaker(audio: AudioManager, on: Boolean) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val speaker = audio.availableCommunicationDevices
        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
      if (on && speaker != null) audio.setCommunicationDevice(speaker) else audio.clearCommunicationDevice()
    } else {
      @Suppress("DEPRECATION")
      audio.isSpeakerphoneOn = on
    }
  }

  private fun isOnSpeaker(audio: AudioManager): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      audio.communicationDevice?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
    } else {
      @Suppress("DEPRECATION")
      audio.isSpeakerphoneOn
    }

  private fun tapInCallApp(context: Context, labels: List<String>, done: (Boolean) -> Unit) {
    val packageName = state.packageName ?: return done(false)
    OutboundEngine.tapInOpenApp(context, packageName, actions.open, state.caller, labels, done)
  }

  private fun withTelecom(context: Context, action: (TelecomManager) -> Unit): Boolean {
    val allowed = ContextCompat.checkSelfPermission(
      context, android.Manifest.permission.ANSWER_PHONE_CALLS
    ) == PackageManager.PERMISSION_GRANTED
    val telecom = context.getSystemService(TelecomManager::class.java)
    if (!allowed || telecom == null) return false
    return runCatching { action(telecom) }.isSuccess
  }

  private fun raise(context: Context) {
    // On the lock screen the calling app's own full-screen ringer stays in charge.
    if (context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
    AppFront.bring(context)
  }

  private fun update(change: (State) -> State) {
    if (state.status == Status.IDLE) return
    state = change(state)
    Bus.emit(Bus.Topic.CALL)
  }

  private fun finish(context: Context) {
    mainHandler.removeCallbacks(endCall)
    val audio = context.getSystemService(AudioManager::class.java)
    // Never leave the phone's microphone muted after the call.
    if (micMutedHere) audio.isMicrophoneMute = false
    if (speakerSetHere) routeToSpeaker(audio, false)
    micMutedHere = false
    speakerSetHere = false
    actions = Actions()
    notificationKey = null
    state = State()
    Bus.emit(Bus.Topic.CALL)
  }

  private fun readActions(notification: Notification): Actions {
    val extras = notification.extras
    val buttons = notification.actions.orEmpty().filter { it.actionIntent != null }
    fun button(pattern: Regex) =
      buttons.firstOrNull { pattern.containsMatchIn(it.title?.toString()?.trim().orEmpty()) }?.actionIntent
    return Actions(
      // CallStyle notifications (Android 12+) carry these as extras.
      answer = extras.pendingIntent("android.answerIntent") ?: button(ANSWER),
      decline = extras.pendingIntent("android.declineIntent") ?: button(DECLINE),
      hangUp = extras.pendingIntent("android.hangUpIntent") ?: button(HANG_UP),
      mute = button(MUTE),
      speaker = button(SPEAKER),
      open = notification.contentIntent ?: notification.fullScreenIntent
    )
  }

  @Suppress("DEPRECATION")
  private fun Bundle.pendingIntent(key: String): PendingIntent? = getParcelable(key) as? PendingIntent
}
