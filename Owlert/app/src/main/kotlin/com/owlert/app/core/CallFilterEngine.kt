package com.owlert.app.core

import java.time.ZoneId

/** What to do with an incoming call. */
sealed interface CallDecision {
  data class Allow(val reason: String) : CallDecision

  /** Let it ring silently (it goes to voicemail); optionally text the caller. */
  data class Silence(val smsText: String?) : CallDecision

  /** Blocked number: reject the call. */
  data object Reject : CallDecision
}

/** What to do with an incoming SMS. */
sealed interface SmsDecision {
  data object Ignore : SmsDecision

  data class Wake(val displayNumber: String, val confirmationText: String?) : SmsDecision
}

data class Result<out T>(val value: T, val state: AppState)

/**
 * All the call/SMS rules live here as pure functions over [AppState], so they can be unit
 * tested without a phone. Android glue code persists the returned state.
 *
 * Flow (see idea.md):
 *  - call during sleep hours -> silenced + auto-SMS, a "pending" entry starts
 *  - caller texts the keyword within the reply window -> phone wakes, caller gets a pass
 *  - no reply in time -> +1 strike; at maxStrikes the number is blocked
 */
class CallFilterEngine(private val zone: ZoneId = ZoneId.systemDefault()) {

  /** Turns expired pending calls (no emergency reply in time) into strikes. */
  fun settle(state: AppState, settings: Settings, now: Long): AppState {
    val windowMs = settings.replyWindowMinutes.toLong() * MINUTE
    val (expired, stillPending) = state.pending.partition { now >= it.callAt + windowMs }
    if (expired.isEmpty()) return state.copy(emergencyPasses = state.emergencyPasses.filterValues { it > now })

    var callers = state.callers
    val events = mutableListOf<LogEvent>()
    for (p in expired.sortedBy { it.callAt }) {
      val rec = callers[p.key] ?: CallerRecord(p.key, p.displayNumber)
      val strikes = rec.strikes + 1
      val nowBlocked = !rec.blocked && strikes >= settings.maxStrikes
      callers = callers + (p.key to rec.copy(strikes = strikes, blocked = rec.blocked || nowBlocked))
      val at = p.callAt + windowMs
      events += LogEvent(at, p.displayNumber, EventType.STRIKE, "No emergency reply. Strike $strikes/${settings.maxStrikes}")
      if (nowBlocked) events += LogEvent(at, p.displayNumber, EventType.BLOCKED, "Blocked after $strikes strikes")
    }
    return state
      .copy(
        callers = callers,
        pending = stillPending,
        emergencyPasses = state.emergencyPasses.filterValues { it > now },
      )
      .withEvents(events)
  }

  fun onIncomingCall(
    state0: AppState,
    settings: Settings,
    rawNumber: String?,
    now: Long,
    isStarredContact: Boolean,
  ): Result<CallDecision> {
    if (!settings.enabled) return Result(CallDecision.Allow("Owlert is off"), state0)

    val state = settle(state0, settings, now)
    val key = PhoneNumbers.key(rawNumber)
    val display = rawNumber?.takeIf { it.isNotBlank() } ?: "Unknown"
    val inSleep = SleepWindow.isActive(settings, now, zone)

    fun allow(reason: String, log: Boolean = inSleep): Result<CallDecision> =
      Result(
        CallDecision.Allow(reason),
        if (log) state.withEvents(listOf(LogEvent(now, display, EventType.ALLOWED, reason))) else state,
      )

    if (key.isEmpty()) {
      // Hidden number: we can't text back, so just keep it quiet during sleep hours.
      if (!inSleep) return allow("Outside sleep hours")
      return Result(
        CallDecision.Silence(smsText = null),
        state.withEvents(listOf(LogEvent(now, display, EventType.SILENCED, "Hidden number, silenced (no SMS possible)"))),
      )
    }

    state.alwaysRingReason(key)?.let { return allow(it) }
    if ((state.emergencyPasses[key] ?: 0L) > now) return allow("Emergency pass active", log = true)

    val rec = state.callers[key] ?: CallerRecord(key, display)
    if (rec.blocked && (inSleep || settings.blockAllDay)) {
      val updated = state.callers + (key to rec.copy(displayNumber = display, lastCallAt = now))
      return Result(
        CallDecision.Reject,
        state.copy(callers = updated).withEvents(listOf(LogEvent(now, display, EventType.REJECTED_BLOCKED, "Blocked number rejected"))),
      )
    }

    if (!inSleep) return allow("Outside sleep hours")
    if (isStarredContact && settings.allowStarredContacts) return allow("Starred contact")

    // Silence + maybe auto-reply.
    val cooldownMs = settings.smsCooldownMinutes.toLong() * MINUTE
    val sendSms = rec.lastAutoReplyAt == 0L || now - rec.lastAutoReplyAt >= cooldownMs
    val newRec =
      rec.copy(displayNumber = display, lastCallAt = now, lastAutoReplyAt = if (sendSms) now else rec.lastAutoReplyAt)

    // Several calls inside one reply window count as one attempt (one possible strike).
    val windowMs = settings.replyWindowMinutes.toLong() * MINUTE
    val alreadyPending = state.pending.any { it.key == key && now < it.callAt + windowMs }
    val pending = if (alreadyPending) state.pending else state.pending + PendingCall(key, display, now)

    val events = mutableListOf(LogEvent(now, display, EventType.SILENCED, "Call silenced (strikes: ${rec.strikes}/${settings.maxStrikes})"))
    if (sendSms) events += LogEvent(now, display, EventType.AUTO_REPLY_SENT, "Auto-reply sent")

    return Result(
      CallDecision.Silence(if (sendSms) settings.renderAutoReply() else null),
      state.copy(callers = state.callers + (key to newRec), pending = pending).withEvents(events),
    )
  }

  fun onSmsReceived(state0: AppState, settings: Settings, rawNumber: String?, body: String, now: Long): Result<SmsDecision> {
    if (!settings.enabled || settings.keyword.isBlank()) return Result(SmsDecision.Ignore, state0)
    if (!containsKeyword(body, settings.keyword)) return Result(SmsDecision.Ignore, state0)

    val state = settle(state0, settings, now)
    val key = PhoneNumbers.key(rawNumber)
    val display = rawNumber?.takeIf { it.isNotBlank() } ?: "Unknown"
    if (key.isEmpty()) return Result(SmsDecision.Ignore, state)

    // The same reply can reach us twice (as an SMS and as the messaging app's notification),
    // and people often send the keyword more than once. Don't wake twice for one emergency.
    val passUntil0 = state.emergencyPasses[key]
    if (passUntil0 != null) {
      val grantedAt = passUntil0 - settings.emergencyPassMinutes.toLong() * MINUTE
      if (now - grantedAt in 0 until DUPLICATE_REPLY_MS) return Result(SmsDecision.Ignore, state)
    }

    val rec = state.callers[key]
    if (rec?.blocked == true) {
      return Result(
        SmsDecision.Ignore,
        state.withEvents(listOf(LogEvent(now, display, EventType.EMERGENCY_IGNORED, "Ignored: number is blocked"))),
      )
    }

    val hasPending = state.pending.any { it.key == key }
    if (!hasPending && !state.isAllowlisted(key)) {
      return Result(
        SmsDecision.Ignore,
        state.withEvents(
          listOf(LogEvent(now, display, EventType.EMERGENCY_IGNORED, "Ignored: no silenced call from this number in the last ${settings.replyWindowMinutes} min"))
        ),
      )
    }

    val passUntil = now + settings.emergencyPassMinutes.toLong() * MINUTE
    val newState =
      state
        .copy(
          pending = state.pending.filterNot { it.key == key },
          emergencyPasses = state.emergencyPasses + (key to passUntil),
        )
        .withEvents(listOf(LogEvent(now, display, EventType.EMERGENCY, "Emergency reply: waking you up. Their calls ring for ${settings.emergencyPassMinutes} min")))
    return Result(
      SmsDecision.Wake(display, if (settings.sendWakeConfirmation) DEFAULT_WAKE_CONFIRMATION else null),
      newState,
    )
  }

  // ---- Manual actions from the UI ----

  fun resetCaller(state: AppState, key: String, now: Long): AppState {
    val rec = state.callers[key] ?: return state
    return state
      .copy(callers = state.callers + (key to rec.copy(strikes = 0, blocked = false)), pending = state.pending.filterNot { it.key == key })
      .withEvents(listOf(LogEvent(now, rec.displayNumber, EventType.UNBLOCKED, "Strikes reset by you")))
  }

  fun blockCaller(state: AppState, key: String, settings: Settings, now: Long): AppState {
    val rec = state.callers[key] ?: return state
    return state
      .copy(callers = state.callers + (key to rec.copy(blocked = true, strikes = maxOf(rec.strikes, settings.maxStrikes))))
      .withEvents(listOf(LogEvent(now, rec.displayNumber, EventType.BLOCKED, "Blocked by you")))
  }

  fun forgetCaller(state: AppState, key: String): AppState =
    state.copy(
      callers = state.callers - key,
      pending = state.pending.filterNot { it.key == key },
      emergencyPasses = state.emergencyPasses - key,
    )

  fun addToAllowlist(state: AppState, number: String): AppState {
    val key = PhoneNumbers.key(number)
    if (key.isEmpty() || state.isOnAlwaysRingList(key)) return state
    return state.copy(allowlist = state.allowlist + number.trim())
  }

  fun removeFromAllowlist(state: AppState, number: String): AppState = state.copy(allowlist = state.allowlist - number)

  // ---- Groups ----

  fun createGroup(state: AppState, name: String, id: String = "g" + System.nanoTime().toString(36)): AppState {
    val clean = name.trim()
    if (clean.isEmpty() || state.groups.any { it.name.equals(clean, ignoreCase = true) }) return state
    return state.copy(groups = state.groups + CallerGroup(id, clean))
  }

  fun renameGroup(state: AppState, id: String, name: String): AppState {
    val clean = name.trim()
    if (clean.isEmpty() || state.groups.any { it.id != id && it.name.equals(clean, ignoreCase = true) }) return state
    return state.updateGroup(id) { it.copy(name = clean) }
  }

  fun deleteGroup(state: AppState, id: String): AppState = state.copy(groups = state.groups.filterNot { it.id == id })

  fun setGroupAlwaysRing(state: AppState, id: String, on: Boolean): AppState = state.updateGroup(id) { it.copy(alwaysRing = on) }

  /** Adds numbers to a group, skipping blanks and numbers already in it (in any format). */
  fun addToGroup(state: AppState, id: String, numbers: List<String>): AppState =
    state.updateGroup(id) { g ->
      var list = g.numbers
      for (n in numbers.map { it.trim() }) {
        val key = PhoneNumbers.key(n)
        if (key.length >= 3 && list.none { PhoneNumbers.key(it) == key }) list = list + n
      }
      g.copy(numbers = list)
    }

  fun removeFromGroup(state: AppState, id: String, number: String): AppState =
    state.updateGroup(id) { it.copy(numbers = it.numbers - number) }

  private fun AppState.updateGroup(id: String, f: (CallerGroup) -> CallerGroup): AppState =
    copy(groups = groups.map { if (it.id == id) f(it) else it })

  private fun AppState.withEvents(events: List<LogEvent>): AppState =
    if (events.isEmpty()) this else copy(log = (events.sortedByDescending { it.time } + log).take(AppState.MAX_LOG))

  /**
   * Numbers that could send a valid emergency reply right now: callers waiting for a reply,
   * the always-ring list and always-ring groups. Chat (RCS) replies only show the sender's
   * contact name, so the app matches that name against these numbers.
   */
  fun replyCandidates(state0: AppState, settings: Settings, now: Long): List<String> {
    val state = settle(state0, settings, now)
    return (state.pending.map { it.displayNumber } +
        state.allowlist +
        state.groups.filter { it.alwaysRing }.flatMap { it.numbers })
      .filter { PhoneNumbers.key(it).isNotEmpty() }
      .distinctBy { PhoneNumbers.key(it) }
  }

  companion object {
    const val MINUTE = 60_000L
    const val DUPLICATE_REPLY_MS = 2 * MINUTE

    /** Whole-word, case-insensitive match, so "emergency!" counts but "nonemergency" doesn't. */
    fun containsKeyword(body: String, keyword: String): Boolean =
      Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(keyword.trim()) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
        .containsMatchIn(body)
  }
}
