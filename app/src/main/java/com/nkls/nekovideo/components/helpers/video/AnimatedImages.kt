package com.nkls.nekovideo.components.helpers

import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/** Only inspect candidate images during discovery, never decode their pixels on a folder scan. */
internal object AnimatedImages {
    const val KEY = "include_animated_images"
    @Volatile var enabled = false
    private val extensions = setOf("gif", "png", "apng", "avif", "avifs")
    private data class Stamp(val path: String, val size: Long, val modified: Long)
    private val cache = object : LinkedHashMap<Stamp, Boolean>(128, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Stamp, Boolean>) = size > 2048
    }

    fun isCandidate(extension: String) = extension in extensions

    fun matches(file: File, extension: String): Boolean {
        if (!enabled || !isCandidate(extension) || !file.isFile) return false
        val stamp = Stamp(file.path, file.length(), file.lastModified())
        synchronized(cache) { cache[stamp]?.let { return it } }
        val animated = try {
            when (extension) {
                "gif" -> DataInputStream(file.inputStream().buffered()).use { it.animatedGif() }
                "png", "apng" -> DataInputStream(file.inputStream().buffered()).use { it.animatedPng() }
                else -> RandomAccessFile(file, "r").use { it.animatedAvif() }
            }
        } catch (_: IOException) {
            return false
        } catch (_: SecurityException) {
            return false
        }
        synchronized(cache) { cache[stamp] = animated }
        return animated
    }

    private fun DataInputStream.skipPalette(flags: Int) {
        if (flags and 0x80 != 0) skipBytes(6 shl (flags and 7))
    }

    private fun DataInputStream.animatedGif(): Boolean {
        if (readInt() != 0x47494638 || read() !in listOf(55, 57) || read() != 97) return false
        skipBytes(4)
        val flags = readUnsignedByte()
        skipBytes(2)
        skipPalette(flags)
        var frames = 0
        while (true) {
            when (read()) {
                0x21 -> readUnsignedByte() // Extension label
                0x2c -> {
                    skipBytes(8)
                    skipPalette(readUnsignedByte())
                    readUnsignedByte() // LZW minimum code size
                    frames++
                }
                else -> return false
            }
            // A comma in compressed data is not an image descriptor.
            while (true) {
                val length = readUnsignedByte()
                if (length == 0) break
                if (skipBytes(length) != length) return false
            }
            if (frames == 2) return true
        }
    }

    private fun DataInputStream.animatedPng(): Boolean {
        if (readLong() != 0x89504e470d0a1a0aUL.toLong()) return false
        // acTL must precede the first IDAT, including in files named *.png.
        while (true) {
            val size = readInt()
            if (size !in 0..Int.MAX_VALUE - 4) return false
            when (readInt()) {
                0x6163544c -> return size == 8 && readInt() > 1 // acTL
                0x49444154, 0x49454e44 -> return false // IDAT, IEND
            }
            if (skipBytes(size + 4) != size + 4) return false
        }
    }

    private fun RandomAccessFile.animatedAvif(): Boolean {
        val size = readInt()
        if (size !in 16..4096 || size > length() || readInt() != 0x66747970) return false // ftyp
        var sequence = readInt() == 0x61766973 // avis
        readInt() // minor version
        while (filePointer + 4 <= size) if (readInt() == 0x61766973) sequence = true
        if (!sequence) return false
        seek(size.toLong())
        return hasSequence(length(), 0)
    }

    // Follow only the fixed ISO BMFF sample-table path. Skip mdat without reading it.
    private val containers = listOf("moov", "trak", "mdia", "minf", "stbl")
    private fun RandomAccessFile.hasSequence(end: Long, depth: Int): Boolean {
        while (end - filePointer >= 8) {
            val start = filePointer
            val size = readInt().toLong() and 0xffffffffL
            val type = ByteArray(4).also { readFully(it) }.toString(Charsets.US_ASCII)
            val length = when (size) {
                0L -> end - start
                1L -> readLong()
                else -> size
            }
            if (length < filePointer - start || length > end - start) return false
            val next = start + length
            if (depth == containers.size) {
                if (type in listOf("stsz", "stz2") && next - filePointer >= 12) {
                    skipBytes(8)
                    if (readInt() > 1) return true
                }
            } else if (type == containers[depth] && hasSequence(next, depth + 1)) return true
            seek(next)
        }
        return false
    }
}

internal fun File.isLibraryVideo(): Boolean {
    val ext = extension.lowercase()
    return ext in supportedVideoExtensions || AnimatedImages.matches(this, ext)
}
