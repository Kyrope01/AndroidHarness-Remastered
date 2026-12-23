package com.kyrope.ahr.workspace

import com.kyrope.ahr.tools.ToolFailure
import java.io.File
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class FileFsContainmentTest {

    @Test
    fun `symlinks inside a workspace cannot read write rename create or list outside it`() {
        val base = createTempDirectory("filefs-containment").toFile()
        val root = File(base, "workspace").apply { mkdirs() }
        val outside = File(base, "outside").apply { mkdirs() }
        try {
            File(root, "inside.txt").writeText("inside")
            File(outside, "secret.txt").writeText("outside secret")
            Files.createSymbolicLink(File(root, "dir-link").toPath(), outside.toPath())
            Files.createSymbolicLink(File(root, "file-link").toPath(), File(outside, "secret.txt").toPath())
            val fs = FileFs(root)

            assertThrows(ToolFailure::class.java) { fs.resolve("dir-link/secret.txt") }
            assertThrows(ToolFailure::class.java) { fs.resolve("file-link") }
            val walked = fs.walk(".").map { it.relPath }.toList()
            assertFalse(walked.any { it.startsWith("dir-link") || it.startsWith("file-link") })

            val inside = fs.resolve("inside.txt")
            assertThrows(ToolFailure::class.java) { inside.renameTo("../escaped.txt") }
            assertThrows(ToolFailure::class.java) { fs.resolve(".").createFile("../escaped.txt") }
            assertThrows(ToolFailure::class.java) { fs.resolve(".").createDir("nested/../escaped") }
            assertThrows(ToolFailure::class.java) { fs.resolve("file-link").writeText("changed") }
            assertEquals("outside secret", File(outside, "secret.txt").readText())
            assertFalse(File(root, "escaped.txt").exists())
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun `full access keeps its intentional unbounded resolver`() {
        val base = createTempDirectory("filefs-unbounded").toFile()
        val root = File(base, "workspace").apply { mkdirs() }
        try {
            val outside = File(base, "outside.txt").apply { writeText("allowed") }
            assertEquals("allowed", UnboundedFileFs(root).resolve(outside.absolutePath).readText())
        } finally {
            base.deleteRecursively()
        }
    }
}
