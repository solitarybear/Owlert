package com.owlert.app.ui

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.owlert.app.alarm.EmergencyAlarm
import com.owlert.app.core.AppState
import com.owlert.app.core.Settings
import com.owlert.app.core.SleepWindow
import com.owlert.app.data.Store
import java.time.ZoneId
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(settings: Settings, state: AppState, modifier: Modifier = Modifier) {
  val context = LocalContext.current

  // Re-check permissions whenever we come back from a system screen.
  var refresh by remember { mutableIntStateOf(0) }
  LifecycleResumeEffect(Unit) {
    refresh++
    onPauseOrDispose {}
  }
  var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(Unit) {
    while (true) {
      delay(30_000)
      now = System.currentTimeMillis()
    }
  }

  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
  val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh++ }

  val checks = remember(refresh) { SetupItem.entries.associateWith { SetupChecks.isDone(context, it) } }
  val missingRequired = checks.filter { (item, done) -> item.required && !done }.keys

  LazyColumn(
    modifier = modifier,
    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item { StatusCard(settings, state, now, missingRequired.isEmpty()) }

    item {
      Text("Setup", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
    }
    items(SetupItem.entries) { item ->
      SetupRow(
        item = item,
        done = checks[item] == true,
        onFix = {
          val perms = SetupChecks.runtimePermissions(item)
          val intent = SetupChecks.settingsIntent(context, item)
          when {
            perms != null -> permissionLauncher.launch(perms)
            intent != null ->
              try {
                settingsLauncher.launch(intent)
              } catch (_: ActivityNotFoundException) {
                settingsLauncher.launch(SetupChecks.appInfoIntent(context))
              }
          }
        },
      )
    }
    item {
      Text(
        "If Android says \"Restricted setting\" when you allow SMS, open App info, tap the ⋮ menu, choose " +
          "\"Allow restricted settings\", then come back and try again.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      TextButton(onClick = { settingsLauncher.launch(SetupChecks.appInfoIntent(context)) }) { Text("Open App info") }
    }

    item {
      Text("Test", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
      Spacer(Modifier.size(4.dp))
      OutlinedButton(onClick = { EmergencyAlarm.wake(context, "Test caller") }, modifier = Modifier.fillMaxWidth()) {
        Text("Test emergency alarm")
      }
      Text(
        "Plays the wake-up alarm exactly as a real emergency would. That also turns Do Not Disturb off " +
          "and sets ring volume to max.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun StatusCard(settings: Settings, state: AppState, now: Long, setupOk: Boolean) {
  val active = settings.enabled && SleepWindow.isActive(settings, now, ZoneId.systemDefault())
  val start = SleepWindow.format(settings.sleepStartMinute)
  val end = SleepWindow.format(settings.sleepEndMinute)
  val container =
    when {
      !settings.enabled -> MaterialTheme.colorScheme.surfaceVariant
      active -> MaterialTheme.colorScheme.primaryContainer
      else -> MaterialTheme.colorScheme.secondaryContainer
    }
  Card(colors = CardDefaults.cardColors(containerColor = container), modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.padding(20.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text(
            when {
              !settings.enabled -> "Owlert is off"
              active -> "Guarding your sleep"
              else -> "Armed"
            },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
          )
          Text(
            when {
              !settings.enabled -> "Calls ring normally."
              active -> "Calls are silenced until $end."
              else -> "Starts at $start, runs until $end."
            },
            style = MaterialTheme.typography.bodyMedium,
          )
        }
        Switch(checked = settings.enabled, onCheckedChange = { on -> Store.updateSettings { it.copy(enabled = on) } })
      }
      if (settings.enabled && !setupOk) {
        Spacer(Modifier.size(8.dp))
        Text(
          "Finish the required setup below, or calls won't be screened.",
          color = MaterialTheme.colorScheme.error,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold,
        )
      }
      Spacer(Modifier.size(12.dp))
      val blocked = state.callers.values.count { it.blocked }
      val tonight = state.log.count { now - it.time < 12 * 3_600_000L && it.type == com.owlert.app.core.EventType.SILENCED }
      Text(
        "$tonight silenced in the last 12 h · ${state.pending.size} waiting for a reply · $blocked blocked",
        style = MaterialTheme.typography.bodySmall,
      )
    }
  }
}

@Composable
private fun SetupRow(item: SetupItem, done: Boolean, onFix: () -> Unit) {
  Card(modifier = Modifier.fillMaxWidth()) {
    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(
        if (done) Icons.Filled.CheckCircle else Icons.Filled.Warning,
        contentDescription = if (done) "Done" else "Needs attention",
        tint =
          when {
            done -> MaterialTheme.colorScheme.primary
            item.required -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.outline
          },
      )
      Spacer(Modifier.width(12.dp))
      Column(Modifier.weight(1f)) {
        Text(
          item.title + if (item.required) "" else " (recommended)",
          style = MaterialTheme.typography.titleSmall,
        )
        Text(item.why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      if (!done) {
        Spacer(Modifier.width(8.dp))
        FilledTonalButton(onClick = onFix) { Text("Allow") }
      }
    }
  }
}
