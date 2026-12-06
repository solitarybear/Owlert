package com.owlert.app.core

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallFilterEngineTest {
  private val zone: ZoneId = ZoneOffset.UTC
  private val engine = CallFilterEngine(zone)
  private val settings = Settings(enabled = true) // 22:00–07:00, 2 min window, 3 strikes
  private val caller = "+91 98765 43210"
  private val min = CallFilterEngine.MINUTE

  private fun at(hour: Int, minute: Int = 0, day: Int = 1): Long =
    LocalDateTime.of(2026, 1, day, hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()

  private fun call(state: AppState, now: Long, number: String = caller, starred: Boolean = false) =
    engine.onIncomingCall(state, settings, number, now, starred)

  @Test
  fun sleepWindow_crossesMidnight() {
    assertTrue(SleepWindow.contains(22 * 60, 7 * 60, 23 * 60))
    assertTrue(SleepWindow.contains(22 * 60, 7 * 60, 0))
    assertTrue(SleepWindow.contains(22 * 60, 7 * 60, 6 * 60 + 59))
    assertFalse(SleepWindow.contains(22 * 60, 7 * 60, 7 * 60))
    assertFalse(SleepWindow.contains(22 * 60, 7 * 60, 12 * 60))
    assertTrue(SleepWindow.contains(1 * 60, 5 * 60, 3 * 60))
    assertFalse(SleepWindow.contains(1 * 60, 5 * 60, 6 * 60))
    assertTrue(SleepWindow.contains(0, 0, 12 * 60)) // same start/end = all day
  }

  @Test
  fun phoneKey_matchesDifferentFormats() {
    assertEquals("9876543210", PhoneNumbers.key("+91 98765-43210"))
    assertEquals("9876543210", PhoneNumbers.key("098765 43210"))
    assertEquals("9876543210", PhoneNumbers.key("9876543210"))
    assertEquals("", PhoneNumbers.key(null))
  }

  @Test
  fun keyword_wholeWordCaseInsensitive() {
    assertTrue(CallFilterEngine.containsKeyword("emergency!", "EMERGENCY"))
    assertTrue(CallFilterEngine.containsKeyword("It's an Emergency please", "EMERGENCY"))
    assertFalse(CallFilterEngine.containsKeyword("nonemergency", "EMERGENCY"))
    assertFalse(CallFilterEngine.containsKeyword("call me", "EMERGENCY"))
  }

  @Test
  fun disabled_allowsEverything() {
    val r = engine.onIncomingCall(AppState(), settings.copy(enabled = false), caller, at(23), false)
    assertTrue(r.value is CallDecision.Allow)
  }

  @Test
  fun daytimeCall_isAllowed() {
    val r = call(AppState(), at(12))
    assertTrue(r.value is CallDecision.Allow)
    assertTrue(r.state.pending.isEmpty())
  }

  @Test
  fun nightCall_isSilencedWithAutoReply() {
    val r = call(AppState(), at(23))
    val d = r.value as CallDecision.Silence
    assertNotNull(d.smsText)
    assertTrue(d.smsText!!.contains("EMERGENCY"))
    assertTrue(d.smsText.contains("2 min"))
    assertEquals(1, r.state.pending.size)
  }

  @Test
  fun starredContact_ringsAtNight() {
    assertTrue(call(AppState(), at(23), starred = true).value is CallDecision.Allow)
  }

  @Test
  fun allowlistedNumber_ringsAtNight() {
    val s = engine.addToAllowlist(AppState(), "9876543210")
    assertTrue(call(s, at(23)).value is CallDecision.Allow)
  }

  @Test
  fun noReply_addsStrike_andThreeStrikesBlocks() {
    var s = AppState()
    // Three separate attempts, each > reply window apart, no replies.
    s = call(s, at(23, 0)).state
    s = call(s, at(23, 30)).state
    assertEquals(1, s.callers.getValue("9876543210").strikes)
    s = call(s, at(23, 59)).state
    assertEquals(2, s.callers.getValue("9876543210").strikes)
    s = engine.settle(s, settings, at(23, 59) + 3 * min)
    val rec = s.callers.getValue("9876543210")
    assertEquals(3, rec.strikes)
    assertTrue(rec.blocked)
    // Next night-time call is rejected.
    assertEquals(CallDecision.Reject, call(s, at(1, 0, day = 2)).value)
    // Daytime calls still ring unless blockAllDay.
    assertTrue(call(s, at(12, 0, day = 2)).value is CallDecision.Allow)
    val allDay = engine.onIncomingCall(s, settings.copy(blockAllDay = true), caller, at(12, 0, day = 2), false)
    assertEquals(CallDecision.Reject, allDay.value)
  }

  @Test
  fun rapidRepeatCalls_countAsOneAttempt_andSmsIsRateLimited() {
    var s = AppState()
    val r1 = call(s, at(23, 0)); s = r1.state
    val r2 = call(s, at(23, 1)); s = r2.state
    assertNotNull((r1.value as CallDecision.Silence).smsText)
    assertNull((r2.value as CallDecision.Silence).smsText) // cooldown
    assertEquals(1, s.pending.size)
    s = engine.settle(s, settings, at(23, 10))
    assertEquals(1, s.callers.getValue("9876543210").strikes)
  }

  @Test
  fun emergencyReply_wakes_noStrike_andNextCallRings() {
    var s = call(AppState(), at(23, 0)).state
    val sms = engine.onSmsReceived(s, settings, "+919876543210", "EMERGENCY", at(23, 1))
    assertTrue(sms.value is SmsDecision.Wake)
    s = sms.state
    assertTrue(s.pending.isEmpty())
    val next = call(s, at(23, 2))
    assertTrue(next.value is CallDecision.Allow)
    s = engine.settle(next.state, settings, at(23, 30))
    assertEquals(0, s.callers.getValue("9876543210").strikes)
  }

  @Test
  fun sameReplyTwice_wakesOnlyOnce() {
    // A chat reply can arrive both as SMS and as the messaging app's notification.
    var s = call(AppState(), at(23, 0)).state
    val first = engine.onSmsReceived(s, settings, caller, "EMERGENCY", at(23, 1))
    assertTrue(first.value is SmsDecision.Wake)
    s = first.state
    val again = engine.onSmsReceived(s, settings, caller, "EMERGENCY", at(23, 1) + 5_000)
    assertEquals(SmsDecision.Ignore, again.value)
    assertEquals(s.log.size, again.state.log.size) // silent: no "ignored" noise in the log
  }

  @Test
  fun alwaysRingPerson_canWakeAgainLater() {
    var s = engine.addToAllowlist(AppState(), caller)
    s = engine.onSmsReceived(s, settings, caller, "EMERGENCY", at(23, 0)).state
    assertEquals(SmsDecision.Ignore, engine.onSmsReceived(s, settings, caller, "EMERGENCY", at(23, 1)).value)
    assertTrue(engine.onSmsReceived(s, settings, caller, "EMERGENCY", at(23, 30)).value is SmsDecision.Wake)
  }

  @Test
  fun replyCandidates_recentCallersAndAlwaysRing() {
    var s = call(AppState(), at(23, 0)).state
    s = engine.addToAllowlist(s, "011 2345 6789")
    s = engine.addToGroup(s, "family", listOf("9123456780"))
    assertEquals(listOf(caller, "011 2345 6789"), engine.replyCandidates(s, settings, at(23, 1)))
    s = engine.setGroupAlwaysRing(s, "family", true)
    assertEquals(3, engine.replyCandidates(s, settings, at(23, 1)).size)
    // After the reply window the caller is no longer a candidate.
    assertEquals(2, engine.replyCandidates(s, settings, at(23, 10)).size)
  }

  @Test
  fun lateEmergencyReply_isIgnored_andStrikeStays() {
    val s = call(AppState(), at(23, 0)).state
    val sms = engine.onSmsReceived(s, settings, caller, "emergency", at(23, 5))
    assertEquals(SmsDecision.Ignore, sms.value)
    assertEquals(1, sms.state.callers.getValue("9876543210").strikes)
  }

  @Test
  fun emergencyFromStranger_isIgnored() {
    val sms = engine.onSmsReceived(AppState(), settings, "5550001111", "EMERGENCY", at(23, 0))
    assertEquals(SmsDecision.Ignore, sms.value)
  }

  @Test
  fun emergencyFromBlockedNumber_isIgnored() {
    var s = call(AppState(), at(23, 0)).state
    s = engine.blockCaller(s, "9876543210", settings, at(23, 0))
    assertEquals(SmsDecision.Ignore, engine.onSmsReceived(s, settings, caller, "EMERGENCY", at(23, 1)).value)
  }

  @Test
  fun resetCaller_unblocks() {
    var s = engine.blockCaller(call(AppState(), at(23)).state, "9876543210", settings, at(23))
    s = engine.resetCaller(s, "9876543210", at(23, 5))
    val rec = s.callers.getValue("9876543210")
    assertFalse(rec.blocked)
    assertEquals(0, rec.strikes)
  }

  @Test
  fun hiddenNumber_silencedWithoutSms() {
    val r = call(AppState(), at(23), number = "")
    assertNull((r.value as CallDecision.Silence).smsText)
    assertTrue(r.state.pending.isEmpty())
  }

  @Test
  fun allowlist_matchesAnyFormatOfSameNumber() {
    // Typed without +91; call arrives with +91 (and the other way round).
    val typedPlain = engine.addToAllowlist(AppState(), "98765 43210")
    for (incoming in listOf("+919876543210", "+91 98765-43210", "09876543210", "9876543210")) {
      assertTrue(incoming, call(typedPlain, at(23), number = incoming).value is CallDecision.Allow)
    }
    val typedPlus = engine.addToAllowlist(AppState(), "+91 98765 43210")
    assertTrue(call(typedPlus, at(23), number = "9876543210").value is CallDecision.Allow)
    // A different number is still silenced.
    assertTrue(call(typedPlain, at(23), number = "+919876543211").value is CallDecision.Silence)
  }

  @Test
  fun allowlist_ignoresDuplicatesInOtherFormats() {
    var s = engine.addToAllowlist(AppState(), "9876543210")
    s = engine.addToAllowlist(s, "+91 98765 43210")
    assertEquals(1, s.allowlist.size)
  }

  @Test
  fun strikes_trackSameCallerAcrossFormats() {
    var s = call(AppState(), at(23, 0), number = "+919876543210").state
    s = call(s, at(23, 30), number = "09876543210").state
    assertEquals(1, s.callers.size)
    assertEquals(1, s.callers.getValue("9876543210").strikes)
  }

  @Test
  fun groups_onlyAlwaysRingGroupsLetCallsThrough() {
    var s = engine.addToGroup(AppState(), "family", listOf("98765 43210"))
    // Group switch off: still silenced.
    assertTrue(call(s, at(23), number = "+919876543210").value is CallDecision.Silence)
    s = engine.setGroupAlwaysRing(s, "family", true)
    val r = call(s, at(23), number = "+919876543210")
    assertEquals(CallDecision.Allow("In group Family"), r.value)
    // Members of an always-ring group can also wake you with the keyword without calling first.
    assertTrue(engine.onSmsReceived(s, settings, "9876543210", "EMERGENCY", at(23)).value is SmsDecision.Wake)
  }

  @Test
  fun groups_createRenameDeleteAndDedupe() {
    var s = engine.createGroup(AppState(), "Neighbours", id = "n")
    s = engine.createGroup(s, "neighbours") // duplicate name ignored
    assertEquals(4, s.groups.size)
    s = engine.addToGroup(s, "n", listOf("9876543210", "+91 98765 43210", "", "12"))
    assertEquals(listOf("9876543210"), s.groups.first { it.id == "n" }.numbers)
    s = engine.renameGroup(s, "n", "Building")
    assertEquals("Building", s.groups.first { it.id == "n" }.name)
    s = engine.deleteGroup(s, "n")
    assertEquals(3, s.groups.size)
  }
}
