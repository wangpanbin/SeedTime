package com.binbin.seedtime.domain.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleasePayloadTest {

    private val fullJson = """
        {
          "tag_name": "v1.0.1",
          "name": "种时光 v1.0.1",
          "body": "账本按周聚合\n顺手修了 DST 下的日期偏移",
          "html_url": "https://github.com/wangpanbin/SeedTime/releases/tag/v1.0.1",
          "assets": [
            {
              "name": "SeedTime-v1.0.1.apk.sha256",
              "browser_download_url": "https://example.com/checksum"
            },
            {
              "name": "SeedTime-v1.0.1.apk",
              "browser_download_url": "https://github.com/wangpanbin/SeedTime/releases/download/v1.0.1/SeedTime-v1.0.1.apk"
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `正常载荷取到版本号与 apk 链接`() {
        val payload = ReleaseParser.parse(fullJson)
        assertEquals("v1.0.1", payload?.tag)
        assertEquals("1.0.1", payload?.version)
        assertEquals("种时光 v1.0.1", payload?.title)
        assertEquals(
            "https://github.com/wangpanbin/SeedTime/releases/download/v1.0.1/SeedTime-v1.0.1.apk",
            payload?.apkUrl
        )
        assertEquals(
            "https://github.com/wangpanbin/SeedTime/releases/tag/v1.0.1",
            payload?.htmlUrl
        )
    }

    @Test
    fun `没有 assets 时 apkUrl 为 null 但载荷仍可用`() {
        val payload = ReleaseParser.parse(
            """{"tag_name":"v2.0.0","html_url":"https://example.com/r"}"""
        )
        assertEquals("2.0.0", payload?.version)
        assertNull(payload?.apkUrl)
        assertEquals("https://example.com/r", payload?.htmlUrl)
    }

    @Test
    fun `资产里没有 apk 时 apkUrl 为 null`() {
        val payload = ReleaseParser.parse(
            """{"tag_name":"v2.0.0","assets":[{"name":"notes.txt","browser_download_url":"https://example.com/n"}]}"""
        )
        assertNull(payload?.apkUrl)
    }

    @Test
    fun `apk 资产缺少下载链接时 apkUrl 为 null`() {
        val payload = ReleaseParser.parse(
            """{"tag_name":"v2.0.0","assets":[{"name":"SeedTime.apk"}]}"""
        )
        assertNull(payload?.apkUrl)
    }

    @Test
    fun `大写扩展名也算 apk`() {
        val payload = ReleaseParser.parse(
            """{"tag_name":"v2.0.0","assets":[{"name":"SeedTime.APK","browser_download_url":"https://example.com/a"}]}"""
        )
        assertEquals("https://example.com/a", payload?.apkUrl)
    }

    @Test
    fun `坏 JSON 与空输入返回 null`() {
        assertNull(ReleaseParser.parse(null))
        assertNull(ReleaseParser.parse(""))
        assertNull(ReleaseParser.parse("   "))
        assertNull(ReleaseParser.parse("not json"))
        assertNull(ReleaseParser.parse("""{"message":"Not Found"}"""))
        assertNull(ReleaseParser.parse("""{"tag_name":""}"""))
    }
}
