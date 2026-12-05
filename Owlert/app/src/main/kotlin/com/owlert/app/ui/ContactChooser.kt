package com.owlert.app.ui

import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.owlert.app.core.PhoneNumbers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PhoneContact(val name: String, val number: String) {
  val key = PhoneNumbers.key(number)
}

/** All contacts with a phone number, one row per distinct number. Needs READ_CONTACTS. */
fun loadPhoneContacts(context: Context): List<PhoneContact> {
  val out = LinkedHashMap<String, PhoneContact>()
  context.contentResolver
    .query(
      Phone.CONTENT_URI,
      arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER),
      null,
      null,
      "${Phone.DISPLAY_NAME} COLLATE NOCASE ASC",
    )
    ?.use { c ->
      while (c.moveToNext()) {
        val contact = PhoneContact(c.getString(0) ?: "", c.getString(1) ?: continue)
        if (contact.key.length >= 3) out.putIfAbsent(contact.name + "|" + contact.key, contact)
      }
    }
  return out.values.toList()
}

/**
 * Full-screen picker to tick several contacts at once. [alreadyIn] are normalized keys that
 * are shown as already added.
 */
@Composable
fun ContactChooserDialog(
  title: String,
  alreadyIn: Set<String>,
  onDismiss: () -> Unit,
  onConfirm: (List<String>) -> Unit,
) {
  val context = LocalContext.current
  var contacts by remember { mutableStateOf<List<PhoneContact>?>(null) }
  var query by remember { mutableStateOf("") }
  var selected by remember { mutableStateOf(setOf<PhoneContact>()) }

  LaunchedEffect(Unit) {
    contacts = withContext(Dispatchers.IO) { runCatching { loadPhoneContacts(context) }.getOrDefault(emptyList()) }
  }

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(Modifier.fillMaxSize()) {
      Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          label = { Text("Search name or number") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        val list = contacts
        Box(Modifier.weight(1f)) {
          when {
            list == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            list.isEmpty() ->
              Text("No contacts found.", Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> {
              val q = query.trim()
              val qDigits = q.filter { it.isDigit() }
              val shown =
                list.filter {
                  q.isEmpty() || it.name.contains(q, ignoreCase = true) || (qDigits.isNotEmpty() && it.number.filter(Char::isDigit).contains(qDigits))
                }
              LazyColumn {
                items(shown, key = { it.name + "|" + it.key }) { c ->
                  val added = c.key in alreadyIn
                  val checked = added || c in selected
                  Row(
                    Modifier.fillMaxWidth()
                      .clickable(enabled = !added) { selected = if (c in selected) selected - c else selected + c }
                      .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Checkbox(checked = checked, onCheckedChange = null, enabled = !added)
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                      Text(c.name.ifBlank { c.number }, style = MaterialTheme.typography.bodyLarge)
                      Text(
                        if (added) "${c.number} · already added" else c.number,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                }
              }
            }
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.align(Alignment.End)) {
          TextButton(onClick = onDismiss) { Text("Cancel") }
          Button(onClick = { onConfirm(selected.map { it.number }) }, enabled = selected.isNotEmpty()) {
            Text(if (selected.isEmpty()) "Add" else "Add ${selected.size}")
          }
        }
      }
    }
  }
}
