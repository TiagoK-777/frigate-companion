package io.github.frigatecompanion.data

import io.github.frigatecompanion.R
import androidx.annotation.StringRes
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** De onde vêm as atualizações. */
@Serializable
enum class UpdateChannel(@StringRes val label: Int, @StringRes val description: Int) {
    STABLE(R.string.channel_stable, R.string.channel_stable_desc),
    BETA(R.string.channel_beta, R.string.channel_beta_desc),
}

/**
 * Versão no formato semver: "0.3.0", "0.4.0-beta2", "0.3.0-beta4+3.cf8da0a.dirty".
 * O que vem depois do "+" (builds locais) é ignorado na comparação.
 */
data class AppVersion(val core: List<Int>, val preRelease: String?) : Comparable<AppVersion> {

    val isPreRelease: Boolean get() = preRelease != null

    override fun compareTo(other: AppVersion): Int {
        for (i in 0 until maxOf(core.size, other.core.size)) {
            val c = core.getOrElse(i) { 0 }.compareTo(other.core.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        // Versão final vem depois de qualquer pré-lançamento da mesma versão.
        return when {
            preRelease == other.preRelease -> 0
            preRelease == null -> 1
            other.preRelease == null -> -1
            else -> naturalCompare(preRelease, other.preRelease)
        }
    }

    override fun toString(): String = core.joinToString(".") + (preRelease?.let { "-$it" } ?: "")

    companion object {
        fun parse(text: String?): AppVersion? {
            val clean = text?.trim()?.removePrefix("v")?.substringBefore('+')?.takeIf { it.isNotEmpty() } ?: return null
            val core = clean.substringBefore('-').split('.').map { it.toIntOrNull() ?: return null }
            if (core.isEmpty()) return null
            return AppVersion(core, clean.substringAfter('-', "").takeIf { it.isNotEmpty() })
        }

        /** "beta10" > "beta4" (comparação natural, não letra a letra como no semver puro). */
        private fun naturalCompare(a: String, b: String): Int {
            val chunks = Regex("""\d+|\D+""")
            val pa = chunks.findAll(a).map { it.value }.toList()
            val pb = chunks.findAll(b).map { it.value }.toList()
            for (i in 0 until minOf(pa.size, pb.size)) {
                val x = pa[i]
                val y = pb[i]
                val c = if (x[0].isDigit() && y[0].isDigit()) {
                    x.toBigInteger().compareTo(y.toBigInteger())
                } else {
                    x.compareTo(y)
                }
                if (c != 0) return c
            }
            return pa.size.compareTo(pb.size)
        }
    }
}

/** Release do GitHub com o APK do app. */
data class AppRelease(
    val version: AppVersion,
    val tag: String,
    val preRelease: Boolean,
    val notes: String,
    val pageUrl: String?,
    val apkName: String,
    val apkUrl: String,
    val apkSize: Long,
    /** SHA-256 do APK informado pelo GitHub (hex minúsculo), se houver. */
    val apkSha256: String?,
) {
    companion object {
        /** Lê `GET /repos/{dono}/{repo}/releases`. Rascunhos e releases sem APK ficam de fora. */
        fun parseList(root: JsonElement): List<AppRelease> =
            (root as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::parse) } ?: emptyList()

        private fun parse(r: JsonObject): AppRelease? {
            if (r.bool("draft") == true) return null
            val tag = r.text("tag_name") ?: return null
            val version = AppVersion.parse(tag) ?: return null
            val apk = (r["assets"] as? JsonArray)
                ?.mapNotNull { it as? JsonObject }
                ?.firstOrNull { it.text("name")?.endsWith(".apk", ignoreCase = true) == true }
                ?: return null
            return AppRelease(
                version = version,
                tag = tag,
                preRelease = r.bool("prerelease") ?: version.isPreRelease,
                notes = r.text("body").orEmpty(),
                pageUrl = r.text("html_url"),
                apkName = apk.text("name") ?: return null,
                apkUrl = apk.text("browser_download_url") ?: return null,
                apkSize = (apk["size"] as? JsonPrimitive)?.longOrNull ?: 0L,
                apkSha256 = apk.text("digest")
                    ?.takeIf { it.startsWith("sha256:", ignoreCase = true) }
                    ?.substringAfter(':')
                    ?.lowercase(),
            )
        }

        /** A release mais nova do canal que seja mais nova que [current], ou null. */
        fun pickUpdate(releases: List<AppRelease>, channel: UpdateChannel, current: AppVersion?): AppRelease? =
            releases
                .filter { channel == UpdateChannel.BETA || !it.preRelease }
                .maxByOrNull { it.version }
                ?.takeIf { current == null || it.version > current }
    }
}

/**
 * Notas da release em texto simples: tira a marcação mais comum do Markdown que o GitHub
 * gera (negrito, títulos, links) para caber num Text.
 */
fun plainReleaseNotes(markdown: String): String =
    markdown
        .replace("\r\n", "\n")
        .replace(Regex("""\*\*(.+?)\*\*"""), "$1")
        .replace(Regex("""\[([^\]]+)]\([^)]+\)"""), "$1")
        .lines()
        .joinToString("\n") { it.trimEnd().removePrefix("## ").removePrefix("# ").replaceFirst(Regex("""^\* """), "• ") }
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()

private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
