package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.db.ContactEntity
import com.example.data.db.GroupEntity
import com.example.data.db.GroupWithCount
import com.example.ui.viewmodel.PhoneBookImportState
import com.example.ui.viewmodel.SpreadsheetImportState
import com.example.util.DevicePhoneContact
import com.example.util.PhoneNormalizer

@Composable
fun AddEditContactDialog(
    initialContact: ContactEntity?,
    groups: List<GroupWithCount>,
    initialGroupIds: Set<Long>,
    defaultPlus91: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, phoneRaw: String, notes: String, usePlus91: Boolean, groupIds: Set<Long>) -> Unit
) {
    var name by remember { mutableStateOf(initialContact?.name.orEmpty()) }
    var phone by remember { mutableStateOf(initialContact?.phoneRaw.orEmpty()) }
    var notes by remember { mutableStateOf(initialContact?.notes.orEmpty()) }
    var usePlus91 by remember { mutableStateOf(defaultPlus91) }
    var selectedGroups by remember(initialGroupIds) { mutableStateOf(initialGroupIds) }

    val normalizedPreview = remember(phone, usePlus91) {
        PhoneNormalizer.normalize(phone, usePlus91)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initialContact == null) "Add Contact" else "Edit Contact")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Full Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("contact_name_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number") },
                    singleLine = true,
                    supportingText = {
                        if (phone.isNotBlank()) {
                            Text("Normalized: $normalizedPreview")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("contact_phone_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Default +91 Country Code", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = usePlus91,
                        onCheckedChange = { usePlus91 = it },
                        modifier = Modifier.testTag("contact_plus91_switch")
                    )
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("contact_notes_input")
                )
                if (groups.isNotEmpty()) {
                    Text("Assign to Groups", style = MaterialTheme.typography.titleSmall)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        groups.take(6).forEach { gw ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedGroups = if (selectedGroups.contains(gw.group.id)) {
                                            selectedGroups - gw.group.id
                                        } else {
                                            selectedGroups + gw.group.id
                                        }
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = selectedGroups.contains(gw.group.id),
                                    onCheckedChange = { checked ->
                                        selectedGroups = if (checked) {
                                            selectedGroups + gw.group.id
                                        } else {
                                            selectedGroups - gw.group.id
                                        }
                                    }
                                )
                                Text("${gw.group.name} (${gw.memberCount})", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(name, phone, notes, usePlus91, selectedGroups)
                    onDismiss()
                },
                enabled = PhoneNormalizer.isValidPhone(normalizedPreview),
                modifier = Modifier.testTag("save_contact_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun GroupEditorDialog(
    existingGroup: GroupEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, description: String) -> Unit
) {
    var name by remember { mutableStateOf(existingGroup?.name.orEmpty()) }
    var description by remember { mutableStateOf(existingGroup?.description.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existingGroup == null) "Create Group" else "Rename Group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Group Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("group_name_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("group_desc_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(name, description)
                    onDismiss()
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("save_group_button")
            ) {
                Text(if (existingGroup == null) "Create" else "Update")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun GroupMembersDialog(
    groupName: String,
    allContacts: List<ContactEntity>,
    memberIds: Set<Long>,
    onToggleMember: (Long, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(allContacts, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) allContacts
        else allContacts.filter {
            it.name.lowercase().contains(q) || it.phoneNormalized.lowercase().contains(q)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.82f),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Members · $groupName", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "${memberIds.size} selected",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Filter contacts...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (filtered.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            "No contacts available. Add or import contacts first.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(filtered, key = { it.id }) { contact ->
                            val checked = memberIds.contains(contact.id)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleMember(contact.id, !checked) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { onToggleMember(contact.id, it) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(contact.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        contact.phoneNormalized,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Done")
                }
            }
        }
    }
}

@Composable
fun PhoneBookImportDialog(
    state: PhoneBookImportState,
    groups: List<GroupWithCount>,
    onSearchChange: (String) -> Unit,
    onToggleContact: (String) -> Unit,
    onSelectAll: (List<DevicePhoneContact>) -> Unit,
    onClearAll: () -> Unit,
    onSelectGroup: (Long?) -> Unit,
    onCreateGroupQuick: (String, (Long) -> Unit) -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit
) {
    val filtered = remember(state.deviceContacts, state.searchQuery) {
        val q = state.searchQuery.trim().lowercase()
        if (q.isEmpty()) state.deviceContacts
        else state.deviceContacts.filter {
            it.name.lowercase().contains(q) ||
                it.normalizedPhone.lowercase().contains(q) ||
                it.rawPhone.lowercase().contains(q)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Import from Phone Book", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "${state.deviceContacts.size} contacts found · ${state.selectedKeys.size} selected",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                GroupDropdownSelector(
                    label = "Assign to Group (Optional)",
                    groups = groups,
                    selectedGroupId = state.targetGroupId,
                    onSelectGroup = onSelectGroup,
                    onCreateGroupQuick = onCreateGroupQuick
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Search device contacts...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("phonebook_search_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(onClick = { onSelectAll(filtered) }) {
                        Text("Select Filtered (${filtered.size})")
                    }
                    TextButton(onClick = onClearAll) {
                        Text("Clear")
                    }
                }

                when {
                    state.isLoading -> {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    state.error != null -> {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(state.error, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    filtered.isEmpty() -> {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                "No matching device contacts found.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    else -> {
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            items(filtered, key = { it.lookupKey }) { item ->
                                val selected = state.selectedKeys.contains(item.lookupKey)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onToggleContact(item.lookupKey) }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = selected,
                                        onCheckedChange = { onToggleContact(item.lookupKey) }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            item.normalizedPhone,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onImport,
                    enabled = state.selectedKeys.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("commit_phonebook_import")
                ) {
                    Text("Import ${state.selectedKeys.size} Selected Contacts")
                }
            }
        }
    }
}

@Composable
fun SpreadsheetImportDialog(
    state: SpreadsheetImportState,
    groups: List<GroupWithCount>,
    onUpdateMapping: (
        nameCol: Int?,
        phoneCol: Int?,
        notesCol: Int?,
        clearNotes: Boolean,
        skipDuplicates: Boolean?,
        applyPlus91: Boolean?,
        targetGroupId: Long?,
        updateGroup: Boolean
    ) -> Unit,
    onCreateGroupQuick: (String, (Long) -> Unit) -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Import Excel / CSV", style = MaterialTheme.typography.titleLarge)
                        state.parsed?.let {
                            Text(
                                "${it.fileName} · ${it.rows.size} non-empty rows",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                when {
                    state.isLoading -> {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    state.error != null -> {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(state.error, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    state.parsed != null -> {
                        val parsed = state.parsed
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item {
                                ColumnDropdownSelector(
                                    label = "Name Column",
                                    headers = parsed.headers,
                                    selectedIndex = state.nameCol,
                                    allowNone = false,
                                    onSelect = { idx ->
                                        if (idx != null) {
                                            onUpdateMapping(idx, null, null, false, null, null, null, false)
                                        }
                                    }
                                )
                            }
                            item {
                                ColumnDropdownSelector(
                                    label = "Phone Number Column",
                                    headers = parsed.headers,
                                    selectedIndex = state.phoneCol,
                                    allowNone = false,
                                    onSelect = { idx ->
                                        if (idx != null) {
                                            onUpdateMapping(null, idx, null, false, null, null, null, false)
                                        }
                                    }
                                )
                            }
                            item {
                                ColumnDropdownSelector(
                                    label = "Notes Column (Optional)",
                                    headers = parsed.headers,
                                    selectedIndex = state.notesCol,
                                    allowNone = true,
                                    onSelect = { idx ->
                                        if (idx == null) {
                                            onUpdateMapping(null, null, null, true, null, null, null, false)
                                        } else {
                                            onUpdateMapping(null, null, idx, false, null, null, null, false)
                                        }
                                    }
                                )
                            }
                            item {
                                GroupDropdownSelector(
                                    label = "Target Group (Optional)",
                                    groups = groups,
                                    selectedGroupId = state.targetGroupId,
                                    onSelectGroup = { gid ->
                                        onUpdateMapping(null, null, null, false, null, null, gid, true)
                                    },
                                    onCreateGroupQuick = onCreateGroupQuick
                                )
                            }
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Skip Duplicate Numbers", style = MaterialTheme.typography.bodyMedium)
                                    Switch(
                                        checked = state.skipDuplicates,
                                        onCheckedChange = {
                                            onUpdateMapping(null, null, null, false, it, null, null, false)
                                        }
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Normalize 10-digit numbers to +91", style = MaterialTheme.typography.bodyMedium)
                                    Switch(
                                        checked = state.applyPlus91,
                                        onCheckedChange = {
                                            onUpdateMapping(null, null, null, false, null, it, null, false)
                                        }
                                    )
                                }
                            }
                            item {
                                Text("Preview (First 5 Rows)", style = MaterialTheme.typography.titleSmall)
                            }
                            items(parsed.rows.take(5)) { row ->
                                val nameVal = row.getOrElse(state.nameCol) { "" }
                                val phoneRaw = row.getOrElse(state.phoneCol) { "" }
                                val phoneNorm = PhoneNormalizer.normalize(phoneRaw, state.applyPlus91)
                                Card(
                                    shape = RoundedCornerShape(10.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = nameVal.ifBlank { "(Blank Name)" },
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = phoneNorm.ifBlank { "(Invalid)" },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (PhoneNormalizer.isValidPhone(phoneNorm)) {
                                                MaterialTheme.colorScheme.secondary
                                            } else {
                                                MaterialTheme.colorScheme.error
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onImport,
                    enabled = state.parsed != null && !state.isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("commit_spreadsheet_import")
                ) {
                    Text("Import ${state.parsed?.rows?.size ?: 0} Rows")
                }
            }
        }
    }
}

@Composable
private fun ColumnDropdownSelector(
    label: String,
    headers: List<String>,
    selectedIndex: Int?,
    allowNone: Boolean,
    onSelect: (Int?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedText = if (selectedIndex == null) {
        "None"
    } else {
        headers.getOrElse(selectedIndex) { "Column ${selectedIndex + 1}" }
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = "$label: $selectedText",
                modifier = Modifier.weight(1f)
            )
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (allowNone) {
                DropdownMenuItem(
                    text = { Text("None") },
                    onClick = {
                        onSelect(null)
                        expanded = false
                    }
                )
            }
            headers.forEachIndexed { idx, header ->
                DropdownMenuItem(
                    text = { Text("${idx + 1}. $header") },
                    onClick = {
                        onSelect(idx)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun GroupDropdownSelector(
    label: String,
    groups: List<GroupWithCount>,
    selectedGroupId: Long?,
    onSelectGroup: (Long?) -> Unit,
    onCreateGroupQuick: ((String, (Long) -> Unit) -> Unit)? = null
) {
    var expanded by remember { mutableStateOf(false) }
    var showQuickCreate by remember { mutableStateOf(false) }

    val selectedName = groups.firstOrNull { it.group.id == selectedGroupId }?.let {
        "${it.group.name} (${it.memberCount})"
    } ?: "No Group Selected"

    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = "$label: $selectedName",
                modifier = Modifier.weight(1f)
            )
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("None (Contacts only)") },
                onClick = {
                    onSelectGroup(null)
                    expanded = false
                }
            )
            groups.forEach { gw ->
                DropdownMenuItem(
                    text = { Text("${gw.group.name} (${gw.memberCount})") },
                    onClick = {
                        onSelectGroup(gw.group.id)
                        expanded = false
                    }
                )
            }
            if (onCreateGroupQuick != null) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("+ Create New Group") },
                    onClick = {
                        expanded = false
                        showQuickCreate = true
                    }
                )
            }
        }
    }

    if (showQuickCreate && onCreateGroupQuick != null) {
        GroupEditorDialog(
            existingGroup = null,
            onDismiss = { showQuickCreate = false },
            onSave = { name, _ ->
                onCreateGroupQuick(name) { newId ->
                    onSelectGroup(newId)
                }
            }
        )
    }
}
