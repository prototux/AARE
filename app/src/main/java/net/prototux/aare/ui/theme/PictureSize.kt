package net.prototux.aare.ui.theme

/** Width and height of a PNG, JPEG or WebP file from its first bytes, without decoding it; null for any other file. */
internal fun pictureSize(bytes: ByteArray): Pair<Int, Int>? = when {
    bytes.has(0, "\u0089PNG\r\n\u001a\n") && bytes.has(12, "IHDR") && bytes.size >= 24 -> bytes.big(16, 4) to bytes.big(20, 4)
    bytes.has(0, "\u00ff\u00d8\u00ff") -> jpegSize(bytes)
    bytes.has(0, "RIFF") && bytes.has(8, "WEBP") && bytes.size >= 30 -> webpSize(bytes)
    else -> null
}

/** From the first frame header among the segments. */
private fun jpegSize(b: ByteArray): Pair<Int, Int>? {
    var at = 2
    while (at + 9 <= b.size) {
        if (b.at(at) != 0xff) return null
        val marker = b.at(at + 1)
        when {
            marker == 0xff -> { at++; continue } // padding
            marker in 0xc0..0xcf && marker != 0xc4 && marker != 0xc8 && marker != 0xcc -> return b.big(at + 7, 2) to b.big(at + 5, 2)
            marker == 0xda || marker == 0xd9 -> return null
        }
        at += 2 + b.big(at + 2, 2)
    }
    return null
}

private fun webpSize(b: ByteArray): Pair<Int, Int>? = when {
    b.has(12, "VP8X") -> b.little(24, 3) + 1 to b.little(27, 3) + 1
    b.has(12, "VP8L") && b.at(20) == 0x2f -> b.little(21, 4).let { (it and 0x3fff) + 1 to (it shr 14 and 0x3fff) + 1 }
    b.has(12, "VP8 ") && b.has(23, "\u009d\u0001\u002a") -> (b.little(26, 2) and 0x3fff) to (b.little(28, 2) and 0x3fff)
    else -> null
}

private fun ByteArray.at(i: Int) = this[i].toInt() and 0xff
private fun ByteArray.big(from: Int, count: Int) = (0 until count).fold(0) { n, i -> (n shl 8) or at(from + i) }
private fun ByteArray.little(from: Int, count: Int) = (count - 1 downTo 0).fold(0) { n, i -> (n shl 8) or at(from + i) }
private fun ByteArray.has(from: Int, text: String) = size >= from + text.length && text.indices.all { at(from + it) == text[it].code }
