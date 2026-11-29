package com.example.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts ORDER BY name COLLATE NOCASE ASC")
    fun observeAllContacts(): Flow<List<ContactEntity>>

    @Query("SELECT COUNT(*) FROM contacts")
    fun observeContactCount(): Flow<Int>

    @Query("SELECT * FROM contacts WHERE phoneNormalized = :normalized LIMIT 1")
    suspend fun findByNormalizedPhone(normalized: String): ContactEntity?

    @Query("SELECT phoneNormalized FROM contacts")
    suspend fun getAllNormalizedPhones(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContact(contact: ContactEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertContacts(contacts: List<ContactEntity>): List<Long>

    @Update
    suspend fun updateContact(contact: ContactEntity)

    @Delete
    suspend fun deleteContact(contact: ContactEntity)

    @Query("DELETE FROM contacts WHERE id = :id")
    suspend fun deleteContactById(id: Long)
}

@Dao
interface GroupDao {
    @Query(
        """
        SELECT g.*, COUNT(r.contactId) AS memberCount
        FROM groups g
        LEFT JOIN group_contact_cross_ref r ON g.id = r.groupId
        GROUP BY g.id
        ORDER BY g.name COLLATE NOCASE ASC
        """
    )
    fun observeGroupsWithCount(): Flow<List<GroupWithCount>>

    @Query("SELECT COUNT(*) FROM groups")
    fun observeGroupCount(): Flow<Int>

    @Transaction
    @Query("SELECT * FROM groups WHERE id = :groupId")
    fun observeGroupWithContacts(groupId: Long): Flow<GroupWithContacts?>

    @Transaction
    @Query("SELECT * FROM groups WHERE id = :groupId")
    suspend fun getGroupWithContactsOnce(groupId: Long): GroupWithContacts?

    @Query("SELECT groupId FROM group_contact_cross_ref WHERE contactId = :contactId")
    suspend fun getGroupIdsForContact(contactId: Long): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroup(group: GroupEntity): Long

    @Update
    suspend fun updateGroup(group: GroupEntity)

    @Delete
    suspend fun deleteGroup(group: GroupEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addContactToGroup(crossRef: GroupContactCrossRef)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addContactsToGroup(crossRefs: List<GroupContactCrossRef>)

    @Query("DELETE FROM group_contact_cross_ref WHERE groupId = :groupId AND contactId = :contactId")
    suspend fun removeContactFromGroup(groupId: Long, contactId: Long)

    @Query("DELETE FROM group_contact_cross_ref WHERE contactId = :contactId")
    suspend fun removeContactFromAllGroups(contactId: Long)
}

@Dao
interface VoiceClipDao {
    @Query("SELECT * FROM voice_clips ORDER BY createdAt DESC")
    fun observeAllVoiceClips(): Flow<List<VoiceClipEntity>>

    @Query("SELECT COUNT(*) FROM voice_clips")
    fun observeVoiceClipCount(): Flow<Int>

    @Query("SELECT * FROM voice_clips WHERE id = :id LIMIT 1")
    suspend fun getVoiceClipById(id: Long): VoiceClipEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVoiceClip(clip: VoiceClipEntity): Long

    @Delete
    suspend fun deleteVoiceClip(clip: VoiceClipEntity)
}

@Dao
interface CampaignDao {
    @Query("SELECT * FROM campaign_runs ORDER BY startedAt DESC")
    fun observeAllRuns(): Flow<List<CampaignRunEntity>>

    @Query("SELECT COUNT(*) FROM campaign_runs")
    fun observeRunCount(): Flow<Int>

    @Transaction
    @Query("SELECT * FROM campaign_runs ORDER BY startedAt DESC")
    fun observeRunsWithLogs(): Flow<List<CampaignWithLogs>>

    @Transaction
    @Query("SELECT * FROM campaign_runs WHERE id = :campaignId")
    fun observeRunWithLogs(campaignId: Long): Flow<CampaignWithLogs?>

    @Query("SELECT * FROM campaign_runs WHERE id = :campaignId LIMIT 1")
    suspend fun getRunById(campaignId: Long): CampaignRunEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRun(run: CampaignRunEntity): Long

    @Update
    suspend fun updateRun(run: CampaignRunEntity)

    @Query("DELETE FROM campaign_runs WHERE id = :campaignId")
    suspend fun deleteRun(campaignId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: CampaignLogEntity): Long

    @Update
    suspend fun updateLog(log: CampaignLogEntity)

    @Query("SELECT * FROM campaign_logs WHERE id = :logId LIMIT 1")
    suspend fun getLogById(logId: Long): CampaignLogEntity?

    @Query("SELECT * FROM campaign_logs WHERE campaignId = :campaignId ORDER BY timestamp ASC")
    suspend fun getLogsForCampaignOnce(campaignId: Long): List<CampaignLogEntity>

    @Query(
        """
        SELECT * FROM campaign_logs
        WHERE (:channelFilter IS NULL OR channel = :channelFilter)
        ORDER BY timestamp DESC
        """
    )
    suspend fun getAllLogsFilteredOnce(channelFilter: String?): List<CampaignLogEntity>
}
