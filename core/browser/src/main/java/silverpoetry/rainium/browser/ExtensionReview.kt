package silverpoetry.rainium.browser

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import java.util.Base64

/** Preview the exact archive later served to Chromium. Installation remains the engine's decision. */
class ExtensionReview private constructor(
    val name: String, val version: String,
    val requiredPermissions: List<String>, val requiredHosts: List<String>,
    val contentScriptScopes: List<ScriptScope>,
    val optionalPermissions: List<String>, val optionalHosts: List<String>,
    val signerId: String?, val matchesListing: Boolean,
) {
    // Each content script has independent filters. An exclusion never applies to another rule.
    data class ScriptScope(
        val matches: List<String>, val excluded: List<String>,
        val includeGlobs: List<String>, val excludeGlobs: List<String>,
        val allFrames: Boolean, val blankFrames: Boolean, val relatedFrames: Boolean,
    )

    companion object {
        private const val MAX_ARCHIVE = Crx3Package.MAX_ARCHIVE
        private const val MAX_MESSAGES = 1 shl 20
        private const val MAX_MANIFEST = 256 * 1024

        @JvmStatic fun snapshot(input: InputStream, target: File): ExtensionReview {
            val buffer = ByteArray(16384)
            target.outputStream().use { output ->
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(count > 0)
                    total += count
                    require(total <= MAX_ARCHIVE)
                    output.write(buffer, 0, count)
                }
            }
            return inspect(target, null)
        }

        /** Verify the exact signed payload before inspecting its manifest or offering installation. */
        @JvmStatic fun signedSnapshot(input: InputStream, target: File, expectedId: String?): ExtensionReview {
            val signer = Crx3Package.extract(input, target, expectedId)
            return inspect(target, signer, expectedId != null)
        }

        private fun readJson(zip: ZipFile, path: String, maximum: Int): JSONObject {
            val entry = requireNotNull(zip.getEntry(path))
            require(!entry.isDirectory && entry.size in 1..maximum.toLong())
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(16384)
            zip.getInputStream(entry).use { stream ->
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    require(count > 0 && bytes.size() + count <= maximum)
                    bytes.write(buffer, 0, count)
                }
            }
            return JSONObject(bytes.toByteArray().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF"))
        }

        private fun localizedName(zip: ZipFile, json: JSONObject): String {
            val raw = clean(json.getString("name"))
            val key = Regex("__MSG_([a-zA-Z0-9_]{1,120})__").matchEntire(raw)?.groupValues?.get(1) ?: return raw
            val locales = listOf("zh_CN", "zh", json.optString("default_locale"), "en")
            for (locale in locales.distinct()) {
                if (!locale.matches(Regex("[a-zA-Z0-9_-]{2,24}"))) continue
                val path = "_locales/" + locale + "/messages.json"
                if (zip.getEntry(path) == null) continue
                val messages = readJson(zip, path, MAX_MESSAGES)
                val entry = messages.keys().asSequence().firstOrNull { it.equals(key, ignoreCase = true) } ?: continue
                val name = messages.optJSONObject(entry)?.optString("message") ?: continue
                if (name.isNotBlank()) return clean(name)
            }
            return raw
        }

        private fun inspect(target: File, signer: String?, matchesListing: Boolean = false): ExtensionReview {
            val (json, name) = ZipFile(target).use { zip ->
                require(zip.size() in 1..8192)
                val names = HashSet<String>()
                var size = 0L
                for (entry in zip.entries()) {
                    val path = entry.name.removeSuffix("/")
                    require(path.length in 1..1024 && path.none { it == '\\' || it.isISOControl() })
                    require(path.split('/').none { it.isEmpty() || it == "." || it == ".." })
                    require(names.add(path) && entry.size in 0..(96L shl 20) && !path.contains(':'))
                    size += entry.size
                    require(size <= (96L shl 20))
                }
                val manifest = readJson(zip, "manifest.json", MAX_MANIFEST)
                require(manifest.getInt("manifest_version") == 3)
                if (signer != null && manifest.has("key")) {
                    val encoded = manifest.getString("key").filterNot { it.isWhitespace() }
                    require(encoded.length in 32..12000)
                    require(Crx3Package.keyId(Base64.getDecoder().decode(encoded)) == signer)
                }
                manifest to localizedName(zip, manifest)
            }
            val version = clean(json.getString("version"))
            val rules = buildList {
                if (json.has("content_scripts")) {
                    val scripts = json.getJSONArray("content_scripts")
                    repeat(scripts.length()) {
                        val rule = scripts.getJSONObject(it)
                        add(ScriptScope(
                            fields(rule, "matches").also { require(it.isNotEmpty()) },
                            fields(rule, "exclude_matches"), fields(rule, "include_globs"),
                            fields(rule, "exclude_globs"), rule.optBoolean("all_frames"),
                            rule.optBoolean("match_about_blank"), rule.optBoolean("match_origin_as_fallback"),
                        ))
                    }
                }
            }
            return ExtensionReview(
                name = name, version = version,
                requiredPermissions = fields(json, "permissions"),
                requiredHosts = fields(json, "host_permissions"),
                contentScriptScopes = rules.distinct(),
                optionalPermissions = fields(json, "optional_permissions"),
                optionalHosts = fields(json, "optional_host_permissions"),
                signerId = signer, matchesListing = matchesListing,
            )
        }

        private fun clean(value: String): String {
            require(value.isNotBlank() && value.length <= 512 &&
                value.none { it.isISOControl() || it.category == CharCategory.FORMAT })
            return value
        }

        private fun fields(json: JSONObject, field: String): List<String> {
            if (!json.has(field)) return emptyList()
            val array = json.getJSONArray(field)
            return List(array.length()) { clean(array.get(it) as String) }.distinct()
        }
    }
}
