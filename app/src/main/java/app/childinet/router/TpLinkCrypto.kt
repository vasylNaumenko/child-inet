package app.childinet.router

import java.math.BigInteger
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Публичный RSA-ключ роутера: модуль и экспонента в hex, как он их отдаёт. */
data class RsaKey(val nHex: String, val eHex: String)

/**
 * Шифрование веб-интерфейса TP-Link (Archer AX23 v2, прошивка 1.10.x), повторено по его JS:
 * запрос шифруется AES-128-CBC случайным ключом из цифр, подпись — RSA (PKCS#1 v1.5) кусками по 53 символа.
 */
class TpLinkCrypto(
    private val hash: String,
    private val seq: Long,
    private val signKey: RsaKey,
    private val random: SecureRandom = SecureRandom(),
) {
    val aesKey: String = digits(16, random)
    val aesIv: String = digits(16, random)

    /** То, что уходит телом POST: `sign=…&data=…`. */
    fun encryptRequest(plain: String, withAesKey: Boolean): String {
        val data = aesEncrypt(plain)
        val sign = signature(seq + data.length, withAesKey)
        return "sign=$sign&data=" + URLEncoder.encode(data, "UTF-8")
    }

    fun signature(s: Long, withAesKey: Boolean): String {
        var text = "h=$hash&s=$s"
        if (withAesKey) text = "k=$aesKey&i=$aesIv&$text"
        return text.chunked(53).joinToString("") { rsaEncryptHex(it, signKey, random) }
    }

    fun aesEncrypt(plain: String): String =
        Base64.getEncoder().encodeToString(cipher(Cipher.ENCRYPT_MODE).doFinal(plain.toByteArray(Charsets.UTF_8)))

    fun aesDecrypt(b64: String): String =
        String(cipher(Cipher.DECRYPT_MODE).doFinal(Base64.getDecoder().decode(b64.trim())), Charsets.UTF_8)

    private fun cipher(mode: Int) = Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
        init(
            mode,
            SecretKeySpec(aesKey.toByteArray(Charsets.UTF_8), "AES"),
            IvParameterSpec(aesIv.toByteArray(Charsets.UTF_8)),
        )
    }

    companion object {
        /** В подписи — md5("admin" + пароль); SHA-256 веб-интерфейс берёт только для региона SG. */
        fun passwordHash(password: String): String =
            MessageDigest.getInstance("MD5").digest("admin$password".toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }

        /** RSA с паддингом PKCS#1 v1.5 (тип 2), результат — hex на всю длину модуля, как в JS роутера. */
        fun rsaEncryptHex(text: String, key: RsaKey, random: SecureRandom = SecureRandom()): String {
            val n = BigInteger(key.nHex, 16)
            val e = BigInteger(key.eHex, 16)
            val k = (n.bitLength() + 7) / 8
            val m = text.toByteArray(Charsets.UTF_8)
            require(m.size <= k - 11) { "Слишком длинное сообщение для RSA" }
            val em = ByteArray(k)
            em[1] = 2
            val psLen = k - m.size - 3
            for (i in 0 until psLen) {
                var b: Int
                do b = random.nextInt(256) while (b == 0)
                em[2 + i] = b.toByte()
            }
            System.arraycopy(m, 0, em, 3 + psLen, m.size)
            val c = BigInteger(1, em).modPow(e, n)
            return c.toString(16).padStart(maxOf(k * 2, key.nHex.length), '0')
        }

        /** Как encodeURIComponent в JS. */
        fun encodeComponent(s: String): String =
            URLEncoder.encode(s, "UTF-8")
                .replace("+", "%20")
                .replace("%21", "!")
                .replace("%27", "'")
                .replace("%28", "(")
                .replace("%29", ")")
                .replace("%7E", "~")

        /** Тело запроса до шифрования: `k=v&k=v` в порядке ключей, null пропускаются. */
        fun form(params: List<Pair<String, Any?>>): String =
            params.filter { it.second != null }
                .joinToString("&") { (k, v) -> encodeComponent(k) + "=" + encodeComponent(v.toString()) }

        private fun digits(count: Int, random: SecureRandom) =
            buildString { repeat(count) { append(random.nextInt(10)) } }
    }
}
