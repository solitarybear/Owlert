package com.owlert.app.telephony

import android.telecom.Call
import android.telecom.CallScreeningService
import com.owlert.app.core.CallDecision
import com.owlert.app.data.Store

/**
 * Called by Android for every incoming call once Owlert holds the "Call screening" role
 * (Settings > Apps > Default apps > Caller ID & spam app). For calls from saved contacts it is
 * only called if Contacts permission is granted; otherwise contacts ring normally.
 *
 * Silencing happens per call (CallResponse.setSilenceCall), so the phone's own ringer and DND
 * settings are never changed, and nothing has to keep running in the background.
 */
class SleepCallScreeningService : CallScreeningService() {

  override fun onScreenCall(callDetails: Call.Details) {
    Store.init(this)

    if (callDetails.callDirection != Call.Details.DIRECTION_INCOMING) {
      respondToCall(callDetails, CallResponse.Builder().build())
      return
    }

    val number = callDetails.handle?.schemeSpecificPart
    val starred = Contacts.isStarred(this, number)
    val now = System.currentTimeMillis()

    val decision =
      runCatching {
          Store.transact { state, settings ->
            val r = Store.engine.onIncomingCall(state, settings, number, now, starred)
            r.value to r.state
          }
        }
        .getOrElse { CallDecision.Allow("Internal error, letting call through") }

    val response =
      when (decision) {
        is CallDecision.Allow -> CallResponse.Builder().build()
        is CallDecision.Silence -> CallResponse.Builder().setSilenceCall(true).build()
        CallDecision.Reject ->
          CallResponse.Builder()
            .setDisallowCall(true)
            .setRejectCall(true)
            .setSkipNotification(true)
            .build()
      }
    // Respond first: Android expects an answer within ~5 seconds.
    respondToCall(callDetails, response)

    if (decision is CallDecision.Silence && decision.smsText != null && !number.isNullOrBlank()) {
      SmsSender.send(this, number, decision.smsText)
    }
  }
}
