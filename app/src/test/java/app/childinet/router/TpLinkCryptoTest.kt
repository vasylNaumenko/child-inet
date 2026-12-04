package app.childinet.router

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import javax.crypto.Cipher

class TpLinkCryptoTest {
    private val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(512) }.generateKeyPair()
    private val pub = pair.public as RSAPublicKey
    private val key = RsaKey(pub.modulus.toString(16), pub.publicExponent.toString(16))

    private fun rsaDecrypt(hex: String): String {
        val c = Cipher.getInstance("RSA/ECB/PKCS1Padding").apply { init(Cipher.DECRYPT_MODE, pair.private as RSAPrivateKey) }
        return String(c.doFinal(BigInteger(hex, 16).toByteArray().let { if (it.size > 64) it.copyOfRange(it.size - 64, it.size) else it }))
    }

    // Non-ASCII test strings on purpose: they check UTF-8 handling.
    @Test
    fun rsaIsStandardPkcs1AndFullLength() {
        val hex = TpLinkCrypto.rsaEncryptHex("секрет-123", key)
        assertEquals(128, hex.length)
        assertEquals("секрет-123", rsaDecrypt(hex))
    }

    @Test
    fun signatureIsChunkedBy53AndCarriesAesKeyOnLogin() {
        val crypto = TpLinkCrypto(hash = "0".repeat(32), seq = 1000, signKey = key)
        val sign = crypto.signature(1024, withAesKey = true)
        val expected = "k=${crypto.aesKey}&i=${crypto.aesIv}&h=${"0".repeat(32)}&s=1024"
        assertEquals(0, sign.length % 128)
        assertEquals(expected, sign.chunked(128).joinToString("") { rsaDecrypt(it) })
        assertEquals("h=${"0".repeat(32)}&s=7", crypto.signature(7, withAesKey = false).let { rsaDecrypt(it) })
    }

    @Test
    fun aesRoundTripAndDigitKeys() {
        val crypto = TpLinkCrypto(hash = "x", seq = 1, signKey = key)
        assertTrue(crypto.aesKey.matches(Regex("\\d{16}")) && crypto.aesIv.matches(Regex("\\d{16}")))
        assertEquals("operation=read&x=Профиль", crypto.aesDecrypt(crypto.aesEncrypt("operation=read&x=Профиль")))
    }

    @Test
    fun requestBodyLengthInSignatureUsesBase64Length() {
        val crypto = TpLinkCrypto(hash = "h", seq = 500, signKey = key)
        val body = crypto.encryptRequest("operation=load", withAesKey = false)
        val data = java.net.URLDecoder.decode(body.substringAfter("&data="), "UTF-8")
        val sign = body.substringAfter("sign=").substringBefore("&data=")
        assertEquals("h=h&s=${500 + data.length}", rsaDecrypt(sign))
        assertEquals("operation=load", crypto.aesDecrypt(data))
    }

    @Test
    fun formLikeJs() {
        assertEquals(
            "operation=write&owner_id=3&internet_blocked=true",
            TpLinkCrypto.form(listOf("operation" to "write", "owner_id" to "3", "internet_blocked" to true, "skip" to null)),
        )
        assertEquals("a%20b!'()~%2B%2F", TpLinkCrypto.encodeComponent("a b!'()~+/"))
    }

    @Test
    fun md5Hash() {
        // md5("admin" + "password")
        assertEquals("21232f297a57a5a743894a0e4a801fc3".length, TpLinkCrypto.passwordHash("password").length)
        assertEquals(java.security.MessageDigest.getInstance("MD5").digest("adminpassword".toByteArray())
            .joinToString("") { "%02x".format(it) }, TpLinkCrypto.passwordHash("password"))
    }
}
