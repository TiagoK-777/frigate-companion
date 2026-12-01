package io.github.frigatecompanion.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    private fun v(text: String) = AppVersion.parse(text)!!

    @Test
    fun `compara versões no formato semver`() {
        assertTrue(v("0.4.0") > v("0.3.0"))
        assertTrue(v("0.3.0") > v("0.3.0-beta4"))
        assertTrue(v("0.3.0-beta10") > v("0.3.0-beta4"))
        assertTrue(v("0.3.0-rc1") > v("0.3.0-beta9"))
        assertTrue(v("0.10.0") > v("0.9.9"))
        assertEquals(0, v("v0.3.0-beta4").compareTo(v("0.3.0-beta4+3.cf8da0a.dirty")))
        assertEquals(0, v("1.0").compareTo(v("1.0.0")))
        assertNull(AppVersion.parse("dev"))
        assertNull(AppVersion.parse(""))
    }

    private val releasesJson = """
        [{"tag_name": "v0.4.0-beta1", "draft": false, "prerelease": true, "body": "**Full Changelog**: [link](https://x)",
          "html_url": "https://github.com/o/r/releases/tag/v0.4.0-beta1",
          "assets": [{"name": "frigate-companion-0.4.0-beta1.apk", "size": 5438678,
                      "browser_download_url": "https://github.com/o/r/releases/download/v0.4.0-beta1/a.apk",
                      "digest": "sha256:D89835A6"}]},
         {"tag_name": "v0.5.0", "draft": true, "prerelease": false, "assets": [{"name": "x.apk", "browser_download_url": "u"}]},
         {"tag_name": "v0.3.1", "draft": false, "prerelease": false, "body": "",
          "assets": [{"name": "notas.txt", "browser_download_url": "u"}]},
         {"tag_name": "v0.3.0", "draft": false, "prerelease": false, "body": "",
          "assets": [{"name": "frigate-companion-0.3.0.apk", "size": 1, "browser_download_url": "https://u/0.3.0.apk"}]}]
    """

    @Test
    fun `lê releases e ignora rascunhos e releases sem APK`() {
        val list = AppRelease.parseList(Json.parseToJsonElement(releasesJson))
        assertEquals(listOf("v0.4.0-beta1", "v0.3.0"), list.map { it.tag })
        val beta = list[0]
        assertTrue(beta.preRelease)
        assertEquals("d89835a6", beta.apkSha256)
        assertEquals(5438678L, beta.apkSize)
        assertNull(list[1].apkSha256)
    }

    @Test
    fun `escolhe a atualização conforme o canal`() {
        val list = AppRelease.parseList(Json.parseToJsonElement(releasesJson))
        assertEquals("v0.3.0", AppRelease.pickUpdate(list, UpdateChannel.STABLE, v("0.2.0"))?.tag)
        assertEquals("v0.4.0-beta1", AppRelease.pickUpdate(list, UpdateChannel.BETA, v("0.2.0"))?.tag)
        // Quem está no beta de 0.3.0 recebe a 0.3.0 final pelo canal estável.
        assertEquals("v0.3.0", AppRelease.pickUpdate(list, UpdateChannel.STABLE, v("0.3.0-beta4"))?.tag)
        // Nada mais novo: sem atualização (nem "downgrade" do beta para a estável).
        assertNull(AppRelease.pickUpdate(list, UpdateChannel.STABLE, v("0.4.0-beta1")))
        assertNull(AppRelease.pickUpdate(list, UpdateChannel.BETA, v("0.4.0-beta1+2.abc")))
    }

    @Test
    fun `notas da release em texto simples`() {
        assertEquals(
            "O que mudou\n• Aba Revisão por fulano\n\nFull Changelog: comparação",
            plainReleaseNotes("## O que mudou\r\n* Aba Revisão por fulano\r\n\r\n\r\n**Full Changelog**: [comparação](https://x)"),
        )
        assertFalse(plainReleaseNotes("**a**").contains("*"))
    }
}
