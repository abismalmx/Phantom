package dev.phantom.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Regression PoC for F17: FileShuttleService document paths must be confined to
// the external-storage root. The previous resolvePath/isChildOf used raw string
// prefix checks without normalizing "..", allowing traversal into private data.
class StoragePathGuardPoCTest {
    private val root = "/storage/emulated/0"
    private val dummy = "/phantom_storage_root"

    @Test
    fun legitimateDummyPathResolves() {
        val r = StoragePathGuard.resolveContained(root, dummy, "$dummy/DCIM/foto.jpg")
        assertEquals("$root/DCIM/foto.jpg", r)
    }

    @Test
    fun traversalEscapeIsRejected() {
        assertNull(
            StoragePathGuard.resolveContained(
                root, dummy, "$dummy/../../data/data/dev.phantom.app/files/secreto"
            )
        )
    }

    @Test
    fun absoluteForeignPathIsRejected() {
        assertNull(StoragePathGuard.resolveContained(root, dummy, "/data/data/dev.phantom.app/shared_prefs/prefs.xml"))
    }

    @Test
    fun isContainedRejectsTraversal() {
        assertFalse(StoragePathGuard.isContained(root, "$root/../secreto"))
        assertTrue(StoragePathGuard.isContained(root, "$root/DCIM"))
    }

    @Test
    fun symlinkEscapeIsRejected() {
        val tmp = java.nio.file.Files.createTempDirectory("phantom-guard")
        val rootDir = tmp.resolve("root").toFile().apply { mkdirs() }
        val outside = tmp.resolve("outside").toFile().apply { mkdirs() }
        val secret = java.io.File(outside, "secreto.txt").apply { writeText("x") }
        val link = java.io.File(rootDir, "link")
        java.nio.file.Files.createSymbolicLink(link.toPath(), outside.toPath())
        try {
            assertNull(
                StoragePathGuard.resolveContained(
                    rootDir.absolutePath, "/dummy", "/dummy/link/secreto.txt"
                )
            )
        } finally {
            link.delete(); secret.delete(); outside.delete(); rootDir.delete(); tmp.toFile().delete()
        }
    }
}
