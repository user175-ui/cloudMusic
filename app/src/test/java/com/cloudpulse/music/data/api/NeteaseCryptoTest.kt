package com.cloudpulse.music.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NeteaseCryptoTest {

    @Test
    fun encryptWeApi_producesValidBase64And256HexKey() {
        val result = NeteaseCrypto.encryptWeApi("""{"id":12345,"csrf_token":""}""")
        assertTrue(result.params.isNotBlank())
        assertEquals(256, result.encSecKey.length)
        assertTrue(result.encSecKey.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun encryptEApi_producesUppercaseHexPayload() {
        val hex = NeteaseCrypto.encryptEApi(
            "/api/song/enhance/player/url/v1",
            """{"ids":"[12345]","level":"lossless"}"""
        )
        assertTrue(hex.isNotBlank())
        assertTrue(hex.length % 32 == 0) // AES block 16 bytes -> 32 hex chars
        assertTrue(hex.all { it in '0'..'9' || it in 'A'..'F' })
    }
}
