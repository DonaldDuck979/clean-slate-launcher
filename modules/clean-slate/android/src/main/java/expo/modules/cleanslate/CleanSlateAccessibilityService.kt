package expo.modules.cleanslate

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.PowerManager
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import androidx.core.content.ContextCompat
import java.time.LocalTime

/** Steps out of infinite feeds, pauses long scrolling and bedtime use, and tallies screen time. */
class CleanSlateAccessibilityService : AccessibilityService() {
  private lateinit var settings: SettingsStore
  private lateinit var friction: FrictionOverlay
  private val feeds = FeedDetector()
  private val streak = ScrollStreakTracker()

  private var foreground: String? = null
  private val bedtimePasses = HashMap<String, Long>()

  private var lastLookAt = 0L
  private var lookQueued = false
  private var scrolledSinceLook = false
  private var lastBlockAt = 0L
  private var blocksInARow = 0

  private val screenReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      if (intent.action == Intent.ACTION_SCREEN_OFF) {
        streak.reset()
        friction.dismiss()
      }
      updateTally()
    }
  }
  private val everyMinute = object : Runnable {
    override fun run() {
      updateTally()
      mainHandler.postDelayed(this, 60_000)
    }
  }
  private val queuedLook = Runnable {
    lookQueued = false
    lookForFeed()
  }

  override fun onServiceConnected() {
    settings = SettingsStore(this)
    friction = FrictionOverlay(this)
    foreground = rootInActiveWindow?.packageName?.toString()
    val filter = IntentFilter().apply {
      addAction(Intent.ACTION_SCREEN_ON)
      addAction(Intent.ACTION_SCREEN_OFF)
      addAction(Intent.ACTION_USER_PRESENT)
    }
    ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    mainHandler.post(everyMinute)
    instance = this
  }

  override fun onUnbind(intent: Intent?): Boolean {
    instance = null
    mainHandler.removeCallbacks(everyMinute)
    mainHandler.removeCallbacks(queuedLook)
    runCatching { unregisterReceiver(screenReceiver) }
    friction.dismiss()
    ScreenTimeTally.setCounting(this, false)
    return super.onUnbind(intent)
  }

  override fun onInterrupt() = Unit

  override fun onAccessibilityEvent(event: AccessibilityEvent) {
    val source = event.packageName?.toString() ?: return
    if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
      onWindowChanged(source, event.className?.toString().orEmpty())
    }
    // Leave the screen alone while the user's own message or call is being placed.
    if (source == packageName || CurtainOverlayManager.isShowing || friction.pausedPackage != null) return

    val scrolled = event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED
    if (scrolled && source !in alwaysAllowed()) {
      val limit = settings.scrollLimitMinutes
      if (streak.onScroll(SystemClock.elapsedRealtime(), limit * 60_000L)) {
        pause(source, "You've been scrolling for $limit minutes.")
        return
      }
    }
    if (source in FeedDetector.PACKAGES) {
      if (scrolled && event.isVerticalMove()) scrolledSinceLook = true
      queueLook()
    }
  }

  private fun AccessibilityEvent.isVerticalMove() = scrollDeltaY != 0 || (scrollDeltaX == 0 && fromIndex > 0)

  private fun onWindowChanged(source: String, className: String) {
    // Keyboards, the notification shade and our own overlays are not a change of app.
    if (source == SYSTEM_UI || source == keyboardPackage()) return
    if (source == packageName && !className.endsWith("Activity")) return
    if (source == foreground) return
    foreground = source
    blocksInARow = 0
    updateTally()

    val paused = friction.pausedPackage
    if (paused != null && paused != source) friction.dismiss()
    if (shouldPauseForBedtime(source)) pause(source, "It's past your bedtime.")
  }

  private fun shouldPauseForBedtime(app: String): Boolean {
    if (!settings.bedtimeEnabled || CurtainOverlayManager.isShowing) return false
    if (CallSession.state.status != CallSession.Status.IDLE) return false
    val now = LocalTime.now()
    if (!Bedtime.contains(now.hour * 60 + now.minute, settings.bedtimeStart, settings.bedtimeEnd)) return false
    if (app in alwaysAllowed()) return false
    val pass = bedtimePasses[app] ?: return true
    return SystemClock.elapsedRealtime() - pass > BEDTIME_PASS_MS
  }

  /** Calls, texts, alarms, settings and the home screen are never held up. */
  private fun alwaysAllowed(): Set<String> {
    val now = SystemClock.elapsedRealtime()
    if (allowed.isEmpty() || now - allowedReadAt > 60_000) {
      allowedReadAt = now
      allowed = setOfNotNull(
        packageName, SYSTEM_UI, "android", "com.android.settings",
        "com.google.android.permissioncontroller", "com.android.permissioncontroller",
        "com.android.emergency", keyboardPackage(),
        DefaultApps.dialer(this), DefaultApps.sms(this), DefaultApps.home(this),
        packageManager.resolveActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS), 0)?.activityInfo?.packageName
      ) + CommApp.PHONE.packages + CommApp.SMS.packages + CLOCKS
    }
    return allowed
  }

  private var allowed: Set<String> = emptySet()
  private var allowedReadAt = 0L

  private fun pause(app: String, reason: String) {
    friction.show(
      app, reason,
      onContinue = {
        streak.reset()
        bedtimePasses[app] = SystemClock.elapsedRealtime()
      },
      onLeave = {
        streak.reset()
        performGlobalAction(GLOBAL_ACTION_HOME)
      }
    )
  }

  /** Looks at most every [LOOK_EVERY_MS], and always once more after the last change. */
  private fun queueLook() {
    if (lookQueued) return
    val wait = (lastLookAt + LOOK_EVERY_MS - SystemClock.elapsedRealtime()).coerceAtLeast(0)
    lookQueued = true
    mainHandler.postDelayed(queuedLook, wait)
  }

  private fun lookForFeed() {
    val now = SystemClock.elapsedRealtime()
    lastLookAt = now
    if (now - lastBlockAt < BLOCK_COOLDOWN_MS || CurtainOverlayManager.isShowing || friction.pausedPackage != null) return
    val scrolled = scrolledSinceLook
    scrolledSinceLook = false
    val root = rootInActiveWindow ?: return
    val app = root.packageName?.toString() ?: return
    if (!feeds.isInfiniteFeed(app, reader(root), scrolled, settings, now)) return

    blocksInARow = if (now - lastBlockAt < 5_000) blocksInARow + 1 else 1
    lastBlockAt = now
    // If Back keeps landing on the feed, go home instead of looping.
    performGlobalAction(if (blocksInARow > 2) GLOBAL_ACTION_HOME else GLOBAL_ACTION_BACK)
    Toast.makeText(this, "Infinite feed blocked — back to intent", Toast.LENGTH_SHORT).show()
    // Check again in case the app went quiet on the same screen.
    if (!lookQueued) {
      lookQueued = true
      mainHandler.postDelayed(queuedLook, BLOCK_COOLDOWN_MS)
    }
  }

  /** The visible window of one app, or null when that app is not on screen. */
  internal fun screenOf(app: String): ScreenReader? {
    val active = rootInActiveWindow?.takeIf { it.packageName?.toString() == app }
    val root = active ?: windows.firstNotNullOfOrNull { window ->
      window.root?.takeIf { it.packageName?.toString() == app }
    }
    return root?.let(::reader)
  }

  private fun reader(root: AccessibilityNodeInfo): ScreenReader {
    val size = resources.displayMetrics
    return ScreenReader(root, Rect(0, 0, size.widthPixels, size.heightPixels), CurtainOverlayManager.isShowing)
  }

  private fun updateTally() {
    val on = getSystemService(PowerManager::class.java).isInteractive
    val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
    ScreenTimeTally.setCounting(this, on && !locked && foreground != packageName)
  }

  private fun keyboardPackage(): String? =
    Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')

  companion object {
    @Volatile
    internal var instance: CleanSlateAccessibilityService? = null
      private set

    private const val SYSTEM_UI = "com.android.systemui"
    private const val LOOK_EVERY_MS = 300L
    private const val BLOCK_COOLDOWN_MS = 1_200L
    private const val BEDTIME_PASS_MS = 10 * 60_000L
    private val CLOCKS = setOf("com.google.android.deskclock", "com.android.deskclock", "com.sec.android.app.clockpackage")
  }
}
