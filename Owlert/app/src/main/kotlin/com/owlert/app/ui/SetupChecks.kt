package com.owlert.app.ui

import android.Manifest
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.owlert.app.telephony.ChatReplyListener

/** Everything Owlert needs from the system, and how to ask for it. */
enum class SetupItem(val title: String, val why: String, val required: Boolean) {
  CALL_SCREENING(
    "Call screening role",
    "Lets Owlert silence or block each incoming call. On Samsung this is \"Caller ID & spam protection app\".",
    true,
  ),
  SMS("SMS permissions", "Send the auto-reply and read EMERGENCY replies.", true),
  NOTIFICATIONS("Notifications", "Needed to show the emergency alarm.", true),
  CHAT_REPLIES(
    "Chat replies (notification access)",
    "Catches EMERGENCY replies sent as chat messages (RCS, blue bubbles in Google Messages), which don't arrive as SMS. Owlert only looks at messaging-app notifications for the keyword.",
    false,
  ),
  DND_ACCESS("Do Not Disturb access", "Lets an emergency turn Do Not Disturb off so you actually hear it.", false),
  FULL_SCREEN("Full-screen alerts", "Shows the emergency alarm over the lock screen.", false),
  CONTACTS(
    "Contacts",
    "Screens calls from saved contacts too (otherwise contacts always ring) and lets starred contacts through.",
    false,
  ),
  BATTERY("Unrestricted battery", "Stops Samsung/One UI from putting Owlert to sleep.", false),
}

object SetupChecks {
  fun isDone(context: Context, item: SetupItem): Boolean =
    when (item) {
      SetupItem.CALL_SCREENING -> context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
      SetupItem.SMS -> granted(context, Manifest.permission.SEND_SMS) && granted(context, Manifest.permission.RECEIVE_SMS)
      SetupItem.NOTIFICATIONS ->
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || granted(context, Manifest.permission.POST_NOTIFICATIONS)
      SetupItem.CHAT_REPLIES -> NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
      SetupItem.DND_ACCESS -> context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
      SetupItem.FULL_SCREEN ->
        Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
          context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
      SetupItem.CONTACTS -> granted(context, Manifest.permission.READ_CONTACTS)
      SetupItem.BATTERY -> context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    }

  /** Runtime permissions for items granted through the permission dialog. */
  fun runtimePermissions(item: SetupItem): Array<String>? =
    when (item) {
      SetupItem.SMS -> arrayOf(Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS)
      SetupItem.NOTIFICATIONS ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else null
      SetupItem.CONTACTS -> arrayOf(Manifest.permission.READ_CONTACTS)
      else -> null
    }

  /** Intent for items granted on a system screen. */
  fun settingsIntent(context: Context, item: SetupItem): Intent? {
    val pkg = Uri.fromParts("package", context.packageName, null)
    return when (item) {
      SetupItem.CALL_SCREENING ->
        context.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
      SetupItem.CHAT_REPLIES ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
          Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(
              Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
              ComponentName(context, ChatReplyListener::class.java).flattenToString(),
            )
        else Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
      SetupItem.DND_ACCESS -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
      SetupItem.FULL_SCREEN ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
          Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg)
        else null
      @Suppress("BatteryLife")
      SetupItem.BATTERY -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)
      else -> null
    }
  }

  fun appInfoIntent(context: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

  private fun granted(context: Context, permission: String) =
    context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
}
