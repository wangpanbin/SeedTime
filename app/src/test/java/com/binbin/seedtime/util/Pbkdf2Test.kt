package com.binbin.seedtime.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PBKDF2-HMAC-SHA256 标准向量（RFC 8018 §5.2 附录 / 公开测试集）。
 *
 * 手写实现的唯一意义就是「有标准向量可对」——这套用例是 Pbkdf2.kt 的存在理由。
 */
class Pbkdf2Test {

    private fun hex(bytes: ByteArray) = Pbkdf2.toHex(bytes)

    @Test
    fun `rfc 向量 c=1`() {
        val out = Pbkdf2.derive("password", "salt".toByteArray(), iterations = 1)
        assertEquals("120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b", hex(out))
    }

    @Test
    fun `rfc 向量 c=2`() {
        val out = Pbkdf2.derive("password", "salt".toByteArray(), iterations = 2)
        assertEquals("ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43", hex(out))
    }

    @Test
    fun `rfc 向量 c=4096`() {
        val out = Pbkdf2.derive("password", "salt".toByteArray(), iterations = 4096)
        assertEquals("c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a", hex(out))
    }

    @Test
    fun `派生长度不是 32 的整数倍时多块拼接`() {
        val out = Pbkdf2.derive("password", "salt".toByteArray(), iterations = 2, keyLengthBytes = 40)
        assertEquals(40, out.size)
        // 前 32 字节必须与单块结果一致，后 8 字节来自第二块
        val single = Pbkdf2.derive("password", "salt".toByteArray(), iterations = 2)
        assertTrue(hex(out).startsWith(hex(single)))
        assertTrue(hex(out) != hex(single))
    }

    @Test
    fun `盐不同则结果不同`() {
        val a = Pbkdf2.derive("1234", "aaaa".toByteArray(), iterations = 10)
        val b = Pbkdf2.derive("1234", "bbbb".toByteArray(), iterations = 10)
        assertTrue(hex(a) != hex(b))
    }

    @Test
    fun `十六进制编解码往返`() {
        val bytes = byteArrayOf(0, 1, 15, 16, 127, -128, -1)
        val text = Pbkdf2.toHex(bytes)
        assertEquals("00010f107f80ff", text)
        assertTrue(Pbkdf2.hexToBytes(text).contentEquals(bytes))
    }

    @Test
    fun `PinHasher 校验正确密码并拒绝错误密码`() {
        val salt = PinHasher.newSalt()
        val hash = PinHasher.hash("246810", salt)
        assertTrue(PinHasher.verify("246810", salt, hash))
        assertTrue(!PinHasher.verify("246811", salt, hash))
        assertTrue(!PinHasher.verify("246810", "", hash))
    }
}
