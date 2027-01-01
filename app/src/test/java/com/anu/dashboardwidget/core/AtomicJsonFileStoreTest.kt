package com.anu.dashboardwidget.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AtomicJsonFileStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun writeAtomicUtf8_createsBackupAndRecoversWhenPrimaryCorrupted() {
        val dir = tempFolder.newFolder("store")
        val target = File(dir, "state.json")
        val temp = File(dir, "state.json.tmp")
        val backup = File(dir, "state.json.bak")

        AtomicJsonFileStore.writeAtomicUtf8(target, temp, "{\"step\":1}", backup)
        AtomicJsonFileStore.writeAtomicUtf8(target, temp, "{\"step\":2}", backup)

        assertTrue(backup.exists())
        assertEquals("{\"step\":1}", backup.readText(Charsets.UTF_8))

        // Simulate truncated/corrupted primary file
        target.writeText("{corrupted", Charsets.UTF_8)

        val recovered = AtomicJsonFileStore.readParsedWithBackup(
            primaryFile = target,
            backupFile = backup
        ) { text ->
            if (!text.endsWith("}")) error("invalid")
            text
        }
        assertEquals("{\"step\":1}", recovered)
    }
}
