package org.leanbitlab.files2.data.repo

import androidx.compose.runtime.Immutable

enum class CaseMode { KEEP, LOWER, UPPER, TITLE }

enum class RenameStatus { UNCHANGED, OK, INVALID, DUPLICATE, EXISTS }

@Immutable
data class RenameSource(val id: Long, val name: String, val isDir: Boolean)

/**
 * Template tokens: {name} (base name after find/replace), {ext} (extension without dot),
 * {n}, {nn}, {nnn}... (counter zero-padded to the number of n's).
 * The extension is kept as is unless the template uses {ext}.
 */
@Immutable
data class RenameRule(
    val find: String = "",
    val replace: String = "",
    val useRegex: Boolean = false,
    val ignoreCase: Boolean = false,
    val template: String = "{name}",
    val counterStart: Int = 1,
    val caseMode: CaseMode = CaseMode.KEEP,
)

@Immutable
data class RenamePreview(val id: Long, val oldName: String, val newName: String, val status: RenameStatus)

@Immutable
data class RenamePlan(val items: List<RenamePreview>, val error: String?) {
    val changeCount: Int get() = items.count { it.status == RenameStatus.OK }
    val blockedCount: Int get() = items.count {
        it.status == RenameStatus.INVALID || it.status == RenameStatus.DUPLICATE || it.status == RenameStatus.EXISTS
    }
    val canApply: Boolean get() = error == null && changeCount > 0 && blockedCount == 0
}

object BatchRenamer {
    private const val MAX_NAME_BYTES = 255
    private val TOKEN = Regex("""\{(name|ext|n+)\}""")

    /** Splits "photo.tar.gz" into ("photo.tar", "gz"); dirs and dotfiles like ".bashrc" have no extension. */
    fun split(name: String, isDir: Boolean): Pair<String, String> {
        val dot = name.lastIndexOf('.')
        return if (isDir || dot <= 0 || dot == name.length - 1) name to "" else name.substring(0, dot) to name.substring(dot + 1)
    }

    /**
     * Builds the preview for [sources] (in display order). [existingLower] holds the lowercased names
     * of every entry in the directory; matching is case-insensitive because Android shared storage is.
     */
    fun plan(sources: List<RenameSource>, rule: RenameRule, existingLower: Set<String>): RenamePlan {
        val regex = if (rule.useRegex && rule.find.isNotEmpty()) {
            val options = if (rule.ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
            try {
                Regex(rule.find, options)
            } catch (e: IllegalArgumentException) {
                return RenamePlan(sources.map { RenamePreview(it.id, it.name, it.name, RenameStatus.UNCHANGED) }, "Invalid pattern: ${e.message?.lineSequence()?.firstOrNull().orEmpty()}")
            }
        } else null

        val newNames = ArrayList<String>(sources.size)
        for ((index, src) in sources.withIndex()) {
            val (base, ext) = split(src.name, src.isDir)
            val replaced = when {
                rule.find.isEmpty() -> base
                regex != null -> try {
                    regex.replace(base, rule.replace)
                } catch (e: RuntimeException) {
                    return RenamePlan(sources.map { RenamePreview(it.id, it.name, it.name, RenameStatus.UNCHANGED) }, "Invalid replacement: ${e.message.orEmpty()}")
                }
                else -> base.replace(rule.find, rule.replace, rule.ignoreCase)
            }
            val counter = rule.counterStart.toLong() + index
            val usesExt = rule.template.contains("{ext}")
            val expanded = TOKEN.replace(rule.template.ifEmpty { "{name}" }) { m ->
                val token = m.groupValues[1]
                when {
                    token == "name" -> replaced
                    token == "ext" -> ext
                    else -> counter.toString().padStart(token.length, '0')
                }
            }
            val cased = applyCase(expanded, rule.caseMode)
            newNames += if (usesExt || ext.isEmpty()) cased else "$cased.$ext"
        }

        val targetCounts = HashMap<String, Int>()
        newNames.forEach { n -> targetCounts.merge(n.lowercase(), 1, Int::plus) }
        val items = sources.mapIndexed { i, src ->
            val target = newNames[i]
            val status = when {
                target == src.name -> RenameStatus.UNCHANGED
                !isValidName(target) -> RenameStatus.INVALID
                (targetCounts[target.lowercase()] ?: 0) > 1 -> RenameStatus.DUPLICATE
                target.lowercase() != src.name.lowercase() && target.lowercase() in existingLower -> RenameStatus.EXISTS
                else -> RenameStatus.OK
            }
            RenamePreview(src.id, src.name, target, status)
        }
        return RenamePlan(items, null)
    }

    fun isValidName(name: String): Boolean =
        name.isNotBlank() && name != "." && name != ".." &&
            name.none { it == '/' || it == '\u0000' } &&
            name.encodeToByteArray().size <= MAX_NAME_BYTES

    fun applyCase(s: String, mode: CaseMode): String = when (mode) {
        CaseMode.KEEP -> s
        CaseMode.LOWER -> s.lowercase()
        CaseMode.UPPER -> s.uppercase()
        CaseMode.TITLE -> buildString(s.length) {
            var startOfWord = true
            for (c in s) {
                append(if (startOfWord) c.uppercaseChar() else c.lowercaseChar())
                startOfWord = c == ' ' || c == '_' || c == '-' || c == '.' || c == '('
            }
        }
    }
}
