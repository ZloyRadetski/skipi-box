// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.geo

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/**
 * Reads and cuts GeoSite/GeoIP files. Both are a list of entries (field 1), each starting with its country_code
 * (field 1): `geosite.dat` is a GeoSiteList, `geoip.dat` a GeoIPList. An entry is streamed, never held whole: the
 * biggest are tens of megabytes.
 */
object GeoDatFile {
    /**
     * Copies the entries of [input] whose code is in [codes] (lowercase) to [output], byte for byte and in file order,
     * and returns the codes it copied. Stops reading once every code is found.
     */
    fun trim(input: InputStream, codes: Set<String>, output: OutputStream): Set<String> {
        val found = LinkedHashSet<String>()
        if (codes.isEmpty()) return found
        val reader = EntryReader(input)
        while (found.size < codes.size) {
            val entry = reader.next() ?: break
            if (entry.code in codes && entry.code !in found) {
                found += entry.code
                output.write(entry.head)
                reader.copyRest(output)
            } else {
                reader.skipRest()
            }
        }
        return found
    }

    /** The codes of every entry of [input], lowercase, in file order; empty for anything that is not a geo file. */
    fun codes(input: InputStream): List<String> {
        val reader = EntryReader(input)
        val codes = LinkedHashSet<String>()
        try {
            while (true) {
                val entry = reader.next() ?: break
                codes += entry.code
                reader.skipRest()
            }
        } catch (_: java.io.IOException) {
            // A malformed or truncated file: what was read so far is all there is.
        } catch (_: IllegalStateException) {
        }
        return codes.toList()
    }

    /** One entry: its [code] and the bytes read so far ([head]: key, length, and the fields up to the code). */
    private class Entry(val code: String, val head: ByteArray)

    private class EntryReader(input: InputStream) {
        private val stream = if (input is BufferedInputStream) input else BufferedInputStream(input, 64 * 1024)
        private var rest = 0L

        fun next(): Entry? {
            val head = ByteArrayOutputStream()
            val key = readVarint(head, allowEnd = true) ?: return null
            check(key == EntryKey) { "Not a geo file: field $key" }
            val length = readVarint(head) ?: error("Truncated entry")
            var consumed = 0L
            while (consumed < length) {
                val before = head.size()
                val field = readVarint(head) ?: error("Truncated entry")
                val wireType = (field and 7).toInt()
                if (field == CodeKey) {
                    val size = readVarint(head) ?: error("Truncated entry")
                    check(size in 1..MaxCodeLength) { "Bad code length $size" }
                    val bytes = readBytes(size.toInt())
                    head.write(bytes)
                    consumed += head.size() - before
                    rest = length - consumed
                    check(rest >= 0) { "Entry shorter than its code" }
                    return Entry(bytes.decodeToString().trim().lowercase(), head.toByteArray())
                }
                // Another field before the code (not seen in real files): keep it, it is part of the entry.
                when (wireType) {
                    0 -> readVarint(head)
                    1 -> head.write(readBytes(8))
                    2 -> {
                        val size = readVarint(head) ?: error("Truncated entry")
                        check(size <= length) { "Field longer than its entry" }
                        head.write(readBytes(size.toInt()))
                    }
                    5 -> head.write(readBytes(4))
                    else -> error("Unknown wire type $wireType")
                }
                consumed += head.size() - before
            }
            error("Entry without a code")
        }

        fun copyRest(output: OutputStream) {
            val buffer = ByteArray(64 * 1024)
            while (rest > 0) {
                val read = stream.read(buffer, 0, minOf(buffer.size.toLong(), rest).toInt())
                if (read < 0) throw EOFException("Truncated entry")
                output.write(buffer, 0, read)
                rest -= read
            }
        }

        fun skipRest() {
            while (rest > 0) {
                val skipped = stream.skip(rest)
                if (skipped > 0) {
                    rest -= skipped
                } else {
                    if (stream.read() < 0) throw EOFException("Truncated entry")
                    rest--
                }
            }
        }

        private fun readBytes(size: Int): ByteArray {
            val bytes = ByteArray(size)
            var offset = 0
            while (offset < size) {
                val read = stream.read(bytes, offset, size - offset)
                if (read < 0) throw EOFException("Truncated entry")
                offset += read
            }
            return bytes
        }

        private fun readVarint(copy: ByteArrayOutputStream, allowEnd: Boolean = false): Long? {
            var value = 0L
            var shift = 0
            while (shift < 64) {
                val byte = stream.read()
                if (byte < 0) {
                    if (shift == 0 && allowEnd) return null
                    throw EOFException("Truncated varint")
                }
                copy.write(byte)
                value = value or ((byte and 0x7F).toLong() shl shift)
                if (byte and 0x80 == 0) return value
                shift += 7
            }
            error("Varint too long")
        }
    }

    private const val EntryKey = 0x0AL
    private const val CodeKey = 0x0AL
    private const val MaxCodeLength = 4096L
}
