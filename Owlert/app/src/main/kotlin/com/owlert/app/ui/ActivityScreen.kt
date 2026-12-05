package com.owlert.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.owlert.app.core.AppState
import com.owlert.app.core.EventType
import com.owlert.app.data.Store
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFormat = DateTimeFormatter.ofPattern("d MMM, HH:mm")

fun formatTime(millis: Long): String =
  if (millis <= 0L) "never" else timeFormat.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

@Composable
fun ActivityScreen(state: AppState, modifier: Modifier = Modifier) {
  if (state.log.isEmpty()) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      Text("No activity yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    return
  }
  LazyColumn(modifier = modifier, contentPadding = PaddingValues(vertical = 8.dp)) {
    item {
      Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${state.log.size} events", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        TextButton(onClick = { Store.updateState { s, _ -> s.copy(log = emptyList()) } }) { Text("Clear") }
      }
    }
    itemsIndexed(state.log) { _, e ->
      Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(
          label(e.type),
          color = color(e.type),
          fontWeight = FontWeight.Bold,
          style = MaterialTheme.typography.labelMedium,
          modifier = Modifier.width(92.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(e.displayNumber, style = MaterialTheme.typography.bodyLarge)
          Text(e.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(formatTime(e.time), style = MaterialTheme.typography.labelSmall)
      }
      HorizontalDivider()
    }
  }
}

private fun label(t: EventType) =
  when (t) {
    EventType.SILENCED -> "SILENCED"
    EventType.AUTO_REPLY_SENT -> "SMS SENT"
    EventType.ALLOWED -> "RANG"
    EventType.REJECTED_BLOCKED -> "REJECTED"
    EventType.EMERGENCY -> "EMERGENCY"
    EventType.EMERGENCY_IGNORED -> "IGNORED"
    EventType.STRIKE -> "STRIKE"
    EventType.BLOCKED -> "BLOCKED"
    EventType.UNBLOCKED -> "RESET"
    EventType.ERROR -> "ERROR"
  }

@Composable
private fun color(t: EventType): Color =
  when (t) {
    EventType.EMERGENCY -> Color(0xFFD32F2F)
    EventType.BLOCKED, EventType.REJECTED_BLOCKED, EventType.ERROR -> MaterialTheme.colorScheme.error
    EventType.STRIKE -> Color(0xFFEF6C00)
    EventType.ALLOWED, EventType.UNBLOCKED -> Color(0xFF2E7D32)
    else -> MaterialTheme.colorScheme.primary
  }
