package com.binbin.seedtime.util

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * PBKDF2-HMAC-SHA256 密钥派生（RFC 8018 §5.2）。
 *
 * 为什么手写而不用 javax.crypto.spec.PBEKeySpec：
 * - Android 的 android.jar stub 里 PBEKeySpec 的 PBEParameterSpec / PRINTABLE_ASCII 不可用；
 * - PBKDF2WithHmacSHA256 在部分 ROM 上的支持并不一致。
 * 手写后所有 API 24+ 设备行为一致，且有标准测试向量可验证。
 */
object Pbkdf2 {

    private const val MAC_ALGORITHM = "HmacSHA256"
    private const val HASH_LENGTH = 32

    const val DEFAULT_ITERATIONS = 120_000

    /**
     * @param password 口令（按 UTF-8 取字节）
     * @param salt 盐
     * @param iterations 迭代次数
     * @param keyLengthBytes 派生密钥长度（字节）
     */
    fun derive(
        password: String,
        salt: ByteArray,
        iterations: Int = DEFAULT_ITERATIONS,
        keyLengthBytes: Int = HASH_LENGTH
    ): ByteArray {
        require(iterations > 0) { "iterations must be positive" }
        require(keyLengthBytes > 0) { "keyLengthBytes must be positive" }

        val mac = Mac.getInstance(MAC_ALGORITHM)
        mac.init(SecretKeySpec(password.toByteArray(Charsets.UTF_8), MAC_ALGORITHM))

        val out = ByteArray(keyLengthBytes)
        var offset = 0
        var block = 1
        while (offset < keyLengthBytes) {
            mac.reset()
            mac.update(salt)
            mac.update(intToBytes(block))
            var u = mac.doFinal()
            val t = u.copyOf()
            for (round in 2..iterations) {
                mac.reset()
                u = mac.doFinal(u)
                for (i in t.indices) {
                    t[i] = (t[i].toInt() xor u[i].toInt()).toByte()
                }
            }
            val n = minOf(t.size, keyLengthBytes - offset)
            System.arraycopy(t, 0, out, offset, n)
            offset += n
            block += 1
        }
        return out
    }

    private fun intToBytes(value: Int): ByteArray = byteArrayOf(
        (value ushr 24).toByte(),
        (value ushr 16).toByte(),
        (value ushr 8).toByte(),
        value.toByte()
    )

    /**
     * 十六进制编码。Byte 必须先与 0xFF 再转十六进制，
     * 直接用 String.format("%02x", byte) 会把高位符号扩展成 16 位宽度。
     */
    fun toHex(bytes: ByteArray): String {
        val digits = "0123456789abcdef"
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = digits[v ushr 4]
            out[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(out)
    }

    fun hexToBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            // 必须用 radix 16：Char.digitToIntOrNull() 默认是十进制，
            // 会把 a-f 当成非法字符返回 null（旧实现在这里静默变成 0，
            // 导致盐 / IV 解码错误——单测 `十六进制编解码往返` 就是因此报错的）。
            val high = Character.digit(hex[i * 2], 16).coerceAtLeast(0)
            val low = Character.digit(hex[i * 2 + 1], 16).coerceAtLeast(0)
            out[i] = ((high shl 4) or low).toByte()
        }
        return out
    }
}
