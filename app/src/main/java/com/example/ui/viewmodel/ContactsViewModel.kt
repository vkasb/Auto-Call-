package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AutoVoiceApplication
import com.example.data.db.ContactEntity
import com.example.data.db.GroupEntity
import com.example.data.db.GroupWithContacts
import com.example.data.db.GroupWithCount
import com.example.data.repository.ImportResult
import com.example.util.DevicePhoneContact
import com.example.util.ParsedSpreadsheet
import com.example.util.PhoneBookReader
import com.example.util.PhoneNormalizer
import com.example.util.SpreadsheetParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PhoneBookImportState(
    val isLoading: Boolean = false,
    val deviceContacts: List<DevicePhoneContact> = emptyList(),
    val searchQuery: String = "",
    val selectedKeys: Set<String> = emptySet(),
    val targetGroupId: Long? = null,
    val error: String? = null
)

data class SpreadsheetImportState(
    val isLoading: Boolean = false,
    val parsed: ParsedSpreadsheet? = null,
    val nameCol: Int = 0,
    val phoneCol: Int = 1,
    val notesCol: Int? = null,
    val skipDuplicates: Boolean = true,
    val applyPlus91: Boolean = true,
    val targetGroupId: Long? = null,
    val error: String? = null
)

class ContactsViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as AutoVoiceApplication).container
    private val repo = container.repository
    private val prefs = container.settingsPreferences

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val settings = prefs.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        com.example.data.repository.OutreachSettings()
    )

    val contacts: StateFlow<List<ContactEntity>> = combine(
        repo.allContacts,
        _searchQuery
    ) { list, q ->
        val query = q.trim().lowercase()
        if (query.isEmpty()) list
        else list.filter {
            it.name.lowercase().contains(query) ||
                it.phoneNormalized.lowercase().contains(query) ||
                it.phoneRaw.lowercase().contains(query) ||
                it.notes.lowercase().contains(query)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val groups: StateFlow<List<GroupWithCount>> = repo.groupsWithCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _phoneBookState = MutableStateFlow(PhoneBookImportState())
    val phoneBookState: StateFlow<PhoneBookImportState> = _phoneBookState.asStateFlow()

    private val _spreadsheetState = MutableStateFlow(SpreadsheetImportState())
    val spreadsheetState: StateFlow<SpreadsheetImportState> = _spreadsheetState.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setDefaultPlus91(enabled: Boolean) {
        viewModelScope.launch { prefs.setDefaultPlus91(enabled) }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    suspend fun getGroupIdsForContact(contactId: Long): List<Long> =
        repo.getGroupIdsForContact(contactId)

    fun observeGroupDetail(groupId: Long) = repo.observeGroupWithContacts(groupId)

    fun saveContact(
        existingId: Long? = null,
        name: String,
        phoneRaw: String,
        notes: String,
        usePlus91: Boolean,
        groupIds: Set<Long>
    ) {
        viewModelScope.launch {
            val normalized = PhoneNormalizer.normalize(phoneRaw, usePlus91)
            if (!PhoneNormalizer.isValidPhone(normalized)) {
                _statusBanner.value = "Please enter a valid phone number (at least 7 digits)."
                return@launch
            }
            repo.saveContact(
                existingId = existingId,
                name = name.ifBlank { normalized },
                phoneRaw = phoneRaw,
                phoneNormalized = normalized,
                notes = notes,
                groupIds = groupIds
            )
            _statusBanner.value = if (existingId == null) "Contact saved ($normalized)" else "Contact updated"
        }
    }

    fun deleteContact(contact: ContactEntity) {
        viewModelScope.launch {
            repo.deleteContact(contact)
            _statusBanner.value = "Deleted ${contact.name}"
        }
    }

    fun createGroup(name: String, description: String = "", onCreated: ((Long) -> Unit)? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = repo.createGroup(name, description)
            _statusBanner.value = "Group \"${name.trim()}\" created"
            onCreated?.invoke(id)
        }
    }

    fun renameGroup(group: GroupEntity, newName: String, newDesc: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            repo.renameGroup(group, newName, newDesc)
            _statusBanner.value = "Group updated"
        }
    }

    fun deleteGroup(group: GroupEntity) {
        viewModelScope.launch {
            repo.deleteGroup(group)
            _statusBanner.value = "Group \"${group.name}\" deleted"
        }
    }

    fun setGroupMembership(groupId: Long, contactId: Long, isMember: Boolean) {
        viewModelScope.launch {
            repo.setGroupMembership(groupId, contactId, isMember)
        }
    }

    // --- Phone Book Import ---
    fun loadDevicePhoneBook() {
        viewModelScope.launch {
            val plus91 = settings.value.defaultPlus91
            _phoneBookState.value = PhoneBookImportState(isLoading = true)
            runCatching {
                PhoneBookReader.loadPhoneContacts(getApplication(), plus91)
            }.onSuccess { list ->
                _phoneBookState.value = PhoneBookImportState(
                    isLoading = false,
                    deviceContacts = list
                )
            }.onFailure { err ->
                _phoneBookState.value = PhoneBookImportState(
                    isLoading = false,
                    error = err.message ?: "Unable to query device contacts"
                )
            }
        }
    }

    fun updatePhoneBookSearch(q: String) {
        _phoneBookState.value = _phoneBookState.value.copy(searchQuery = q)
    }

    fun togglePhoneBookSelection(lookupKey: String) {
        val current = _phoneBookState.value.selectedKeys.toMutableSet()
        if (!current.add(lookupKey)) current.remove(lookupKey)
        _phoneBookState.value = _phoneBookState.value.copy(selectedKeys = current)
    }

    fun selectAllFilteredPhoneBook(filtered: List<DevicePhoneContact>) {
        val current = _phoneBookState.value.selectedKeys.toMutableSet()
        current.addAll(filtered.map { it.lookupKey })
        _phoneBookState.value = _phoneBookState.value.copy(selectedKeys = current)
    }

    fun clearPhoneBookSelection() {
        _phoneBookState.value = _phoneBookState.value.copy(selectedKeys = emptySet())
    }

    fun setPhoneBookTargetGroup(groupId: Long?) {
        _phoneBookState.value = _phoneBookState.value.copy(targetGroupId = groupId)
    }

    fun commitPhoneBookImport(onDone: () -> Unit) {
        val state = _phoneBookState.value
        val selected = state.deviceContacts.filter { state.selectedKeys.contains(it.lookupKey) }
        if (selected.isEmpty()) return
        val plus91 = settings.value.defaultPlus91
        viewModelScope.launch {
            val result = repo.importContacts(
                candidates = selected.map { Triple(it.name, it.rawPhone, "Imported from Phone Book") },
                normalizer = { raw -> PhoneNormalizer.normalize(raw, plus91) },
                skipDuplicates = true,
                targetGroupId = state.targetGroupId
            )
            _statusBanner.value = formatImportSummary("Phone Book", result)
            _phoneBookState.value = PhoneBookImportState()
            onDone()
        }
    }

    fun clearPhoneBookState() {
        _phoneBookState.value = PhoneBookImportState()
    }

    // --- Spreadsheet (.csv / .xlsx / .xls) Import ---
    fun loadSpreadsheetUri(uri: Uri) {
        viewModelScope.launch {
            val plus91 = settings.value.defaultPlus91
            _spreadsheetState.value = SpreadsheetImportState(isLoading = true, applyPlus91 = plus91)
            SpreadsheetParser.parseUri(getApplication(), uri)
                .onSuccess { parsed ->
                    _spreadsheetState.value = SpreadsheetImportState(
                        isLoading = false,
                        parsed = parsed,
                        nameCol = parsed.suggestedNameCol,
                        phoneCol = parsed.suggestedPhoneCol,
                        notesCol = parsed.suggestedNotesCol,
                        skipDuplicates = true,
                        applyPlus91 = plus91
                    )
                }
                .onFailure { err ->
                    _spreadsheetState.value = SpreadsheetImportState(
                        isLoading = false,
                        error = err.message ?: "Failed to parse file"
                    )
                }
        }
    }

    fun updateSpreadsheetMapping(
        nameCol: Int? = null,
        phoneCol: Int? = null,
        notesCol: Int? = null,
        clearNotes: Boolean = false,
        skipDuplicates: Boolean? = null,
        applyPlus91: Boolean? = null,
        targetGroupId: Long? = null,
        updateGroup: Boolean = false
    ) {
        val cur = _spreadsheetState.value
        _spreadsheetState.value = cur.copy(
            nameCol = nameCol ?: cur.nameCol,
            phoneCol = phoneCol ?: cur.phoneCol,
            notesCol = if (clearNotes) null else (notesCol ?: cur.notesCol),
            skipDuplicates = skipDuplicates ?: cur.skipDuplicates,
            applyPlus91 = applyPlus91 ?: cur.applyPlus91,
            targetGroupId = if (updateGroup) targetGroupId else cur.targetGroupId
        )
    }

    fun commitSpreadsheetImport(onDone: () -> Unit) {
        val st = _spreadsheetState.value
        val parsed = st.parsed ?: return
        viewModelScope.launch {
            val candidates = parsed.rows.map { row ->
                val name = row.getOrElse(st.nameCol) { "" }
                val phone = row.getOrElse(st.phoneCol) { "" }
                val notes = st.notesCol?.let { row.getOrElse(it) { "" } }.orEmpty()
                Triple(name, phone, notes)
            }
            val result = repo.importContacts(
                candidates = candidates,
                normalizer = { raw -> PhoneNormalizer.normalize(raw, st.applyPlus91) },
                skipDuplicates = st.skipDuplicates,
                targetGroupId = st.targetGroupId
            )
            _statusBanner.value = formatImportSummary(parsed.fileName, result)
            _spreadsheetState.value = SpreadsheetImportState()
            onDone()
        }
    }

    fun clearSpreadsheetState() {
        _spreadsheetState.value = SpreadsheetImportState()
    }

    private fun formatImportSummary(source: String, result: ImportResult): String {
        return "$source: ${result.importedCount} imported, " +
            "${result.skippedDuplicates} duplicates skipped, " +
            "${result.skippedInvalid} invalid skipped."
    }
}
