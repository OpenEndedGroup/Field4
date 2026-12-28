package afield.data.formats

import java.io.InputStream
import java.security.MessageDigest
import java.util.HexFormat

/** The SHA-256 of [bytes] as 64 lowercase hex characters. */
internal fun sha256Hex(bytes: ByteArray): String = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))

/** The SHA-256 of the UTF-8 bytes of [text] as 64 lowercase hex characters. */
internal fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

/** The SHA-256 of everything left in [input], read in blocks, as 64 lowercase hex characters. The caller closes [input]. */
internal fun sha256Hex(input: InputStream): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(1 shl 16)
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        digest.update(buffer, 0, n)
    }
    return HexFormat.of().formatHex(digest.digest())
}
