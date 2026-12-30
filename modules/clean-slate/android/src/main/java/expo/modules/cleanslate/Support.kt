package expo.modules.cleanslate

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.telecom.TelecomManager
import android.util.Log
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

internal const val TAG = "CleanSlate"

internal val mainHandler = Handler(Looper.getMainLooper())

/** Runs database work off the main thread, in order. */
internal val io = Executors.newSingleThreadExecutor()

/** Lets the Android services tell the JS modules that something changed. */
internal object Bus {
  enum class Topic { INBOX, CALL }

  private val listeners = CopyOnWriteArraySet<(Topic) -> Unit>()

  fun add(listener: (Topic) -> Unit) = listeners.add(listener)
  fun remove(listener: (Topic) -> Unit) = listeners.remove(listener)
  fun emit(topic: Topic) = listeners.forEach { it(topic) }
}

/** Sends another app's notification action. Returns false when that app has withdrawn it. */
internal fun PendingIntent.fire(context: Context, fillIn: Intent? = null): Boolean {
  // Android 14+ only lets the action open a screen when the sender allows it explicitly.
  val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
    @Suppress("DEPRECATION")
    ActivityOptions.makeBasic()
      .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
      .toBundle()
  } else {
    null
  }
  return try {
    send(context, 0, fillIn, null, null, null, options)
    true
  } catch (e: PendingIntent.CanceledException) {
    Log.w(TAG, "Notification action is no longer valid", e)
    false
  }
}

internal object DefaultApps {
  fun dialer(context: Context): String? =
    context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage

  fun sms(context: Context): String? = Telephony.Sms.getDefaultSmsPackage(context)

  fun home(context: Context): String? = context.packageManager.resolveActivity(
    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
  )?.activityInfo?.packageName

  fun isHome(context: Context): Boolean = home(context) == context.packageName
}

internal fun CommApp.Companion.forPackage(context: Context, packageName: String): CommApp? =
  CommApp.entries.firstOrNull { packageName in it.packages }
    ?: when (packageName) {
      DefaultApps.dialer(context) -> CommApp.PHONE
      DefaultApps.sms(context) -> CommApp.SMS
      else -> null
    }

/** The installed package that should handle this app's messages and calls, if any. */
internal fun CommApp.installedPackage(context: Context): String? {
  val preferred = when (this) {
    CommApp.PHONE -> DefaultApps.dialer(context)
    CommApp.SMS -> DefaultApps.sms(context)
    else -> null
  }
  return preferred
    ?: packages.firstOrNull { context.packageManager.getLaunchIntentForPackage(it) != null }
}

internal object AppFront {
  const val EXTRA_RAISED = "cleanSlateRaised"

  /** Brings Clean Slate back to the front without resetting it to the home screen. */
  fun bring(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    val intent = if (DefaultApps.isHome(context)) {
      // Reuse the Home task instead of opening a second copy.
      Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setComponent(launch.component)
    } else {
      launch
    }
    intent.putExtra(EXTRA_RAISED, true)
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    start(context, intent)
  }

  fun start(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
  } catch (e: RuntimeException) {
    // ActivityNotFoundException or SecurityException.
    Log.w(TAG, "Could not open $intent", e)
    false
  }

  fun packageUri(context: Context): Uri = Uri.fromParts("package", context.packageName, null)
}
