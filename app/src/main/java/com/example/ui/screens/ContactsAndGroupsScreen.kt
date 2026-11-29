package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContactPhone
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.ContactEntity
import com.example.data.db.GroupEntity
import com.example.data.db.GroupWithCount
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InfoBannerCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.viewmodel.ContactsViewModel
import com.example.util.PermissionHelper
import kotlinx.coroutines.launch

@Composable
fun ContactsAndGroupsScreen(
    viewModel: ContactsViewModel,
    onLaunchCampaignForGroup: (Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val banner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val phoneBookState by viewModel.phoneBookState.collectAsStateWithLifecycle()
    val spreadsheetState by viewModel.spreadsheetState.collectAsStateWithLifecycle()

    var activeSegment by remember { mutableIntStateOf(0) } // 0 = Contacts, 1 = Groups
    var showContactDialog by remember { mutableStateOf(false) }
    var editingContact by remember { mutableStateOf<ContactEntity?>(null) }
    var editingContactGroups by remember { mutableStateOf<Set<Long>>(emptySet()) }

    var showPhoneBookDialog by remember { mutableStateOf(false) }
    var showSpreadsheetDialog by remember { mutableStateOf(false) }

    var showGroupEditor by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<GroupEntity?>(null) }
    var managingMembersGroupId by remember { mutableStateOf<Long?>(null) }

    if (activeSegment == 1) {
        BackHandler { activeSegment = 0 }
    }

    val readContactsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showPhoneBookDialog = true
            viewModel.loadDevicePhoneBook()
        }
    }

    val spreadsheetPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            showSpreadsheetDialog = true
            viewModel.loadSpreadsheetUri(uri)
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionHeader(
                    title = "Contacts & Groups",
                    subtitle = "Reusable lists for Call, SMS, and WhatsApp outreach"
                )
            }

            if (banner != null) {
                item {
                    InfoBannerCard(
                        icon = Icons.Default.Contacts,
                        title = "Update",
                        body = banner.orEmpty(),
                        accentColor = MaterialTheme.colorScheme.primary
                    )
                }
            }

            item {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = activeSegment == 0,
                        onClick = { activeSegment = 0 },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier.testTag("segment_contacts")
                    ) {
                        Text("Contacts (${contacts.size})")
                    }
                    SegmentedButton(
                        selected = activeSegment == 1,
                        onClick = { activeSegment = 1 },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier.testTag("segment_groups")
                    ) {
                        Text("Groups (${groups.size})")
                    }
                }
            }

            if (activeSegment == 0) {
                // Action strip for Contacts
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    viewModel.clearBanner()
                                    editingContact = null
                                    editingContactGroups = emptySet()
                                    showContactDialog = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("add_contact_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add")
                            }
                            FilledTonalButton(
                                onClick = {
                                    viewModel.clearBanner()
                                    if (PermissionHelper.hasPermission(context, Manifest.permission.READ_CONTACTS)) {
                                        showPhoneBookDialog = true
                                        viewModel.loadDevicePhoneBook()
                                    } else {
                                        readContactsLauncher.launch(Manifest.permission.READ_CONTACTS)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("import_phonebook_button")
                            ) {
                                Icon(Icons.Default.ContactPhone, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Phone Book")
                            }
                            FilledTonalButton(
                                onClick = {
                                    viewModel.clearBanner()
                                    spreadsheetPicker.launch(
                                        arrayOf(
                                            "text/csv",
                                            "text/comma-separated-values",
                                            "application/vnd.ms-excel",
                                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                            "*/*"
                                        )
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("import_spreadsheet_button")
                            ) {
                                Icon(Icons.Default.UploadFile, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("CSV/XLSX")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Normalize 10-digit numbers with +91",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Switch(
                                checked = settings.defaultPlus91,
                                onCheckedChange = { viewModel.setDefaultPlus91(it) },
                                modifier = Modifier.testTag("default_plus91_switch")
                            )
                        }

                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { viewModel.setSearchQuery(it) },
                            placeholder = { Text("Search name, phone, or notes...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("contacts_search_input")
                        )
                    }
                }

                if (contacts.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Default.Contacts,
                            title = "0 Contacts",
                            description = "Add contacts manually, import from your Phone Book, or load a .csv / .xlsx / .xls spreadsheet."
                        )
                    }
                } else {
                    items(contacts, key = { it.id }) { contact ->
                        ContactCard(
                            contact = contact,
                            onEdit = {
                                scope.launch {
                                    editingContact = contact
                                    editingContactGroups = viewModel.getGroupIdsForContact(contact.id).toSet()
                                    showContactDialog = true
                                }
                            },
                            onDelete = { viewModel.deleteContact(contact) }
                        )
                    }
                }
            } else {
                // Groups Segment
                item {
                    Button(
                        onClick = {
                            viewModel.clearBanner()
                            editingGroup = null
                            showGroupEditor = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("create_group_button")
                    ) {
                        Icon(Icons.Default.GroupAdd, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Create New Group")
                    }
                }

                if (groups.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Default.Folder,
                            title = "0 Groups",
                            description = "Create reusable groups to organize contacts and launch Call, SMS, or WhatsApp campaigns."
                        )
                    }
                } else {
                    items(groups, key = { it.group.id }) { gw ->
                        GroupCard(
                            groupWithCount = gw,
                            onManageMembers = { managingMembersGroupId = gw.group.id },
                            onRename = {
                                editingGroup = gw.group
                                showGroupEditor = true
                            },
                            onDelete = { viewModel.deleteGroup(gw.group) },
                            onLaunchCampaign = { onLaunchCampaignForGroup(gw.group.id) }
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showContactDialog) {
        AddEditContactDialog(
            initialContact = editingContact,
            groups = groups,
            initialGroupIds = editingContactGroups,
            defaultPlus91 = settings.defaultPlus91,
            onDismiss = { showContactDialog = false },
            onSave = { name, phone, notes, plus91, groupIds ->
                viewModel.saveContact(
                    existingId = editingContact?.id,
                    name = name,
                    phoneRaw = phone,
                    notes = notes,
                    usePlus91 = plus91,
                    groupIds = groupIds
                )
            }
        )
    }

    if (showPhoneBookDialog) {
        PhoneBookImportDialog(
            state = phoneBookState,
            groups = groups,
            onSearchChange = viewModel::updatePhoneBookSearch,
            onToggleContact = viewModel::togglePhoneBookSelection,
            onSelectAll = viewModel::selectAllFilteredPhoneBook,
            onClearAll = viewModel::clearPhoneBookSelection,
            onSelectGroup = viewModel::setPhoneBookTargetGroup,
            onCreateGroupQuick = { name, onId -> viewModel.createGroup(name, onCreated = onId) },
            onImport = {
                viewModel.commitPhoneBookImport { showPhoneBookDialog = false }
            },
            onDismiss = {
                viewModel.clearPhoneBookState()
                showPhoneBookDialog = false
            }
        )
    }

    if (showSpreadsheetDialog) {
        SpreadsheetImportDialog(
            state = spreadsheetState,
            groups = groups,
            onUpdateMapping = viewModel::updateSpreadsheetMapping,
            onCreateGroupQuick = { name, onId -> viewModel.createGroup(name, onCreated = onId) },
            onImport = {
                viewModel.commitSpreadsheetImport { showSpreadsheetDialog = false }
            },
            onDismiss = {
                viewModel.clearSpreadsheetState()
                showSpreadsheetDialog = false
            }
        )
    }

    if (showGroupEditor) {
        GroupEditorDialog(
            existingGroup = editingGroup,
            onDismiss = { showGroupEditor = false },
            onSave = { name, desc ->
                val target = editingGroup
                if (target == null) {
                    viewModel.createGroup(name, desc)
                } else {
                    viewModel.renameGroup(target, name, desc)
                }
            }
        )
    }

    val membersGid = managingMembersGroupId
    if (membersGid != null) {
        val groupDetail by viewModel.observeGroupDetail(membersGid)
            .collectAsStateWithLifecycle(initialValue = null)
        val allContactsSnapshot by viewModel.contacts.collectAsStateWithLifecycle()
        val memberIds = groupDetail?.contacts?.map { it.id }?.toSet() ?: emptySet()
        GroupMembersDialog(
            groupName = groupDetail?.group?.name ?: "Group",
            allContacts = allContactsSnapshot,
            memberIds = memberIds,
            onToggleMember = { contactId, isMember ->
                viewModel.setGroupMembership(membersGid, contactId, isMember)
            },
            onDismiss = { managingMembersGroupId = null }
        )
    }
}

@Composable
private fun ContactCard(
    contact: ContactEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = contact.name, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = contact.phoneNormalized,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                if (contact.notes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = contact.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = onEdit,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("edit_contact_${contact.id}")
            ) {
                Icon(Icons.Default.Edit, contentDescription = "Edit contact")
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("delete_contact_${contact.id}")
            ) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Delete contact",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun GroupCard(
    groupWithCount: GroupWithCount,
    onManageMembers: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onLaunchCampaign: () -> Unit
) {
    val group = groupWithCount.group
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = group.name, style = MaterialTheme.typography.titleMedium)
                    if (group.description.isNotBlank()) {
                        Text(
                            text = group.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(
                    text = "${groupWithCount.memberCount} CONTACTS",
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onManageMembers,
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Default.People, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Members")
                }
                OutlinedButton(
                    onClick = onLaunchCampaign,
                    enabled = groupWithCount.memberCount > 0,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Campaign")
                }
                IconButton(onClick = onRename, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Default.Edit, contentDescription = "Rename group")
                }
                IconButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Delete group",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
