package com.owlert.app.telephony

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.PhoneLookup

object Contacts {
  /** True if [number] belongs to a starred (favourite) contact. False without Contacts permission. */
  fun isStarred(context: Context, number: String?): Boolean {
    if (number.isNullOrBlank()) return false
    if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return false
    val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
    return runCatching {
      context.contentResolver.query(uri, arrayOf(PhoneLookup.STARRED), null, null, null)?.use { c ->
        while (c.moveToNext()) if (c.getInt(0) == 1) return@use true
        false
      } ?: false
    }.getOrDefault(false)
  }

  /** Contact name saved for [number], or null (also null without Contacts permission). */
  fun nameFor(context: Context, number: String?): String? {
    if (number.isNullOrBlank()) return null
    if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
    val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
    return runCatching {
      context.contentResolver.query(uri, arrayOf(PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
      }
    }.getOrNull()
  }

  /** Reads the phone number from a row returned by the system contact picker (ACTION_PICK on Phone). */
  fun numberFromPick(context: Context, pickedUri: Uri): String? =
    runCatching {
      context.contentResolver
        .query(pickedUri, arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)
        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()
}
