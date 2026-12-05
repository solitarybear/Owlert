package com.owlert.app.data

import android.content.Context
import android.content.SharedPreferences
import com.owlert.app.core.AppState
import com.owlert.app.core.CallFilterEngine
import com.owlert.app.core.CallerGroup
import com.owlert.app.core.CallerRecord
import com.owlert.app.core.DEFAULT_GROUPS
import com.owlert.app.core.EventType
import com.owlert.app.core.LogEvent
import com.owlert.app.core.PendingCall
import com.owlert.app.core.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Single source of truth for settings and call state, persisted to SharedPreferences as JSON.
 * The screening service, SMS receiver and UI all run in the app process, so a lock plus
 * StateFlows keep everything consistent and the UI live.
 */
object Store {
  private const val PREFS = "owlert"
  private const val KEY_SETTINGS = "settings"
  private const val KEY_STATE = "state"

  private val lock = Any()
  private lateinit var prefs: SharedPreferences

  val engine = CallFilterEngine()

  private val _settings = MutableStateFlow(Settings())
  val settings: StateFlow<Settings> = _settings.asStateFlow()

  private val _state = MutableStateFlow(AppState())
  val state: StateFlow<AppState> = _state.asStateFlow()

  fun init(context: Context) {
    synchronized(lock) {
      if (::prefs.isInitialized) return
      prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      _settings.value = runCatching { prefs.getString(KEY_SETTINGS, null)?.let(::settingsFromJson) }.getOrNull() ?: Settings()
      _state.value = runCatching { prefs.getString(KEY_STATE, null)?.let(::stateFromJson) }.getOrNull() ?: AppState()
    }
  }

  fun updateSettings(transform: (Settings) -> Settings) {
    synchronized(lock) {
      val new = transform(_settings.value)
      _settings.value = new
      prefs.edit().putString(KEY_SETTINGS, settingsToJson(new).toString()).apply()
    }
  }

  /** Atomically read-modify-write the state; returns whatever [block] returns. */
  fun <T> transact(block: (AppState, Settings) -> Pair<T, AppState>): T =
    synchronized(lock) {
      val (result, new) = block(_state.value, _settings.value)
      if (new != _state.value) {
        _state.value = new
        // commit(): we may be inside a short-lived receiver/service, so write synchronously.
        prefs.edit().putString(KEY_STATE, stateToJson(new).toString()).commit()
      }
      result
    }

  fun updateState(block: (AppState, Settings) -> AppState) = transact { s, st -> Unit to block(s, st) }

  fun log(number: String, type: EventType, detail: String) = updateState { s, _ ->
    s.copy(log = (listOf(LogEvent(System.currentTimeMillis(), number, type, detail)) + s.log).take(AppState.MAX_LOG))
  }

  // ---------------- JSON ----------------

  private fun settingsToJson(s: Settings) =
    JSONObject()
      .put("enabled", s.enabled)
      .put("start", s.sleepStartMinute)
      .put("end", s.sleepEndMinute)
      .put("keyword", s.keyword)
      .put("message", s.autoReplyMessage)
      .put("replyWindow", s.replyWindowMinutes)
      .put("maxStrikes", s.maxStrikes)
      .put("pass", s.emergencyPassMinutes)
      .put("cooldown", s.smsCooldownMinutes)
      .put("starred", s.allowStarredContacts)
      .put("blockAllDay", s.blockAllDay)
      .put("wakeConfirm", s.sendWakeConfirmation)
      .put("alarmSound", s.alarmSoundUri)

  private fun settingsFromJson(text: String): Settings {
    val j = JSONObject(text)
    val d = Settings()
    return Settings(
      enabled = j.optBoolean("enabled", d.enabled),
      sleepStartMinute = j.optInt("start", d.sleepStartMinute),
      sleepEndMinute = j.optInt("end", d.sleepEndMinute),
      keyword = j.optString("keyword", d.keyword),
      autoReplyMessage = j.optString("message", d.autoReplyMessage),
      replyWindowMinutes = j.optInt("replyWindow", d.replyWindowMinutes),
      maxStrikes = j.optInt("maxStrikes", d.maxStrikes),
      emergencyPassMinutes = j.optInt("pass", d.emergencyPassMinutes),
      smsCooldownMinutes = j.optInt("cooldown", d.smsCooldownMinutes),
      allowStarredContacts = j.optBoolean("starred", d.allowStarredContacts),
      blockAllDay = j.optBoolean("blockAllDay", d.blockAllDay),
      sendWakeConfirmation = j.optBoolean("wakeConfirm", d.sendWakeConfirmation),
      alarmSoundUri = j.optString("alarmSound", d.alarmSoundUri),
    )
  }

  private fun stateToJson(s: AppState): JSONObject {
    val callers = JSONArray()
    s.callers.values.forEach {
      callers.put(
        JSONObject()
          .put("key", it.key)
          .put("number", it.displayNumber)
          .put("strikes", it.strikes)
          .put("blocked", it.blocked)
          .put("lastCall", it.lastCallAt)
          .put("lastReply", it.lastAutoReplyAt)
      )
    }
    val pending = JSONArray()
    s.pending.forEach { pending.put(JSONObject().put("key", it.key).put("number", it.displayNumber).put("at", it.callAt)) }
    val passes = JSONObject()
    s.emergencyPasses.forEach { (k, v) -> passes.put(k, v) }
    val log = JSONArray()
    s.log.forEach {
      log.put(JSONObject().put("t", it.time).put("n", it.displayNumber).put("type", it.type.name).put("d", it.detail))
    }
    return JSONObject()
      .put("callers", callers)
      .put("pending", pending)
      .put("passes", passes)
      .put("allow", JSONArray(s.allowlist))
      .put("log", log)
      .put("groups", JSONArray().apply {
        s.groups.forEach { g ->
          put(JSONObject().put("id", g.id).put("name", g.name).put("ring", g.alwaysRing).put("numbers", JSONArray(g.numbers)))
        }
      })
  }

  private fun stateFromJson(text: String): AppState {
    val j = JSONObject(text)
    val callers = j.optJSONArray("callers").objects().associate {
      val key = it.getString("key")
      key to
        CallerRecord(
          key = key,
          displayNumber = it.optString("number", key),
          strikes = it.optInt("strikes"),
          blocked = it.optBoolean("blocked"),
          lastCallAt = it.optLong("lastCall"),
          lastAutoReplyAt = it.optLong("lastReply"),
        )
    }
    val pending = j.optJSONArray("pending").objects().map {
      PendingCall(it.getString("key"), it.optString("number"), it.getLong("at"))
    }
    val passesJson = j.optJSONObject("passes") ?: JSONObject()
    val passes = passesJson.keys().asSequence().associateWith { passesJson.getLong(it) }
    val allowJson = j.optJSONArray("allow") ?: JSONArray()
    val allow = (0 until allowJson.length()).map { allowJson.getString(it) }
    val log = j.optJSONArray("log").objects().mapNotNull {
      val type = runCatching { EventType.valueOf(it.getString("type")) }.getOrNull() ?: return@mapNotNull null
      LogEvent(it.getLong("t"), it.optString("n"), type, it.optString("d"))
    }
    val groups =
      if (!j.has("groups")) DEFAULT_GROUPS
      else j.optJSONArray("groups").objects().map { g ->
        val nums = g.optJSONArray("numbers") ?: JSONArray()
        CallerGroup(
          id = g.getString("id"),
          name = g.optString("name", "Group"),
          numbers = (0 until nums.length()).map { nums.getString(it) },
          alwaysRing = g.optBoolean("ring"),
        )
      }
    return AppState(callers, pending, passes, allow, log, groups)
  }

  private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }
}
