package com.cloudpulse.music.data.api

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 网易云音乐客户端直连精简加解密工具（支持 weapi 与 eapi）。
 */
object NeteaseCrypto {

    private const val PRESET_KEY = "0CoJUm6Qyw8W8jud"
    private const val IV = "0102030405060708"
    private const val EAPI_KEY = "e82ckenh8dichen8"
    private const val BASE62 = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    private const val RSA_PUB_EXPONENT = "010001"
    private const val RSA_MODULUS =
        "00e0b509f6259df8642dbc35662901477df22677ec152b5ff68ace615bb7b725152b3ab17a876aea8a5aa76d2e417629ec4ee341f56135fccf695280104e0312ecbda92557c93870114af6c9d05c4f7f0c3685b7a46bee255932575cce10b424d813cfe4875d3e82047b97ddef52741d546b8e289dc6935b3ece0462db0a22b8e7"

    private val secureRandom = SecureRandom()

    data class WeApiParams(val params: String, val encSecKey: String)

    fun encryptWeApi(jsonText: String): WeApiParams {
        val secretKey = generateRandomKey(16)
        val firstPass = aesCbcEncryptBase64(jsonText, PRESET_KEY)
        val params = aesCbcEncryptBase64(firstPass, secretKey)
        val encSecKey = rsaEncrypt(secretKey.reversed())
        return WeApiParams(params = params, encSecKey = encSecKey)
    }

    fun encryptEApi(apiPath: String, jsonText: String): String {
        val message = "nobody${apiPath}use${jsonText}md5forencrypt"
        val digest = md5Hex(message)
        val payload = "${apiPath}-36cd479b6b5-${jsonText}-36cd479b6b5-${digest}"
        return aesEcbEncryptHex(payload, EAPI_KEY)
    }

    internal fun generateRandomKey(length: Int): String {
        val sb = StringBuilder(length)
        repeat(length) {
            sb.append(BASE62[secureRandom.nextInt(BASE62.length)])
        }
        return sb.toString()
    }

    private fun aesCbcEncryptBase64(plainText: String, key: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        val keySpec = SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES")
        val ivSpec = IvParameterSpec(IV.toByteArray(Charsets.UTF_8))
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, ivSpec)
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(encrypted)
    }

    private fun aesEcbEncryptHex(plainText: String, key: String): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        val keySpec = SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec)
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return encrypted.joinToString("") { "%02X".format(it) }
    }

    private fun rsaEncrypt(text: String): String {
        val textHex = text.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format(it) }
        val biText = BigInteger(textHex, 16)
        val biEx = BigInteger(RSA_PUB_EXPONENT, 16)
        val biMod = BigInteger(RSA_MODULUS, 16)
        val encrypted = biText.modPow(biEx, biMod).toString(16)
        return encrypted.padStart(256, '0')
    }

    private fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
