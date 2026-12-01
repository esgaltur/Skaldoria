package com.skaldoria.cv.core.pdf

internal fun String.unicodePointAt(index: Int): Int {
    val first = this[index].code
    return if (first in 0xD800..0xDBFF && index + 1 < length && this[index + 1].code in 0xDC00..0xDFFF) {
        0x10000 + ((first - 0xD800) shl 10) + this[index + 1].code - 0xDC00
    } else first
}

internal fun String.unicodePoints(): Sequence<Int> = sequence {
    var index = 0
    while (index < length) {
        val point = unicodePointAt(index)
        yield(point)
        index += if (point >= 0x10000) 2 else 1
    }
}

internal fun unicodeText(point: Int): String = if (point < 0x10000) point.toChar().toString() else {
    val adjusted = point - 0x10000
    charArrayOf((0xD800 + (adjusted shr 10)).toChar(), (0xDC00 + (adjusted and 1023)).toChar()).concatToString()
}
