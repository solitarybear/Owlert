package com.owlert.app.telephony

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.owlert.app.alarm.EmergencyAlarm
import com.owlert.app.core.CallFilterEngine
import com.owlert.app.core.PhoneNumbers
import com.owlert.app.core.SmsDecision
import com.owlert.app.data.Store

/**
 * Catches emergency replies sent as **chat messages (RCS)** in Google Messages / Samsung Messages.
 *
 * RCS messages never reach apps as SMS (no SMS_RECEIVED broadcast), so [SmsReceiver] can't see
 * them. The messaging app still shows a notification, though, so we read the reply from there.
 *
 * Privacy: every notification from other apps, and every message without the keyword, is
 * dropped straight away. Nothing is stored.
 */
class ChatReplyListener : NotificationListenerService() {

  /** Message identities already handled, so notification updates don't trigger twice. */
  private val handled = ArrayDeque<String>()

  override fun onNotificationPosted(sbn: StatusBarNotification) {
    if (sbn.packageName !in MESSAGING_APPS) return
    Store.init(this)
    val settings = Store.settings.value
    if (!settings.enabled || settings.keyword.isBlank()) return

    val now = System.currentTimeMillis()
    for (msg in recentMessages(sbn.notification, now)) {
      if (!CallFilterEngine.containsKeyword(msg.text, settings.keyword)) continue
      val id = "${sbn.packageName}|${msg.sender}|${msg.time}"
      if (id in handled) continue
      remember(id)

      val number = senderNumber(msg) ?: continue
      val decision = Store.transact { state, st ->
        val r = Store.engine.onSmsReceived(state, st, number, msg.text, now)
        r.value to r.state
      }
      if (decision is SmsDecision.Wake) {
        EmergencyAlarm.wake(this, decision.displayNumber)
        decision.confirmationText?.let { SmsSender.send(this, number, it) }
      }
    }
  }

  private data class ChatMessage(val sender: String, val senderUri: String?, val text: String, val time: Long)

  /** Incoming messages in the notification from the last few minutes (the reply window). */
  private fun recentMessages(n: Notification, now: Long): List<ChatMessage> {
    val maxAge = (Store.settings.value.replyWindowMinutes + 1) * CallFilterEngine.MINUTE
    val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
    if (style != null) {
      val me = style.user.name?.toString()
      return style.messages.mapNotNull { m ->
        val person = m.person ?: return@mapNotNull null // null person = sent by you
        if (person.name?.toString() == me) return@mapNotNull null
        val text = m.text?.toString() ?: return@mapNotNull null
        val time = if (m.timestamp > 0) m.timestamp else now
        if (now - time > maxAge) return@mapNotNull null
        ChatMessage(person.name?.toString().orEmpty(), person.uri, text, time)
      }
    }
    // Plain notification: title = sender, text = message.
    val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return emptyList()
    val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return emptyList()
    val time = if (n.`when` > 0) n.`when` else now
    if (now - time > maxAge) return emptyList()
    return listOf(ChatMessage(title, null, text, time))
  }

  /**
   * The sender's phone number. Chat notifications usually show the contact name, so we match it
   * against the numbers that could send a valid reply right now (recent callers, always-ring).
   */
  private fun senderNumber(msg: ChatMessage): String? {
    msg.senderUri?.takeIf { it.startsWith("tel:") }?.let { return it.removePrefix("tel:") }
    if (looksLikeNumber(msg.sender)) return msg.sender

    val name = msg.sender.trim()
    if (name.isEmpty()) return null
    val candidates = Store.engine.replyCandidates(Store.state.value, Store.settings.value, System.currentTimeMillis())
    return candidates.firstOrNull { Contacts.nameFor(this, it)?.trim().equals(name, ignoreCase = true) }
  }

  private fun looksLikeNumber(s: String) =
    s.none { it.isLetter() } && PhoneNumbers.key(s).length >= 7

  private fun remember(id: String) {
    handled.addLast(id)
    while (handled.size > 50) handled.removeFirst()
  }

  companion object {
    val MESSAGING_APPS = setOf(
      "com.google.android.apps.messaging", // Google Messages
      "com.samsung.android.messaging", // Samsung Messages
    )
  }
}
