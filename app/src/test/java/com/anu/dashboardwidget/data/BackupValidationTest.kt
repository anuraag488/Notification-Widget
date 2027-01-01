package com.anu.dashboardwidget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupValidationTest {

    @Test
    fun parseAndValidateBackupJson_rejectsEmptyOrUnrelatedObject() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.parseAndValidateBackupJson("{}")
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.parseAndValidateBackupJson("{\"unrelated\": true}")
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.parseAndValidateBackupJson("[1, 2, 3]")
        }
    }

    @Test
    fun parseAndValidateBackupJson_rejectsUnsupportedFutureVersion() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.parseAndValidateBackupJson("{\"version\": 99}")
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupManager.parseAndValidateBackupJson("{\"version\": 0}")
        }
    }

    @Test
    fun parseAndValidateBackupJson_acceptsValidVersion1Payload() {
        val payload = BackupManager.parseAndValidateBackupJson("{\"version\": 1}")
        assertEquals(1, payload.version)
    }
}
