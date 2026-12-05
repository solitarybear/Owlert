package com.owlert.app.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.owlert.app.core.AppState
import com.owlert.app.core.CallerGroup
import com.owlert.app.core.PhoneNumbers
import com.owlert.app.data.Store
import com.owlert.app.telephony.Contacts

@Composable
fun GroupsScreen(state: AppState, modifier: Modifier = Modifier) {
  var newGroup by remember { mutableStateOf("") }
  var expanded by rememberSaveable { mutableStateOf(setOf<String>()) }
  val nameTaken = state.groups.any { it.name.equals(newGroup.trim(), ignoreCase = true) }

  LazyColumn(
    modifier = modifier,
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Text(
        "Put people in groups, then switch on \"Always ring\" for the groups you want to reach you at night. " +
          "Members of those groups are never silenced and can wake you with the keyword any time.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    item {
      Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
          value = newGroup,
          onValueChange = { newGroup = it.take(30) },
          label = { Text("New group name") },
          singleLine = true,
          isError = nameTaken,
          supportingText = if (nameTaken) ({ Text("A group with this name already exists") }) else null,
          keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
          modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Button(
          enabled = newGroup.isNotBlank() && !nameTaken,
          onClick = {
            val name = newGroup
            Store.updateState { s, _ -> Store.engine.createGroup(s, name) }
            newGroup = ""
          },
        ) {
          Text("Create")
        }
      }
    }
    items(state.groups, key = { it.id }) { group ->
      GroupCard(
        group = group,
        expanded = group.id in expanded,
        onToggleExpanded = { expanded = if (group.id in expanded) expanded - group.id else expanded + group.id },
      )
    }
  }
}

@Composable
private fun GroupCard(group: CallerGroup, expanded: Boolean, onToggleExpanded: () -> Unit) {
  val context = LocalContext.current
  var showChooser by remember { mutableStateOf(false) }
  var renaming by remember { mutableStateOf(false) }
  var confirmDelete by remember { mutableStateOf(false) }
  var typed by remember { mutableStateOf("") }

  fun add(numbers: List<String>) = Store.updateState { s, _ -> Store.engine.addToGroup(s, group.id, numbers) }

  // Fallback when Contacts permission is refused: the system picker, one contact at a time.
  val systemPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      val uri = result.data?.data
      if (result.resultCode == Activity.RESULT_OK && uri != null) Contacts.numberFromPick(context, uri)?.let { add(listOf(it)) }
    }
  val contactsPermission =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) showChooser = true
      else systemPicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
    }

  val colors =
    if (group.alwaysRing) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    else CardDefaults.cardColors()
  Card(Modifier.fillMaxWidth(), colors = colors) {
    Row(
      Modifier.fillMaxWidth().clickable(onClick = onToggleExpanded).padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(Modifier.weight(1f)) {
        Text(group.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
          (if (group.numbers.size == 1) "1 person" else "${group.numbers.size} people") +
            if (group.alwaysRing) " · always ring" else " · silenced at night",
          style = MaterialTheme.typography.bodySmall,
        )
      }
      Switch(
        checked = group.alwaysRing,
        onCheckedChange = { on -> Store.updateState { s, _ -> Store.engine.setGroupAlwaysRing(s, group.id, on) } },
      )
      Icon(
        if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
        contentDescription = if (expanded) "Collapse" else "Expand",
        modifier = Modifier.padding(start = 8.dp),
      )
    }

    if (expanded) {
      HorizontalDivider()
      Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (group.numbers.isEmpty()) {
          Text("No one in this group yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        group.numbers.forEach { number ->
          val name = remember(number) { Contacts.nameFor(context, number) }
          Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
              Text(name ?: number, style = MaterialTheme.typography.bodyLarge)
              if (name != null) Text(number, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { Store.updateState { s, _ -> Store.engine.removeFromGroup(s, group.id, number) } }) {
              Icon(Icons.Filled.Close, contentDescription = "Remove ${name ?: number}")
            }
          }
        }

        OutlinedButton(
          onClick = {
            if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) showChooser = true
            else contactsPermission.launch(Manifest.permission.READ_CONTACTS)
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text("Add from contacts")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            label = { Text("Or type a number") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.weight(1f),
          )
          Spacer(Modifier.width(8.dp))
          Button(
            enabled = PhoneNumbers.key(typed).length >= 3,
            onClick = {
              add(listOf(typed))
              typed = ""
            },
          ) {
            Text("Add")
          }
        }
        Row {
          TextButton(onClick = { renaming = true }) { Text("Rename") }
          TextButton(onClick = { confirmDelete = true }) { Text("Delete group", color = MaterialTheme.colorScheme.error) }
        }
      }
    }
  }

  if (showChooser) {
    ContactChooserDialog(
      title = "Add to ${group.name}",
      alreadyIn = group.numbers.map { PhoneNumbers.key(it) }.toSet(),
      onDismiss = { showChooser = false },
      onConfirm = {
        add(it)
        showChooser = false
      },
    )
  }

  if (renaming) {
    var name by remember { mutableStateOf(group.name) }
    AlertDialog(
      onDismissRequest = { renaming = false },
      title = { Text("Rename group") },
      text = {
        OutlinedTextField(value = name, onValueChange = { name = it.take(30) }, singleLine = true)
      },
      confirmButton = {
        TextButton(
          enabled = name.isNotBlank(),
          onClick = {
            Store.updateState { s, _ -> Store.engine.renameGroup(s, group.id, name) }
            renaming = false
          },
        ) {
          Text("Save")
        }
      },
      dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
    )
  }

  if (confirmDelete) {
    AlertDialog(
      onDismissRequest = { confirmDelete = false },
      title = { Text("Delete \"${group.name}\"?") },
      text = { Text("The group and its list of ${group.numbers.size} numbers will be removed. Your phone contacts are not touched.") },
      confirmButton = {
        TextButton(
          onClick = {
            Store.updateState { s, _ -> Store.engine.deleteGroup(s, group.id) }
            confirmDelete = false
          },
        ) {
          Text("Delete", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
  }
}
