package com.owlert.app.core

/** Placeholders that can be used inside [Settings.autoReplyMessage]. */
const val KEYWORD_PLACEHOLDER = "{keyword}"
const val MINUTES_PLACEHOLDER = "{minutes}"

const val DEFAULT_AUTO_REPLY =
  "I'm asleep and my phone is on silent. If this is an emergency, reply " +
    "$KEYWORD_PLACEHOLDER within $MINUTES_PLACEHOLDER min and my phone will ring loudly. " +
    "Otherwise I'll get back to you in the morning."

const val DEFAULT_WAKE_CONFIRMATION = "Got it, waking them up now. Please call again in a minute."

/** User-configurable rules. Times are minutes after midnight (0..1439), local time. */
data class Settings(
  val enabled: Boolean = false,
  val sleepStartMinute: Int = 22 * 60,
  val sleepEndMinute: Int = 7 * 60,
  val keyword: String = "EMERGENCY",
  val autoReplyMessage: String = DEFAULT_AUTO_REPLY,
  /** How long a caller has to text the keyword back before the call counts as a strike. */
  val replyWindowMinutes: Int = 2,
  /** Strikes at which a number is blocked. */
  val maxStrikes: Int = 3,
  /** After a valid emergency reply, that caller's calls ring through for this long. */
  val emergencyPassMinutes: Int = 15,
  /** Don't send the auto-reply SMS to the same number more often than this. */
  val smsCooldownMinutes: Int = 10,
  /** Starred (favourite) contacts always ring. Needs the Contacts permission. */
  val allowStarredContacts: Boolean = true,
  /** Reject blocked numbers all day, not only during sleep hours. */
  val blockAllDay: Boolean = false,
  /** Text the caller back when their emergency reply wakes you up. */
  val sendWakeConfirmation: Boolean = true,
  /** content:// URI of the emergency alarm sound; empty = phone's default alarm. */
  val alarmSoundUri: String = "",
) {
  fun renderAutoReply(): String =
    autoReplyMessage
      .replace(KEYWORD_PLACEHOLDER, keyword)
      .replace(MINUTES_PLACEHOLDER, replyWindowMinutes.toString())
}

/** Per-number history. [key] is the normalized number (see [PhoneNumbers.key]). */
data class CallerRecord(
  val key: String,
  val displayNumber: String,
  val strikes: Int = 0,
  val blocked: Boolean = false,
  val lastCallAt: Long = 0L,
  val lastAutoReplyAt: Long = 0L,
)

/** A silenced call waiting for an emergency reply. */
data class PendingCall(val key: String, val displayNumber: String, val callAt: Long)

enum class EventType {
  SILENCED,
  AUTO_REPLY_SENT,
  ALLOWED,
  REJECTED_BLOCKED,
  EMERGENCY,
  EMERGENCY_IGNORED,
  STRIKE,
  BLOCKED,
  UNBLOCKED,
  ERROR,
}

data class LogEvent(val time: Long, val displayNumber: String, val type: EventType, val detail: String)

/** A named set of numbers (Family, Friends, Work...). With [alwaysRing] on, members are never silenced. */
data class CallerGroup(
  val id: String,
  val name: String,
  val numbers: List<String> = emptyList(),
  val alwaysRing: Boolean = false,
) {
  fun contains(key: String): Boolean = numbers.any { PhoneNumbers.key(it) == key }
}

val DEFAULT_GROUPS =
  listOf(
    CallerGroup("family", "Family"),
    CallerGroup("friends", "Friends"),
    CallerGroup("work", "Work"),
  )

data class AppState(
  val callers: Map<String, CallerRecord> = emptyMap(),
  val pending: List<PendingCall> = emptyList(),
  /** key -> time (millis) the emergency pass expires. */
  val emergencyPasses: Map<String, Long> = emptyMap(),
  /** Numbers that always ring, stored as typed by the user. */
  val allowlist: List<String> = emptyList(),
  /** Newest first. */
  val log: List<LogEvent> = emptyList(),
  val groups: List<CallerGroup> = DEFAULT_GROUPS,
) {
  /** On the personal "Always ring" list (not counting groups). */
  fun isOnAlwaysRingList(key: String): Boolean = allowlist.any { PhoneNumbers.key(it) == key }

  /** Why this number always rings, or null if it doesn't. */
  fun alwaysRingReason(key: String): String? {
    if (key.isEmpty()) return null
    if (isOnAlwaysRingList(key)) return "On your always-ring list"
    val groupNames = groups.filter { it.alwaysRing && it.contains(key) }.map { it.name }
    return if (groupNames.isEmpty()) null else "In group ${groupNames.joinToString(", ")}"
  }

  /** Always rings, either from the personal list or an always-ring group. */
  fun isAllowlisted(key: String): Boolean = alwaysRingReason(key) != null

  companion object {
    const val MAX_LOG = 300
  }
}
