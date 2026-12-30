package expo.modules.cleanslate

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/** What the home screen and the setup checklist need to know about the phone. */
internal object LauncherQueries {
  val PHONE_PERMISSIONS = arrayOf(
    android.Manifest.permission.CALL_PHONE,
    android.Manifest.permission.ANSWER_PHONE_CALLS
  )

  fun apps(context: Context): List<Map<String, String>> {
    val pm = context.packageManager
    val launchers = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(launchers, 0)
      .filter { it.activityInfo.packageName != context.packageName }
      .distinctBy { it.activityInfo.packageName }
      .map { mapOf("packageName" to it.activityInfo.packageName, "label" to it.loadLabel(pm).toString()) }
      .sortedBy { it.getValue("label").lowercase() }
  }

  fun launch(context: Context, packageName: String): Boolean {
    val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
    return AppFront.start(context, intent)
  }

  fun battery(context: Context): Map<String, Any> {
    val status = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = status?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = status?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    return mapOf(
      "percent" to if (level < 0 || scale <= 0) -1 else level * 100 / scale,
      "charging" to ((status?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0)
    )
  }

  fun permissions(context: Context): Map<String, Boolean> {
    val service = ComponentName(context, CleanSlateAccessibilityService::class.java)
    val enabled = Settings.Secure.getString(
      context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ).orEmpty().split(':').mapNotNull(ComponentName::unflattenFromString)
    return mapOf(
      "launcher" to DefaultApps.isHome(context),
      "accessibility" to (service in enabled),
      "notifications" to context.getSystemService(NotificationManager::class.java)
        .isNotificationListenerAccessGranted(CleanSlateNotificationListener.component(context)),
      "overlay" to Settings.canDrawOverlays(context),
      "phone" to PHONE_PERMISSIONS.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
      }
    )
  }

  /** Opens the most specific settings screen this phone has, falling back to a broader one. */
  fun openSettings(context: Context, name: String): Boolean {
    val candidates = when (name) {
      "launcher" -> listOf(
        Intent(Settings.ACTION_HOME_SETTINGS),
        Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
      )
      "accessibility" -> listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
      "notifications" -> listOfNotNull(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
            CleanSlateNotificationListener.component(context).flattenToString()
          )
        } else {
          null
        },
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
      )
      "overlay" -> listOf(
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, AppFront.packageUri(context)),
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
      )
      "appInfo" -> listOf(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, AppFront.packageUri(context)))
      else -> throw IllegalArgumentException("Unknown settings screen: $name")
    }
    return candidates.any { AppFront.start(context, it) }
  }
}
