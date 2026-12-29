package app.absentmotion.library

import java.io.File
import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudBackupTest {
    @Test
    fun lightModeExcludesMediaAndDiffsChanges() {
        val dir = createTempDirectory("elite_bk_test").toFile()
        try {
            File(dir, "scene.xml").writeText("<scene/>")
            File(dir, "clip.mp4").writeBytes(byteArrayOf(1, 2, 3, 4))
            val light = CloudBackup.buildManifest(dir, "Demo", BackupMode.LIGHT, "6.3.0", "b1", 100L)
            val full = CloudBackup.buildManifest(dir, "Demo", BackupMode.FULL, "6.3.0", "b2", 200L)
            assertEquals(1, light.entries.size)
            assertEquals("scene.xml", light.entries[0].relativePath)
            assertEquals(2, full.entries.size)

            File(dir, "scene.xml").writeText("<scene totalTime='2000'/>")
            val updated = CloudBackup.buildManifest(dir, "Demo", BackupMode.LIGHT, "6.3.0", "b3", 300L)
            val diff = CloudBackup.diff(light, updated)
            assertTrue(diff.hasChanges)
            assertEquals(0, diff.added.size)
            assertEquals(1, diff.modified.size)
            assertEquals(0, diff.removed.size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun packAndRestoreAsCopyPreservesOriginal() {
        val root = createTempDirectory("elite_bk_restore").toFile()
        try {
            val src = File(root, "proj").apply { mkdirs() }
            File(src, "scene.xml").writeText("<scene name='original'/>")
            val zip = File(root, "backup.zip")
            val manifest = CloudBackup.buildManifest(src, "Proj", BackupMode.FULL, "6.3.0", "b1", 10L)
            CloudBackup.packBackup(src, manifest, zip)
            val read = CloudBackup.readManifest(zip)
            assertNotNull(read)
            assertEquals("b1", read!!.backupId)

            val restored = CloudBackup.restoreBackup(zip, src, RestoreStrategy.RESTORE_AS_COPY)
            assertFalse(restored.canonicalPath == src.canonicalPath)
            assertEquals("<scene name='original'/>", File(restored, "scene.xml").readText())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun pruneOldVersionsKeepsNewest() {
        val list = listOf(
            BackupManifest("b1", "P", BackupMode.LIGHT, 100L, "6.3.0", emptyList()),
            BackupManifest("b2", "P", BackupMode.LIGHT, 300L, "6.3.0", emptyList()),
            BackupManifest("b3", "P", BackupMode.LIGHT, 200L, "6.3.0", emptyList()),
        )
        val remove = CloudBackup.pruneOldVersions(list, keepLast = 2)
        assertEquals(listOf("b1"), remove.map { it.backupId })
    }
}
