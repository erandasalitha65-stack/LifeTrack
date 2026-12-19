package lk.lifetrack.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupFileTest {
    private val data = mapOf<String, Any>(
        "d_2026-12-19" to 6543, "time" to 1_797_000_000_000L, "stride_m" to 0.7473f, "male" to true,
        "foods" to "[{\"n\":\"පරිප්පු කරි 🍛\"}]", "long" to "අ".repeat(90_000), "set" to setOf("a", "බත්"), "empty" to ""
    )

    @Test fun everyValueComesBack() {
        val f = BackupFile.write(5L, data, "")
        assertFalse(BackupFile.locked(f))
        val c = BackupFile.read(f, "")
        assertEquals(5L, c.time)
        assertEquals(data, c.values)
    }

    @Test fun passwordLocksTheFile() {
        val f = BackupFile.write(5L, data, "රහස 123")
        assertTrue(BackupFile.locked(f))
        assertEquals(data, BackupFile.read(f, "රහස 123").values)
        assertThrows(BackupFile.WrongPassword::class.java) { BackupFile.read(f, "wrong") }
        assertFalse(String(f, Charsets.UTF_8).contains("d_2026"))
    }

    @Test fun badFilesAreRefused() {
        assertThrows(BackupFile.NotABackup::class.java) { BackupFile.read("name,unit,kcal".toByteArray(), "") }
        assertThrows(BackupFile.NotABackup::class.java) { BackupFile.read(ByteArray(0), "") }
        val f = BackupFile.write(5L, data, "")
        for (n in listOf(11, 20, f.size / 2, f.size - 1))
            assertThrows(BackupFile.NotABackup::class.java) { BackupFile.read(f.copyOf(n), "") }
        val newer = f.copyOf().also { it[9] = 99 }
        assertThrows(BackupFile.TooNew::class.java) { BackupFile.read(newer, "") }
    }
}
