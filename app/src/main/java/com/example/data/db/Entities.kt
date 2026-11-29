package com.example.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "contacts",
    indices = [Index(value = ["phoneNormalized"], unique = false)]
)
data class ContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val phoneRaw: String,
    val phoneNormalized: String,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "groups")
data class GroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "group_contact_cross_ref",
    primaryKeys = ["groupId", "contactId"],
    foreignKeys = [
        ForeignKey(
            entity = GroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ContactEntity::class,
            parentColumns = ["id"],
            childColumns = ["contactId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["groupId"]),
        Index(value = ["contactId"])
    ]
)
data class GroupContactCrossRef(
    val groupId: Long,
    val contactId: Long
)

data class GroupWithCount(
    @Embedded val group: GroupEntity,
    val memberCount: Int
)

data class GroupWithContacts(
    @Embedded val group: GroupEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = GroupContactCrossRef::class,
            parentColumn = "groupId",
            entityColumn = "contactId"
        )
    )
    val contacts: List<ContactEntity>
)

@Entity(tableName = "voice_clips")
data class VoiceClipEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val filePath: String,
    val sourceType: String, // "RECORDED" or "IMPORTED"
    val durationMs: Long,
    val mimeType: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "campaign_runs")
data class CampaignRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val channel: String, // "CALL", "SMS", "WHATSAPP"
    val groupId: Long?,
    val groupName: String,
    val status: String, // "RUNNING", "PAUSED", "COMPLETED", "STOPPED"
    val totalCount: Int,
    val completedCount: Int = 0,
    val failedCount: Int = 0,
    val skippedCount: Int = 0,
    val startedAt: Long = System.currentTimeMillis(),
    val endedAt: Long? = null,
    val configSummary: String = ""
)

@Entity(
    tableName = "campaign_logs",
    foreignKeys = [
        ForeignKey(
            entity = CampaignRunEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaignId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["campaignId"])]
)
data class CampaignLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val campaignId: Long,
    val contactId: Long?,
    val contactName: String,
    val phoneNumber: String,
    val channel: String, // "CALL", "SMS", "WHATSAPP"
    val status: String, // "QUEUED", "PLAYED", "NO_ANSWER", "SENT", "DELIVERED", "FAILED", "SKIPPED", "INTERRUPTED"
    val durationSec: Int = 0,
    val notes: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

data class CampaignWithLogs(
    @Embedded val run: CampaignRunEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "campaignId"
    )
    val logs: List<CampaignLogEntity>
)

object OutreachChannel {
    const val CALL = "CALL"
    const val SMS = "SMS"
    const val WHATSAPP = "WHATSAPP"
}

object CampaignRunStatus {
    const val RUNNING = "RUNNING"
    const val PAUSED = "PAUSED"
    const val COMPLETED = "COMPLETED"
    const val STOPPED = "STOPPED"
}

object LogStatus {
    const val QUEUED = "QUEUED"
    const val PLAYED = "PLAYED"
    const val NO_ANSWER = "NO_ANSWER"
    const val SENT = "SENT"
    const val DELIVERED = "DELIVERED"
    const val FAILED = "FAILED"
    const val SKIPPED = "SKIPPED"
    const val INTERRUPTED = "INTERRUPTED"

    fun isSuccess(status: String): Boolean =
        status == PLAYED || status == SENT || status == DELIVERED
}
