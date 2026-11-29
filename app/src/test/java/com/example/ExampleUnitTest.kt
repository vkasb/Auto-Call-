package com.example

import com.example.data.db.CampaignLogEntity
import com.example.data.db.CampaignRunEntity
import com.example.data.db.CampaignRunStatus
import com.example.data.db.CampaignWithLogs
import com.example.data.db.LogStatus
import com.example.data.db.OutreachChannel
import com.example.util.CsvExporter
import com.example.util.PhoneNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun phoneNormalizer_formatsIndianAndInternationalNumbers() {
        assertEquals("+919876543210", PhoneNormalizer.normalize("98765 43210", defaultPlus91 = true))
        assertEquals("+919876543210", PhoneNormalizer.normalize("09876543210", defaultPlus91 = true))
        assertEquals("+919876543210", PhoneNormalizer.normalize("91-98765-43210", defaultPlus91 = true))
        assertEquals("+14155551212", PhoneNormalizer.normalize("+1 (415) 555-1212", defaultPlus91 = true))
        assertEquals("919876543210", PhoneNormalizer.toWhatsAppDigits("+91 98765-43210"))
    }

    @Test
    fun csvExporter_escapesCommasAndQuotes() {
        val run = CampaignRunEntity(
            id = 1L,
            name = "Q4 Outreach, VIP",
            channel = OutreachChannel.SMS,
            groupId = 2L,
            groupName = "Clients",
            status = CampaignRunStatus.COMPLETED,
            totalCount = 1,
            completedCount = 1
        )
        val log = CampaignLogEntity(
            id = 10L,
            campaignId = 1L,
            contactId = 5L,
            contactName = "Aarav \"Avi\" Sharma",
            phoneNumber = "+919876543210",
            channel = OutreachChannel.SMS,
            status = LogStatus.SENT,
            durationSec = 0,
            notes = "Carrier accepted, fast",
            timestamp = 1700000000000L
        )
        val csv = CsvExporter.buildCampaignCsv(listOf(CampaignWithLogs(run, listOf(log))))
        assertTrue(csv.contains("\"Q4 Outreach, VIP\""))
        assertTrue(csv.contains("\"Aarav \"\"Avi\"\" Sharma\""))
        assertTrue(csv.contains("\"Carrier accepted, fast\""))
    }
}
