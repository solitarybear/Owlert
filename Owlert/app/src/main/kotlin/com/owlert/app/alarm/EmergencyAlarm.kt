package com.owlert.app.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.util.Log
import com.owlert.app.R
import com.owlert.app.data.Store

/**
 * Wakes the user up after a valid emergency reply:
 *  1. turns Do Not Disturb off (if Owlert has DND access),
 *  2. puts the ringer in normal mode at max volume so the caller's next call rings loudly,
 *  3. shows an alarm notification that repeats its sound until dismissed and opens a
 *     full-screen alert over the lock screen.
 */
object EmergencyAlarm {
  private const val TAG = "Owlert"
  private const val CHANNEL_PREFIX = "emergency_alarm_"
  private const val SILENT_CHANNEL = "emergency_visual"
  const val NOTIFICATION_ID = 911
  const val EXTRA_NUMBER = "number"

  /** The sound to play: the user's pick, else the default alarm, else the default ringtone. */
  fun soundUri(setting: String): Uri =
    setting.takeIf { it.isNotBlank() }?.let(Uri::parse)
      ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
      ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

  /**
   * A channel's sound can't be changed after it's created, so each sound gets its own channel
   * id; old ones are deleted. Returns the channel id to post on.
   */
  fun ensureChannel(context: Context, soundSetting: String = Store.settings.value.alarmSoundUri): String {
    val nm = context.getSystemService(NotificationManager::class.java)
    val id = CHANNEL_PREFIX + Integer.toHexString(soundSetting.hashCode())
    nm.notificationChannels
      .filter { it.id.startsWith(CHANNEL_PREFIX) && it.id != id }
      .forEach { nm.deleteNotificationChannel(it.id) }
    if (nm.getNotificationChannel(id) != null) return id

    val channel =
      NotificationChannel(id, "Emergency wake-up", NotificationManager.IMPORTANCE_HIGH).apply {
        description = "Rings loudly when a caller replies with your emergency keyword"
        setSound(
          soundUri(soundSetting),
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build(),
        )
        enableVibration(true)
        vibrationPattern = longArrayOf(0, 800, 400, 800, 400, 800)
        setBypassDnd(true)
        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
      }
    nm.createNotificationChannel(channel)
    return id
  }

  fun wake(context: Context, number: String) {
    val nm = context.getSystemService(NotificationManager::class.java)
    val audio = context.getSystemService(AudioManager::class.java)

    if (nm.isNotificationPolicyAccessGranted) {
      runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) }
        .onFailure { Log.w(TAG, "Couldn't turn off DND", it) }
    }
    runCatching { audio.ringerMode = AudioManager.RINGER_MODE_NORMAL }.onFailure { Log.w(TAG, "ringer mode", it) }
    for (stream in intArrayOf(AudioManager.STREAM_RING, AudioManager.STREAM_ALARM, AudioManager.STREAM_NOTIFICATION)) {
      runCatching { audio.setStreamVolume(stream, audio.getStreamMaxVolume(stream), 0) }
        .onFailure { Log.w(TAG, "volume $stream", it) }
    }

    // Preferred: our own looping player in a foreground service (can't be cut off by other
    // notification sounds). Android may refuse to start it from the background; then fall back.
    val started = runCatching {
      context.startForegroundService(Intent(context, AlarmSoundService::class.java).putExtra(EXTRA_NUMBER, number))
    }.onFailure { Log.w(TAG, "Alarm service refused; using notification sound", it) }.isSuccess
    if (!started) notifyWithSound(context, number)
  }

  /** Fallback: alarm notification that plays and repeats its own sound. */
  fun notifyWithSound(context: Context, number: String) {
    val nm = context.getSystemService(NotificationManager::class.java)
    val channelId = ensureChannel(context)
    nm.cancel(NOTIFICATION_ID) // so a repeat (e.g. a test) plays the sound again
    nm.notify(NOTIFICATION_ID, buildNotification(context, number, channelId))
  }

  /** Channel for the alarm notification while [AlarmSoundService] plays the sound itself. */
  fun ensureSilentChannel(context: Context): String {
    val nm = context.getSystemService(NotificationManager::class.java)
    if (nm.getNotificationChannel(SILENT_CHANNEL) == null) {
      nm.createNotificationChannel(
        NotificationChannel(SILENT_CHANNEL, "Emergency alarm screen", NotificationManager.IMPORTANCE_HIGH).apply {
          description = "Shows the emergency alarm while Owlert plays the alarm sound"
          setSound(null, null)
          enableVibration(false)
          setBypassDnd(true)
          lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
      )
    }
    return SILENT_CHANNEL
  }

  fun stop(context: Context) {
    runCatching { context.stopService(Intent(context, AlarmSoundService::class.java)) }
    context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
  }

  fun buildNotification(context: Context, number: String, channelId: String): Notification {
    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    val fullScreen =
      PendingIntent.getActivity(
        context,
        0,
        Intent(context, AlarmActivity::class.java)
          .putExtra(EXTRA_NUMBER, number)
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        flags,
      )
    val callBack =
      PendingIntent.getActivity(
        context,
        1,
        Intent(context, AlarmActivity::class.java)
          .setAction(AlarmActivity.ACTION_CALL_BACK)
          .putExtra(EXTRA_NUMBER, number)
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        flags,
      )
    val stop =
      PendingIntent.getBroadcast(context, 2, Intent(context, AlarmStopReceiver::class.java), flags)

    val notification =
      Notification.Builder(context, channelId)
        .setSmallIcon(R.drawable.ic_stat_alarm)
        .setContentTitle("EMERGENCY from $number")
        .setContentText("They replied with your emergency keyword. Their calls will ring now.")
        .setCategory(Notification.CATEGORY_ALARM)
        .setVisibility(Notification.VISIBILITY_PUBLIC)
        .setFullScreenIntent(fullScreen, true)
        .setContentIntent(fullScreen)
        .setDeleteIntent(stop)
        .setOngoing(true)
        .addAction(Notification.Action.Builder(null, "Call back", callBack).build())
        .addAction(Notification.Action.Builder(null, "Stop alarm", stop).build())
        .build()
    // Repeat the alarm sound until the user reacts.
    notification.flags = notification.flags or Notification.FLAG_INSISTENT
    return notification
  }
}
