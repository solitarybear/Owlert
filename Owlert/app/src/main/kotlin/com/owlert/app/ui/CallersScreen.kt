package com.owlert.app.ui

import android.app.Activity
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.owlert.app.core.AppState
import com.owlert.app.core.CallerRecord
import com.owlert.app.core.PhoneNumbers
import com.owlert.app.core.Settings
import com.owlert.app.data.Store
import com.owlert.app.telephony.Contacts

@Composable
fun CallersScreen(settings: Settings, state: AppState, modifier: Modifier = Modifier) {
  val callers =
    remember(state.callers) {
      state.callers.values.sortedWith(
        compareByDescending<CallerRecord> { it.blocked }.thenByDescending { it.strikes }.thenByDescending { it.lastCallAt }
      )
    }
  val context = LocalContext.current
  var newNumber by remember { mutableStateOf("") }
  var message by remember { mutableStateOf<String?>(null) }

  fun addAlways(number: String) {
    val key = PhoneNumbers.key(number)
    message =
      when {
        key.length < 3 -> "That doesn't look like a phone number."
        state.isOnAlwaysRingList(key) -> "$number is already on the list."
        else -> {
          Store.updateState { s, _ -> Store.engine.addToAllowlist(s, number) }
          null
        }
      }
  }

  // System contact picker: returns one phone number row and grants temporary read access to it,
  // so this works even without the Contacts permission.
  val contactPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      val uri = result.data?.data
      if (result.resultCode != Activity.RESULT_OK || uri == null) return@rememberLauncherForActivityResult
      val number = Contacts.numberFromPick(context, uri)
      if (number == null) message = "Couldn't read that contact's number." else addAlways(number)
    }

  LazyColumn(
    modifier = modifier,
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Text("Always ring", style = MaterialTheme.typography.titleMedium)
      Text(
        "These numbers are never silenced and can always wake you with the keyword.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    item {
      Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
          value = newNumber,
          onValueChange = { newNumber = it },
          label = { Text("Phone number") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
          modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Button(
          enabled = PhoneNumbers.key(newNumber).length >= 3,
          onClick = {
            addAlways(newNumber.trim())
            newNumber = ""
          },
        ) {
          Text("Add")
        }
      }
      Spacer(Modifier.padding(top = 8.dp))
      OutlinedButton(
        onClick = {
          contactPicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
        },
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text("Pick from contacts")
      }
      message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
      Text(
        "With or without +91, spaces or a leading 0, it's the same number.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    items(state.allowlist, key = { "allow-$it" }) { number ->
      Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
          val name = remember(number) { Contacts.nameFor(context, number) }
          Column(Modifier.weight(1f)) {
            Text(name ?: number, style = MaterialTheme.typography.bodyLarge)
            if (name != null) {
              Text(number, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
          }
          IconButton(onClick = { Store.updateState { s, _ -> Store.engine.removeFromAllowlist(s, number) } }) {
            Icon(Icons.Filled.Close, contentDescription = "Remove $number")
          }
        }
      }
    }

    item {
      Spacer(Modifier.padding(top = 8.dp))
      Text("Callers", style = MaterialTheme.typography.titleMedium)
      if (callers.isEmpty()) {
        Text(
          "Nobody has been silenced yet.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    items(callers, key = { it.key }) { rec ->
      CallerCard(rec, settings, state)
    }
  }
}

@Composable
private fun CallerCard(rec: CallerRecord, settings: Settings, state: AppState) {
  val context = LocalContext.current
  val name = remember(rec.displayNumber) { Contacts.nameFor(context, rec.displayNumber) }
  val colors =
    if (rec.blocked) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    else CardDefaults.cardColors()
  Card(Modifier.fillMaxWidth(), colors = colors) {
    Column(Modifier.padding(16.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text(name ?: rec.displayNumber, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
          Text(
            (if (name != null) "${rec.displayNumber} · " else "") + "Last call ${formatTime(rec.lastCallAt)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          val memberOf = state.groups.filter { it.contains(rec.key) }.map { it.name }
          val onList = state.isOnAlwaysRingList(rec.key)
          if (memberOf.isNotEmpty() || onList) {
            Text(
              (listOfNotNull("Always-ring list".takeIf { onList }) + memberOf).joinToString(" · "),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
        AssistChip(
          onClick = {},
          label = { Text(if (rec.blocked) "BLOCKED" else "${rec.strikes}/${settings.maxStrikes} strikes") },
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val now = System.currentTimeMillis()
        if (rec.blocked || rec.strikes > 0) {
          TextButton(onClick = { Store.updateState { s, _ -> Store.engine.resetCaller(s, rec.key, now) } }) {
            Text(if (rec.blocked) "Unblock" else "Reset")
          }
        }
        if (!rec.blocked) {
          TextButton(onClick = { Store.updateState { s, st -> Store.engine.blockCaller(s, rec.key, st, now) } }) {
            Text("Block")
          }
        }
        val targets =
          listOfNotNull(("always" to "Always-ring list").takeIf { !state.isOnAlwaysRingList(rec.key) }) +
            state.groups.filterNot { it.contains(rec.key) }.map { it.id to "Group: ${it.name}" }
        if (targets.isNotEmpty()) {
          Box {
            var menu by remember { mutableStateOf(false) }
            TextButton(onClick = { menu = true }) { Text("Add to…") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
              targets.forEach { (id, label) ->
                DropdownMenuItem(
                  text = { Text(label) },
                  onClick = {
                    menu = false
                    Store.updateState { s, _ ->
                      if (id == "always") Store.engine.addToAllowlist(s, rec.displayNumber)
                      else Store.engine.addToGroup(s, id, listOf(rec.displayNumber))
                    }
                  },
                )
              }
            }
          }
        }
        TextButton(onClick = { Store.updateState { s, _ -> Store.engine.forgetCaller(s, rec.key) } }) { Text("Forget") }
      }
    }
  }
}
