package com.binbin.seedtime.util

import java.security.SecureRandom

/**
 * 紧急退出 PIN 的加盐哈希。
 *
 * 用 PBKDF2-HMAC-SHA256 派生（本机 javax.crypto 自带，无三方依赖）。
 * 存的是派生结果，不是明文 PIN；盐每次生成随机值并一并存储。
 */
object PinHasher {

    private const val SALT_LENGTH = 16

    /** 生成 16 字节随机盐，返回 32 位十六进制文本 */
    fun newSalt(): String {
        val bytes = ByteArray(SALT_LENGTH)
        SecureRandom().nextBytes(bytes)
        return Pbkdf2.toHex(bytes)
    }

    /** 派生结果为 64 位十六进制文本 */
    fun hash(pin: String, salt: String): String {
        val key = Pbkdf2.derive(pin, Pbkdf2.hexToBytes(salt))
        return Pbkdf2.toHex(key)
    }

    fun verify(pin: String, salt: String, expectedHash: String): Boolean {
        if (salt.isEmpty() || expectedHash.isEmpty()) return false
        return constantTimeEquals(hash(pin, salt), expectedHash)
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }
}
