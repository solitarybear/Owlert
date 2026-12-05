package com.owlert.app.core

import java.time.Instant
import java.time.ZoneId

object SleepWindow {
  const val MINUTES_PER_DAY = 24 * 60

  /**
   * True if [minuteOfDay] falls inside [start, end). Handles windows that cross midnight
   * (22:00–07:00). start == end means "all day".
   */
  fun contains(startMinute: Int, endMinute: Int, minuteOfDay: Int): Boolean =
    when {
      startMinute == endMinute -> true
      startMinute < endMinute -> minuteOfDay in startMinute until endMinute
      else -> minuteOfDay >= startMinute || minuteOfDay < endMinute
    }

  fun minuteOfDay(epochMillis: Long, zone: ZoneId): Int {
    val t = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalTime()
    return t.hour * 60 + t.minute
  }

  fun isActive(settings: Settings, epochMillis: Long, zone: ZoneId): Boolean =
    contains(settings.sleepStartMinute, settings.sleepEndMinute, minuteOfDay(epochMillis, zone))

  fun format(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)
}
