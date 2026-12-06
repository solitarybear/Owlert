package com.owlert.app.alarm

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.Log
import com.owlert.app.data.Store

/**
 * Plays the emergency alarm itself, on loop, like an alarm clock.
 *
 * Why not just a notification sound: Android plays only one notification sound at a time, so the
 * messaging app's "new message" sound (often the reply that triggered the alarm) cut the alarm
 * off after a second. A foreground service with its own player can't be interrupted that way.
 */
class AlarmSoundService : Service() {
  private var player: MediaPlayer? = null
  private val handler = Handler(Looper.getMainLooper())
  private val autoStop = Runnable { stopSelf() }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopSelf()
      return START_NOT_STICKY
    }
    val number = intent?.getStringExtra(EmergencyAlarm.EXTRA_NUMBER).orEmpty()
    val notification = EmergencyAlarm.buildNotification(this, number, EmergencyAlarm.ensureSilentChannel(this))
    try {
      startForeground(EmergencyAlarm.NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
    } catch (e: Exception) {
      Log.w(TAG, "Foreground start refused; falling back to the notification sound", e)
      EmergencyAlarm.notifyWithSound(this, number)
      stopSelf()
      return START_NOT_STICKY
    }
    startSound()
    handler.removeCallbacks(autoStop)
    handler.postDelayed(autoStop, MAX_RING_MS)
    return START_NOT_STICKY
  }

  private fun startSound() {
    if (player?.isPlaying == true) return
    val attrs = AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_ALARM)
      .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
      .build()
    val chosen = EmergencyAlarm.soundUri(Store.settings.value.alarmSoundUri)
    val fallback = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
    player = listOfNotNull(chosen, fallback).firstNotNullOfOrNull { uri -> tryPlay(uri, attrs) }

    getSystemService(VibratorManager::class.java)?.defaultVibrator?.vibrate(
      VibrationEffect.createWaveform(longArrayOf(0, 800, 400, 800, 400), 0)
    )
  }

  private fun tryPlay(uri: Uri, attrs: AudioAttributes): MediaPlayer? =
    runCatching {
      MediaPlayer().apply {
        setAudioAttributes(attrs)
        setDataSource(this@AlarmSoundService, uri)
        isLooping = true
        prepare()
        start()
      }
    }.onFailure { Log.w(TAG, "Couldn't play $uri", it) }.getOrNull()

  override fun onDestroy() {
    handler.removeCallbacks(autoStop)
    player?.runCatching { stop(); release() }
    player = null
    getSystemService(VibratorManager::class.java)?.defaultVibrator?.cancel()
    stopForeground(STOP_FOREGROUND_REMOVE)
    super.onDestroy()
  }

  companion object {
    private const val TAG = "Owlert"
    const val ACTION_STOP = "com.owlert.app.STOP_ALARM"
    /** Ring at most this long if nobody reacts. */
    private const val MAX_RING_MS = 10 * 60_000L
  }
}
