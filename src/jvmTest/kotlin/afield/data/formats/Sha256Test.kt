package afield.data.formats

import kotlin.test.Test
import kotlin.test.assertEquals

class Sha256Test {
    @Test
    fun bytesTextAndStreamAgreeWithThePublishedVector() {
        val abc = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        assertEquals(abc, sha256Hex("abc"))
        assertEquals(abc, sha256Hex("abc".toByteArray()))
        assertEquals(abc, sha256Hex("abc".toByteArray().inputStream()))
        val long = ByteArray(200_000) { it.toByte() }
        assertEquals(sha256Hex(long), sha256Hex(long.inputStream()))
    }
}
