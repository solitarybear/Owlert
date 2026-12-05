package com.owlert.app.telephony

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.owlert.app.alarm.EmergencyAlarm
import com.owlert.app.core.SmsDecision
import com.owlert.app.data.Store

/** Listens for "EMERGENCY" replies from callers that were just silenced. */
class SmsReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
    Store.init(context)
    if (!Store.settings.value.enabled) return

    val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
    // A long SMS arrives in several parts; join them per sender.
    val bySender =
      messages
        .filterNotNull()
        .groupBy { it.originatingAddress.orEmpty() }
        .mapValues { (_, parts) -> parts.joinToString("") { it.messageBody.orEmpty() } }

    val now = System.currentTimeMillis()
    for ((sender, body) in bySender) {
      val decision = Store.transact { state, settings ->
        val r = Store.engine.onSmsReceived(state, settings, sender, body, now)
        r.value to r.state
      }
      if (decision is SmsDecision.Wake) {
        EmergencyAlarm.wake(context, decision.displayNumber)
        decision.confirmationText?.let { SmsSender.send(context, sender, it) }
      }
    }
  }
}
