package com.owlert.app.telephony

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.util.Log
import com.owlert.app.core.EventType
import com.owlert.app.data.Store

object SmsSender {
  private const val TAG = "Owlert"

  fun send(context: Context, number: String, text: String) {
    if (context.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
      Store.log(number, EventType.ERROR, "Couldn't text back: SMS permission not granted")
      return
    }
    try {
      @Suppress("DEPRECATION")
      val sms =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(SmsManager::class.java)
        else SmsManager.getDefault()
      val parts = sms.divideMessage(text)
      if (parts.size > 1) sms.sendMultipartTextMessage(number, null, parts, null, null)
      else sms.sendTextMessage(number, null, text, null, null)
    } catch (e: Exception) {
      Log.e(TAG, "SMS to $number failed", e)
      Store.log(number, EventType.ERROR, "Couldn't text back: ${e.message ?: e.javaClass.simpleName}")
    }
  }
}
