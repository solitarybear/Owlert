package com.owlert.app.ui

import android.text.format.DateFormat
import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import com.owlert.app.alarm.AlarmSounds
import com.owlert.app.alarm.EmergencyAlarm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.owlert.app.core.DEFAULT_AUTO_REPLY
import com.owlert.app.core.KEYWORD_PLACEHOLDER
import com.owlert.app.core.MINUTES_PLACEHOLDER
import com.owlert.app.core.Settings
import com.owlert.app.core.SleepWindow
import com.owlert.app.data.Store

@Composable
fun RulesScreen(settings: Settings, modifier: Modifier = Modifier) {
  var editingStart by remember { mutableStateOf<Boolean?>(null) }

  Column(
    modifier.verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Section("Sleep hours") {
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = { editingStart = true }, modifier = Modifier.weight(1f)) {
          Text("From ${SleepWindow.format(settings.sleepStartMinute)}")
        }
        OutlinedButton(onClick = { editingStart = false }, modifier = Modifier.weight(1f)) {
          Text("To ${SleepWindow.format(settings.sleepEndMinute)}")
        }
      }
      Hint("Calls in this window are silenced. Same start and end time means all day.")
    }

    Section("Auto-reply") {
      OutlinedTextField(
        value = settings.keyword,
        onValueChange = { v -> Store.updateSettings { it.copy(keyword = v.trim().take(30)) } },
        label = { Text("Emergency keyword") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
        isError = settings.keyword.isBlank(),
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = settings.autoReplyMessage,
        onValueChange = { v -> Store.updateSettings { it.copy(autoReplyMessage = v.take(480)) } },
        label = { Text("Message sent to callers") },
        minLines = 3,
        modifier = Modifier.fillMaxWidth(),
      )
      Hint("$KEYWORD_PLACEHOLDER and $MINUTES_PLACEHOLDER are filled in automatically. Preview:")
      Text("“${settings.renderAutoReply()}”", style = MaterialTheme.typography.bodyMedium)
      TextButton(onClick = { Store.updateSettings { it.copy(autoReplyMessage = DEFAULT_AUTO_REPLY) } }) {
        Text("Reset message")
      }
    }

    Section("Strikes & blocking") {
      Stepper("Reply window", settings.replyWindowMinutes, "min", 1..30) { v ->
        Store.updateSettings { it.copy(replyWindowMinutes = v) }
      }
      Hint("Time a caller has to text the keyword back. No reply in time = 1 strike.")
      Stepper("Block after", settings.maxStrikes, "strikes", 1..10) { v ->
        Store.updateSettings { it.copy(maxStrikes = v) }
      }
      Toggle(
        "Block all day",
        "Reject blocked numbers during the day too, not just at night.",
        settings.blockAllDay,
      ) { v -> Store.updateSettings { it.copy(blockAllDay = v) } }
    }

    Section("Emergency") {
      Stepper("Ring-through time", settings.emergencyPassMinutes, "min", 5..120, step = 5) { v ->
        Store.updateSettings { it.copy(emergencyPassMinutes = v) }
      }
      Hint("After a valid emergency reply, that person's calls ring at full volume for this long.")
      Toggle(
        "Confirm to caller",
        "Text them back that you're being woken up.",
        settings.sendWakeConfirmation,
      ) { v -> Store.updateSettings { it.copy(sendWakeConfirmation = v) } }
      HorizontalDivider()
      AlarmSoundPicker(settings.alarmSoundUri)
    }

    Section("Other") {
      Toggle(
        "Starred contacts always ring",
        "Your favourites are never silenced. Needs Contacts permission.",
        settings.allowStarredContacts,
      ) { v -> Store.updateSettings { it.copy(allowStarredContacts = v) } }
      Stepper("Text the same number at most every", settings.smsCooldownMinutes, "min", 1..120, step = 1) { v ->
        Store.updateSettings { it.copy(smsCooldownMinutes = v) }
      }
      Hint("Stops repeat callers from costing you lots of SMS.")
    }
  }

  editingStart?.let { isStart ->
    TimeDialog(
      initialMinute = if (isStart) settings.sleepStartMinute else settings.sleepEndMinute,
      onDismiss = { editingStart = null },
      onConfirm = { m ->
        Store.updateSettings { if (isStart) it.copy(sleepStartMinute = m) else it.copy(sleepEndMinute = m) }
        editingStart = null
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initialMinute: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
  val context = LocalContext.current
  val state =
    rememberTimePickerState(
      initialHour = initialMinute / 60,
      initialMinute = initialMinute % 60,
      is24Hour = DateFormat.is24HourFormat(context),
    )
  AlertDialog(
    onDismissRequest = onDismiss,
    confirmButton = { TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text("OK") } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    text = { TimePicker(state = state) },
  )
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
  Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
      HorizontalDivider()
      content()
    }
  }
}

@Composable
private fun Hint(text: String) {
  Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Stepper(label: String, value: Int, unit: String, range: IntRange, step: Int = 1, onChange: (Int) -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    FilledTonalIconButton(onClick = { onChange((value - step).coerceIn(range)) }, enabled = value > range.first) {
      Text("−")
    }
    Text("$value $unit", modifier = Modifier.width(84.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    FilledTonalIconButton(onClick = { onChange((value + step).coerceIn(range)) }, enabled = value < range.last) {
      Text("+")
    }
  }
}

@Composable
private fun Toggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.bodyLarge)
      Hint(subtitle)
    }
    Spacer(Modifier.width(8.dp))
    Switch(checked = checked, onCheckedChange = onChange)
  }
}

@Composable
private fun AlarmSoundPicker(current: String) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var importing by remember { mutableStateOf(false) }
  var error by remember { mutableStateOf<String?>(null) }
  val title = remember(current) { AlarmSounds.title(context, current) }

  fun choose(uri: String) {
    error = null
    Store.updateSettings { it.copy(alarmSoundUri = uri) }
    EmergencyAlarm.ensureChannel(context, uri)
  }

  val systemPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      val data = result.data ?: return@rememberLauncherForActivityResult
      if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
      val picked: Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
          data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        else @Suppress("DEPRECATION") data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
      // "Default" in the picker comes back as the settings://.../alarm_alert alias.
      val isDefault = picked == null || picked == RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
      choose(if (isDefault) "" else picked.toString())
    }

  val filePicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source ->
      if (source == null) return@rememberLauncherForActivityResult
      importing = true
      scope.launch {
        val imported = withContext(Dispatchers.IO) { AlarmSounds.importFile(context, source) }
        importing = false
        if (imported != null) choose(imported.toString()) else error = "Couldn't use that file. Try another audio file."
      }
    }

  Text("Alarm sound", style = MaterialTheme.typography.bodyLarge)
  Text(
    if (importing) "Importing..." else title,
    style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.primary,
  )
  error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    OutlinedButton(
      onClick = {
        systemPicker.launch(
          Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Emergency alarm sound")
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, EmergencyAlarm.soundUri(current))
        )
      },
      enabled = !importing,
      modifier = Modifier.weight(1f),
    ) {
      Text("Choose sound")
    }
    OutlinedButton(
      onClick = { filePicker.launch(arrayOf("audio/*")) },
      enabled = !importing,
      modifier = Modifier.weight(1f),
    ) {
      Text("Use my own file")
    }
  }
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    TextButton(onClick = { EmergencyAlarm.wake(context, "Test caller") }) { Text("Test alarm") }
    if (current.isNotBlank()) TextButton(onClick = { choose("") }) { Text("Use default") }
  }
  Hint("Plays in a loop at full alarm volume until you stop it. Test alarm also turns Do Not Disturb off.")
}
