package silverpoetry.rainium.browser

import java.io.InputStream
import java.io.OutputStream

/** No engine credentials, permission decisions, sessions or executable files
 * have a portable section. Nothing in an archive can request a network access. */
enum class BackupSection { BOOKMARKS, HISTORY, HOME, TOOLBARS, SEARCH, OPTIONS }

/** No raw column values in an exception crossing the data boundary. */
class UnreadableLibrary(val section: BackupSection) : java.io.IOException("Unreadable library record")

data class BackupPart(
    val section: BackupSection,
    val count: Int,
    val existing: Int = 0,
    val noSpace: Int = 0,
    val details: List<String> = emptyList(),
) {
    val added get() = count - existing - noSpace
    init {
        require(count >= 0 && existing in 0..count && noSpace in 0..count-existing)
    }
}

data class TransferSummary(val parts: List<BackupPart>) {
    init { require(parts.isNotEmpty() && parts.distinctBy { it.section }.size == parts.size) }
    val sections get() = parts.mapTo(linkedSetOf()) { it.section }
}

/** A validated snapshot owned by the UI. Never reopen the user's document on commit. */
interface ImportPlan {
    val preview: TransferSummary
    suspend fun apply(choices: Set<BackupSection>): TransferSummary
}

/** Caller supplies document streams on the IO dispatcher. No URI grants are retained. */
interface ProfileTransfer {
    suspend fun export(choices: Set<BackupSection>, output: OutputStream): TransferSummary
    suspend fun preview(input: InputStream): ImportPlan
}

class ProfileChangedException : IllegalStateException("Profile settings changed during import preview")
