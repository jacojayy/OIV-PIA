package com.oivpia.core

import com.oivpia.core.model.GameVersion
import com.oivpia.core.model.OivAddOperation
import com.oivpia.core.model.OivArchiveOperation
import com.oivpia.core.model.OivDeleteOperation
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OivPackageTest {

    private val sampleOiv: File get() = File("../../testdata/sample.oiv")

    @Test
    fun `parses manifest metadata and operations from a zip package`() {
        val work = createTempDir("oivpia-test")
        val pkg = OivPackage.load(sampleOiv, work)
        try {
            assertEquals("Sample Livery Pack", pkg.metadata.name)
            assertEquals("1.2", pkg.metadata.version)
            assertEquals("demo", pkg.metadata.tag)
            assertEquals("OIV-PIA Testers", pkg.metadata.authorDisplayName)
            assertEquals(GameVersion.ANY, pkg.metadata.gameVersion)
            assertEquals(3, pkg.operations.size)

            assertTrue(pkg.operations[0] is OivAddOperation)
            assertTrue(pkg.operations[1] is OivDeleteOperation)
            val archive = pkg.operations[2] as OivArchiveOperation
            assertEquals("update/update.rpf", archive.archivePath)
            assertEquals(1, archive.children.size)
            assertTrue(archive.children[0] is OivAddOperation)

            assertTrue(pkg.readContentFile("readme.txt").isNotEmpty())
            assertTrue(pkg.readContentFile("mods/demo.txt").isNotEmpty())
        } finally {
            pkg.close()
        }
    }

    @Test
    fun `parses package from extracted folder`() {
        val pkg = OivPackage.loadFromFolder(File("../../testdata/sample"))
        try {
            assertEquals("Sample Livery Pack", pkg.metadata.name)
            assertEquals(3, pkg.operations.size)
        } finally {
            pkg.close()
        }
    }
}
