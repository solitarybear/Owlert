package com.owlert.app.alarm

import android.content.ContentValues
import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns

object AlarmSounds {

  /** Human-readable name of the sound, e.g. "Morning Glory". */
  fun title(context: Context, setting: String): String {
    if (setting.isBlank()) return "Phone's default alarm"
    return runCatching { RingtoneManager.getRingtone(context, Uri.parse(setting))?.getTitle(context) }
      .getOrNull()
      ?.takeIf { it.isNotBlank() } ?: "Custom sound"
  }

  /**
   * Copies an audio file the user picked into the phone's Alarms folder (MediaStore) and returns
   * its URI. A plain document URI can't be used directly: the system plays notification sounds
   * itself, and it can't read files that were only shared with this app.
   */
  fun importFile(context: Context, source: Uri): Uri? {
    val resolver = context.contentResolver
    val name =
      resolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
      } ?: "Owlert alarm"
    val mime = resolver.getType(source) ?: "audio/mpeg"

    val values =
      ContentValues().apply {
        put(MediaStore.Audio.Media.DISPLAY_NAME, name)
        put(MediaStore.Audio.Media.TITLE, name.substringBeforeLast('.'))
        put(MediaStore.Audio.Media.MIME_TYPE, mime)
        put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_ALARMS)
        put(MediaStore.Audio.Media.IS_ALARM, 1)
        put(MediaStore.Audio.Media.IS_PENDING, 1)
      }
    val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val dest = resolver.insert(collection, values) ?: return null
    return try {
      resolver.openInputStream(source)!!.use { input ->
        resolver.openOutputStream(dest)!!.use { output -> input.copyTo(output) }
      }
      resolver.update(dest, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
      dest
    } catch (e: Exception) {
      resolver.delete(dest, null, null)
      null
    }
  }
}
