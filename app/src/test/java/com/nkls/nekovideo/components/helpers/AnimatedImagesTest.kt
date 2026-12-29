package com.nkls.nekovideo.components.helpers

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AnimatedImagesTest {
    @get:Rule val temp = TemporaryFolder()
    private val previous = AnimatedImages.enabled
    @Before fun enable() { AnimatedImages.enabled = true }
    @After fun restore() { AnimatedImages.enabled = previous }

    private fun file(name: String, data: ByteArray) = temp.newFile(name).apply { writeBytes(data) }
    private fun bytes(block: DataOutputStream.() -> Unit) = ByteArrayOutputStream().also {
        DataOutputStream(it).use(block)
    }.toByteArray()

    @Test fun gifCountsDescriptorsAndSkipsCommentsAndCompressedData() {
        val header = "GIF89a".toByteArray() + byteArrayOf(1,0,1,0,0,0,0)
        val comment = byteArrayOf(0x21, 0xfe.toByte(), 2, 0x2c, 0x2c, 0)
        val frame = byteArrayOf(0x2c,0,0,0,0,1,0,1,0,0,2,2,0x44,1,0)
        assertFalse(file("still.gif", header + comment + frame + 0x3b.toByte()).isLibraryVideo())
        val gif = file("loop.GIF", header + frame + frame + 0x3b.toByte())
        assertTrue(gif.isLibraryVideo())
        AnimatedImages.enabled = false
        assertFalse(gif.isLibraryVideo())
        assertTrue(temp.newFile("clip.mp4").isLibraryVideo())
    }

    @Test fun pngRequiresAnimationControlBeforeImageData() {
        val signature = bytes { writeLong(0x89504e470d0a1a0aUL.toLong()) }
        fun chunk(name: String, frames: Int) = bytes {
            writeInt(8); writeBytes(name); writeInt(frames); writeLong(0)
        }
        assertTrue(file("loop.png", signature + chunk("acTL", 3)).isLibraryVideo())
        assertTrue(file("loop.apng", signature + chunk("acTL", 2)).isLibraryVideo())
        assertFalse(file("one.apng", signature + chunk("acTL", 1)).isLibraryVideo())
        assertFalse(file("still.png", signature + chunk("IDAT", 0) + chunk("acTL", 2)).isLibraryVideo())
    }

    @Test fun avifRequiresSequenceBrandAndMultipleSamples() {
        fun box(name: String, data: ByteArray) = bytes {
            writeInt(8 + data.size); writeBytes(name); write(data)
        }
        fun avif(brand: String, count: Int): ByteArray {
            var table = box("stsz", bytes { writeInt(0); writeInt(10); writeInt(count) })
            for (name in listOf("stbl","minf","mdia","trak","moov")) table = box(name, table)
            return box("ftyp", brand.toByteArray() + ByteArray(4)) + table
        }
        assertTrue(file("a.avif", avif("avis", 2)).isLibraryVideo())
        assertFalse(file("b.avif", avif("avis", 1)).isLibraryVideo())
        assertFalse(file("c.avif", avif("avif", 2)).isLibraryVideo())
        assertFalse(file("broken.avif", avif("avis", 2).dropLast(1).toByteArray()).isLibraryVideo())
    }

    @Test fun unreadableAndTruncatedFilesAreIgnored() {
        for (ext in listOf("png","gif","apng","avif")) {
            assertFalse(file("invalid.$ext", byteArrayOf(0)).isLibraryVideo())
            assertFalse(File(temp.root, "missing.$ext").isLibraryVideo())
        }
    }
}
