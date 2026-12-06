package com.nine.tools

import androidx.compose.ui.unit.LayoutDirection
import com.nine.tools.core.common.AppLanguage
import com.nine.tools.core.common.BiText
import com.nine.tools.core.common.FormatUtils
import com.nine.tools.core.common.OperationManager
import com.nine.tools.core.common.RamBudget
import com.nine.tools.core.common.ToolCategory
import com.nine.tools.core.common.tr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NineToolsUnitTest {

    @Test
    fun bilingualDirectionAndTranslationWork() {
        assertEquals(LayoutDirection.Rtl, AppLanguage.FA.layoutDirection)
        assertEquals(LayoutDirection.Ltr, AppLanguage.EN.layoutDirection)
        assertEquals("سلام", tr(AppLanguage.FA, "سلام", "Hello"))
        assertEquals("Hello", tr(AppLanguage.EN, "سلام", "Hello"))
        val bi = BiText("ابزار", "Tool")
        assertEquals("ابزار", bi.get(AppLanguage.FA))
        assertEquals("Tool", bi.get(AppLanguage.EN))
    }

    @Test
    fun formatUtilsOutputsAccurateSizesAndDurations() {
        assertEquals("0 B", FormatUtils.formatFileSize(0))
        assertEquals("512 B", FormatUtils.formatFileSize(512))
        assertEquals("2.0 KB", FormatUtils.formatFileSize(2048))
        assertEquals("01:05.250", FormatUtils.formatDurationMs(65_250))
        assertEquals("01:01:01.005", FormatUtils.formatDurationMs(3_661_005))
    }

    @Test
    fun operationManagerTracksLifecycleCleanly() {
        val id = OperationManager.start("تست", "Test", cancellable = true)
        assertTrue(OperationManager.isBusy())
        OperationManager.updateProgress(id, 0.5f)
        assertEquals(0.5f, OperationManager.activeOperation.value?.progress ?: 0f, 0.001f)
        OperationManager.finish(id)
        assertFalse(OperationManager.isBusy())
    }

    @Test
    fun toolCategoriesContainAllFiveSections() {
        assertEquals(
            listOf("images", "videos", "music", "apk", "pdf"),
            ToolCategory.entries.map { it.id }
        )
    }

    @Test
    fun adaptiveRamBudgetRespectsBounds() {
        val budget = RamBudget.adaptiveHeapBudgetBytes()
        assertTrue(budget in (16L * 1024 * 1024)..(128L * 1024 * 1024))
        assertEquals(256 * 1024, RamBudget.DEFAULT_IO_BUFFER_BYTES)
        assertTrue(RamBudget.fitsInRamBudget(1024L * 1024))
        assertFalse(RamBudget.fitsInRamBudget(0L))
        assertFalse(RamBudget.fitsInRamBudget(512L * 1024 * 1024))
    }
}
