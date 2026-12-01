package com.skaldoria.cv.core.pdf

/** Growable binary output shared by the PDF assembler and page content writer. */
internal class PdfByteBuffer(capacity: Int = 1024) {
    private var bytes = ByteArray(capacity.coerceAtLeast(1))
    private var length = 0
    fun size(): Int = length
    fun write(value: ByteArray, offset: Int = 0, count: Int = value.size) {
        require(offset >= 0 && count >= 0 && offset + count <= value.size)
        if (length + count > bytes.size) bytes = bytes.copyOf(maxOf(length + count, bytes.size * 2))
        value.copyInto(bytes, length, offset, offset + count)
        length += count
    }
    fun write(value: Int) = write(byteArrayOf(value.toByte()))
    fun toByteArray(): ByteArray = bytes.copyOf(length)
}

internal fun String.latin1Bytes(): ByteArray = ByteArray(length) { this[it].code.toByte() }
internal fun ByteArray.latin1String(offset: Int, length: Int): String =
    buildString(length) { for (i in offset until offset + length) append((this@latin1String[i].toInt() and 255).toChar()) }
internal fun ByteArray.utf16beString(offset: Int, length: Int): String =
    buildString(length / 2) {
        for (i in offset until offset + length - 1 step 2) {
            append((((this@utf16beString[i].toInt() and 255) shl 8) or (this@utf16beString[i + 1].toInt() and 255)).toChar())
        }
    }

/** RFC 1950 with RFC 1951 stored blocks; deterministic, portable, and readable by every PDF reader. */
internal fun zlibStored(input: ByteArray): ByteArray {
    val out = PdfByteBuffer(input.size + 32)
    out.write(0x78)
    out.write(0x01)
    var offset = 0
    do {
        val count = minOf(input.size - offset, 65535)
        out.write(if (offset + count == input.size) 1 else 0)
        out.write(count and 255)
        out.write(count ushr 8)
        out.write((count xor 65535) and 255)
        out.write((count xor 65535) ushr 8)
        out.write(input, offset, count)
        offset += count
    } while (offset < input.size)
    var a = 1L
    var b = 0L
    for (value in input) {
        a = (a + (value.toInt() and 255)) % 65521
        b = (b + a) % 65521
    }
    val checksum = (b shl 16) or a
    for (shift in 24 downTo 0 step 8) out.write((checksum shr shift).toInt() and 255)
    return out.toByteArray()
}
