package org.leanbitlab.files2.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchRenamerTest {

    private fun src(vararg names: String): List<RenameSource> =
        names.mapIndexed { i, n -> RenameSource(i.toLong() + 1, n, isDir = false) }

    private fun plan(sources: List<RenameSource>, rule: RenameRule, extra: Set<String> = emptySet()): RenamePlan =
        BatchRenamer.plan(sources, rule, sources.map { it.name.lowercase() }.toSet() + extra)

    private fun names(p: RenamePlan) = p.items.map { it.newName }
    private fun statuses(p: RenamePlan) = p.items.map { it.status }

    @Test
    fun counterIsZeroPaddedAndStartsAtCounterStart() {
        val p = plan(src("a.jpg", "b.jpg"), RenameRule(template = "IMG_{nnn}", counterStart = 9))
        assertEquals(listOf("IMG_009.jpg", "IMG_010.jpg"), names(p))
        assertEquals(listOf(RenameStatus.OK, RenameStatus.OK), statuses(p))
        assertTrue(p.canApply)
    }

    @Test
    fun plainFindReplaceHonoursIgnoreCase() {
        assertEquals(listOf("my_file.txt"), names(plan(src("my file.txt"), RenameRule(find = " ", replace = "_"))))
        assertEquals(listOf("Photo.JPG"), names(plan(src("Photo.JPG"), RenameRule(find = "photo", replace = "pic"))))
        assertEquals(listOf("pic.JPG"), names(plan(src("Photo.JPG"), RenameRule(find = "photo", replace = "pic", ignoreCase = true))))
    }

    @Test
    fun regexReplaceSupportsGroupsAndLeavesExtensionAlone() {
        val rule = RenameRule(find = """IMG_(\d{4})(\d{2})(\d{2})""", replace = "$1-$2-$3", useRegex = true)
        assertEquals(listOf("2024-01-31.jpg"), names(plan(src("IMG_20240131.jpg"), rule)))
    }

    @Test
    fun invalidRegexOrReplacementBlocksTheWholePlan() {
        val badPattern = plan(src("a.txt", "b.txt"), RenameRule(find = "(", useRegex = true))
        assertTrue(badPattern.error.orEmpty().startsWith("Invalid pattern"))
        assertTrue(badPattern.items.all { it.status == RenameStatus.UNCHANGED })
        assertFalse(badPattern.canApply)

        val badReplacement = plan(src("a.txt"), RenameRule(find = "a", replace = "$9", useRegex = true))
        assertNotNull(badReplacement.error)
        assertTrue(badReplacement.error.orEmpty().startsWith("Invalid replacement"))
        assertFalse(badReplacement.canApply)
    }

    @Test
    fun caseModesApplyToNameButKeepExtension() {
        assertEquals(listOf("My Holiday-Photo.JPG"), names(plan(src("my holiday-PHOTO.JPG"), RenameRule(caseMode = CaseMode.TITLE))))
        assertEquals(listOf("ABC.txt"), names(plan(src("abc.txt"), RenameRule(caseMode = CaseMode.UPPER))))
        assertEquals(listOf("abc.TXT"), names(plan(src("ABC.TXT"), RenameRule(caseMode = CaseMode.LOWER))))
    }

    @Test
    fun caseOnlyRenameIsOkNotExists() {
        val p = plan(src("ABC.TXT"), RenameRule(caseMode = CaseMode.LOWER))
        assertEquals(RenameStatus.OK, p.items.single().status)
        assertTrue(p.canApply)
    }

    @Test
    fun extensionSplitSkipsDirsDotfilesAndTrailingDot() {
        assertEquals("photo.tar" to "gz", BatchRenamer.split("photo.tar.gz", isDir = false))
        assertEquals(".bashrc" to "", BatchRenamer.split(".bashrc", isDir = false))
        assertEquals("trailing." to "", BatchRenamer.split("trailing.", isDir = false))
        assertEquals("my.folder" to "", BatchRenamer.split("my.folder", isDir = true))

        val dir = listOf(RenameSource(1, "my.folder", isDir = true))
        assertEquals(listOf("my.folder_x"), names(plan(dir, RenameRule(template = "{name}_x"))))
        assertEquals(listOf(".bashrc.bak"), names(plan(src(".bashrc"), RenameRule(template = "{name}.bak"))))
    }

    @Test
    fun extTokenReplacesAutomaticExtension() {
        assertEquals(listOf("mp3_song"), names(plan(src("song.mp3"), RenameRule(template = "{ext}_{name}"))))
        assertEquals(listOf("song.mp3"), names(plan(src("song.mp3"), RenameRule(template = ""))))
    }

    @Test
    fun duplicateTargetsAreBlocked() {
        val p = plan(src("a.txt", "b.txt"), RenameRule(template = "same"))
        assertEquals(listOf(RenameStatus.DUPLICATE, RenameStatus.DUPLICATE), statuses(p))
        assertEquals(2, p.blockedCount)
        assertFalse(p.canApply)
    }

    @Test
    fun existingNameIsBlockedCaseInsensitively() {
        val p = plan(src("a.txt"), RenameRule(find = "a", replace = "B"), extra = setOf("b.txt"))
        assertEquals("B.txt", p.items.single().newName)
        assertEquals(RenameStatus.EXISTS, p.items.single().status)
        assertFalse(p.canApply)
    }

    @Test
    fun invalidNamesAreBlocked() {
        assertEquals(RenameStatus.INVALID, plan(src("a.txt"), RenameRule(find = "a", replace = "x/y")).items.single().status)
        val dir = listOf(RenameSource(1, "a", isDir = true))
        assertEquals(RenameStatus.INVALID, plan(dir, RenameRule(find = "a", replace = "")).items.single().status)
        assertEquals(RenameStatus.INVALID, plan(src("a.txt"), RenameRule(find = "a", replace = "é".repeat(130))).items.single().status)
        assertFalse(BatchRenamer.isValidName(".."))
    }

    @Test
    fun unchangedRowsDoNotCountAndEmptyChangeSetCannotApply() {
        val none = plan(src("a.txt", "b.txt"), RenameRule())
        assertEquals(listOf(RenameStatus.UNCHANGED, RenameStatus.UNCHANGED), statuses(none))
        assertFalse(none.canApply)

        val mixed = plan(src("a.txt", "b.txt"), RenameRule(find = "a", replace = "c"))
        assertEquals(listOf(RenameStatus.OK, RenameStatus.UNCHANGED), statuses(mixed))
        assertEquals(1, mixed.changeCount)
        assertTrue(mixed.canApply)
    }
}
