package com.example.data.repository

import com.example.data.db.AppDatabase
import com.example.data.db.CampaignLogEntity
import com.example.data.db.CampaignRunEntity
import com.example.data.db.CampaignRunStatus
import com.example.data.db.CampaignWithLogs
import com.example.data.db.ContactEntity
import com.example.data.db.GroupContactCrossRef
import com.example.data.db.GroupEntity
import com.example.data.db.GroupWithContacts
import com.example.data.db.GroupWithCount
import com.example.data.db.LogStatus
import com.example.data.db.VoiceClipEntity
import kotlinx.coroutines.flow.Flow
import java.io.File

data class ImportResult(
    val importedCount: Int,
    val skippedDuplicates: Int,
    val skippedInvalid: Int
)

class OutreachRepository(private val db: AppDatabase) {
    private val contactDao = db.contactDao()
    private val groupDao = db.groupDao()
    private val voiceClipDao = db.voiceClipDao()
    private val campaignDao = db.campaignDao()

    val allContacts: Flow<List<ContactEntity>> = contactDao.observeAllContacts()
    val contactCount: Flow<Int> = contactDao.observeContactCount()
    val groupsWithCount: Flow<List<GroupWithCount>> = groupDao.observeGroupsWithCount()
    val groupCount: Flow<Int> = groupDao.observeGroupCount()
    val voiceClips: Flow<List<VoiceClipEntity>> = voiceClipDao.observeAllVoiceClips()
    val voiceClipCount: Flow<Int> = voiceClipDao.observeVoiceClipCount()
    val campaignRuns: Flow<List<CampaignRunEntity>> = campaignDao.observeAllRuns()
    val campaignRunCount: Flow<Int> = campaignDao.observeRunCount()
    val campaignsWithLogs: Flow<List<CampaignWithLogs>> = campaignDao.observeRunsWithLogs()

    fun observeGroupWithContacts(groupId: Long): Flow<GroupWithContacts?> =
        groupDao.observeGroupWithContacts(groupId)

    fun observeCampaignWithLogs(campaignId: Long): Flow<CampaignWithLogs?> =
        campaignDao.observeRunWithLogs(campaignId)

    suspend fun getGroupWithContactsOnce(groupId: Long): GroupWithContacts? =
        groupDao.getGroupWithContactsOnce(groupId)

    suspend fun getGroupIdsForContact(contactId: Long): List<Long> =
        groupDao.getGroupIdsForContact(contactId)

    suspend fun saveContact(
        existingId: Long? = null,
        name: String,
        phoneRaw: String,
        phoneNormalized: String,
        notes: String,
        groupIds: Set<Long>
    ): Long {
        val now = System.currentTimeMillis()
        val contactId = if (existingId == null || existingId == 0L) {
            contactDao.insertContact(
                ContactEntity(
                    name = name.trim(),
                    phoneRaw = phoneRaw.trim(),
                    phoneNormalized = phoneNormalized,
                    notes = notes.trim(),
                    createdAt = now,
                    updatedAt = now
                )
            )
        } else {
            contactDao.updateContact(
                ContactEntity(
                    id = existingId,
                    name = name.trim(),
                    phoneRaw = phoneRaw.trim(),
                    phoneNormalized = phoneNormalized,
                    notes = notes.trim(),
                    createdAt = now,
                    updatedAt = now
                )
            )
            existingId
        }

        groupDao.removeContactFromAllGroups(contactId)
        if (groupIds.isNotEmpty()) {
            groupDao.addContactsToGroup(
                groupIds.map { gid -> GroupContactCrossRef(groupId = gid, contactId = contactId) }
            )
        }
        return contactId
    }

    suspend fun deleteContact(contact: ContactEntity) {
        contactDao.deleteContact(contact)
    }

    suspend fun importContacts(
        candidates: List<Triple<String, String, String>>, // name, phoneRaw, notes
        normalizer: (String) -> String,
        skipDuplicates: Boolean,
        targetGroupId: Long?
    ): ImportResult {
        val existingPhones = if (skipDuplicates) {
            contactDao.getAllNormalizedPhones().toMutableSet()
        } else {
            mutableSetOf()
        }

        var imported = 0
        var duplicates = 0
        var invalid = 0
        val createdIds = mutableListOf<Long>()

        for ((rawName, rawPhone, rawNotes) in candidates) {
            val normalized = normalizer(rawPhone)
            if (normalized.count { it.isDigit() } < 7) {
                invalid++
                continue
            }
            if (skipDuplicates && existingPhones.contains(normalized)) {
                duplicates++
                // Even if already in DB, optionally link existing contact to targetGroupId
                if (targetGroupId != null) {
                    contactDao.findByNormalizedPhone(normalized)?.let { existing ->
                        createdIds.add(existing.id)
                    }
                }
                continue
            }
            existingPhones.add(normalized)
            val displayName = rawName.trim().ifBlank { normalized }
            val id = contactDao.insertContact(
                ContactEntity(
                    name = displayName,
                    phoneRaw = rawPhone.trim(),
                    phoneNormalized = normalized,
                    notes = rawNotes.trim()
                )
            )
            createdIds.add(id)
            imported++
        }

        if (targetGroupId != null && createdIds.isNotEmpty()) {
            groupDao.addContactsToGroup(
                createdIds.distinct().map { cid ->
                    GroupContactCrossRef(groupId = targetGroupId, contactId = cid)
                }
            )
        }

        return ImportResult(
            importedCount = imported,
            skippedDuplicates = duplicates,
            skippedInvalid = invalid
        )
    }

    suspend fun createGroup(name: String, description: String = ""): Long =
        groupDao.insertGroup(GroupEntity(name = name.trim(), description = description.trim()))

    suspend fun renameGroup(group: GroupEntity, newName: String, newDescription: String = group.description) {
        groupDao.updateGroup(group.copy(name = newName.trim(), description = newDescription.trim()))
    }

    suspend fun deleteGroup(group: GroupEntity) {
        groupDao.deleteGroup(group)
    }

    suspend fun setGroupMembership(groupId: Long, contactId: Long, isMember: Boolean) {
        if (isMember) {
            groupDao.addContactToGroup(GroupContactCrossRef(groupId = groupId, contactId = contactId))
        } else {
            groupDao.removeContactFromGroup(groupId, contactId)
        }
    }

    suspend fun addContactsToGroup(groupId: Long, contactIds: List<Long>) {
        if (contactIds.isEmpty()) return
        groupDao.addContactsToGroup(contactIds.map { GroupContactCrossRef(groupId, it) })
    }

    suspend fun saveVoiceClip(
        title: String,
        filePath: String,
        sourceType: String,
        durationMs: Long,
        mimeType: String
    ): Long = voiceClipDao.insertVoiceClip(
        VoiceClipEntity(
            title = title.trim(),
            filePath = filePath,
            sourceType = sourceType,
            durationMs = durationMs,
            mimeType = mimeType
        )
    )

    suspend fun getVoiceClipById(id: Long): VoiceClipEntity? = voiceClipDao.getVoiceClipById(id)

    suspend fun deleteVoiceClip(clip: VoiceClipEntity) {
        voiceClipDao.deleteVoiceClip(clip)
        runCatching { File(clip.filePath).delete() }
    }

    suspend fun createCampaignRun(
        name: String,
        channel: String,
        groupId: Long?,
        groupName: String,
        totalCount: Int,
        configSummary: String
    ): Long = campaignDao.insertRun(
        CampaignRunEntity(
            name = name,
            channel = channel,
            groupId = groupId,
            groupName = groupName,
            status = CampaignRunStatus.RUNNING,
            totalCount = totalCount,
            configSummary = configSummary
        )
    )

    suspend fun updateCampaignRunStatus(
        campaignId: Long,
        status: String,
        endedAt: Long? = null
    ) {
        val run = campaignDao.getRunById(campaignId) ?: return
        campaignDao.updateRun(run.copy(status = status, endedAt = endedAt ?: run.endedAt))
    }

    suspend fun insertCampaignLog(log: CampaignLogEntity): Long {
        val logId = campaignDao.insertLog(log)
        recalculateRunCounts(log.campaignId)
        return logId
    }

    suspend fun updateCampaignLogStatus(
        logId: Long,
        newStatus: String,
        notes: String? = null,
        durationSec: Int? = null
    ) {
        val existing = campaignDao.getLogById(logId) ?: return
        campaignDao.updateLog(
            existing.copy(
                status = newStatus,
                notes = notes ?: existing.notes,
                durationSec = durationSec ?: existing.durationSec,
                timestamp = System.currentTimeMillis()
            )
        )
        recalculateRunCounts(existing.campaignId)
    }

    suspend fun recalculateRunCounts(campaignId: Long) {
        val run = campaignDao.getRunById(campaignId) ?: return
        val logs = campaignDao.getLogsForCampaignOnce(campaignId)
        val completed = logs.count { LogStatus.isSuccess(it.status) }
        val failed = logs.count {
            it.status == LogStatus.FAILED ||
                it.status == LogStatus.NO_ANSWER ||
                it.status == LogStatus.INTERRUPTED
        }
        val skipped = logs.count { it.status == LogStatus.SKIPPED }
        campaignDao.updateRun(
            run.copy(
                completedCount = completed,
                failedCount = failed,
                skippedCount = skipped
            )
        )
    }

    suspend fun deleteCampaignRun(campaignId: Long) {
        campaignDao.deleteRun(campaignId)
    }

    suspend fun getRunById(campaignId: Long): CampaignRunEntity? = campaignDao.getRunById(campaignId)

    suspend fun getLogsForCampaignOnce(campaignId: Long): List<CampaignLogEntity> =
        campaignDao.getLogsForCampaignOnce(campaignId)
}
