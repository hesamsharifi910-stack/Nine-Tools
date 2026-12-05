package com.nine.tools.core.ai

import com.nine.tools.core.common.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiModelCatalogFilterTest {

    @Test
    fun `filterGenerateContentModels normalizes prefixes and excludes non-generation models`() {
        val raw = listOf(
            "models/gemini-2.5-flash",
            "models/gemini-2.5-flash-image",
            "models/text-embedding-004",
            "models/gemini-2.5-flash-tts",
            "models/imagen-3.0-generate-002",
            "models/veo-2.0-generate-001",
            "models/gemini-2.0-flash",
            "models/gemini-2.5-flash"
        )
        val filtered = GeminiModelCatalogFilter.filterGenerateContentModels(raw)
        assertEquals(
            listOf("gemini-2.5-flash", "gemini-2.5-flash-image", "gemini-2.0-flash"),
            filtered
        )
    }

    @Test
    fun `text and image candidate selectors pick distinct appropriate models`() {
        val models = listOf(
            "gemini-2.0-flash",
            "gemini-2.5-flash",
            "gemini-2.5-flash-image",
            "gemini-2.5-pro"
        )
        val textModels = GeminiModelCatalogFilter.textVisionCandidates(models)
        val imageModels = GeminiModelCatalogFilter.imageEditCandidates(models)

        assertFalse(textModels.contains("gemini-2.5-flash-image"))
        assertEquals(listOf("gemini-2.5-flash-image"), imageModels)
        assertEquals("gemini-2.5-flash", GeminiModelCatalogFilter.pickBestTextModel(models, "unknown-model"))
        assertEquals("gemini-2.5-flash-image", GeminiModelCatalogFilter.pickBestImageModel(models, "unknown-model"))
    }

    @Test
    fun `structured AI prompt templates contain explicit role and formatting constraints`() {
        val imgPromptEn = AiPromptTemplates.imageToPromptInstruction(
            preset = ImagePromptPreset.PHOTOGRAPHY,
            detailed = true,
            outputLanguage = AppLanguage.EN
        )
        assertTrue(imgPromptEn.contains("Photography"))
        assertTrue(imgPromptEn.contains("Combined Prompt:"))
        assertTrue(imgPromptEn.contains("zero conversational intro"))

        val subtitlePrompt = AiPromptTemplates.videoSubtitleInstruction("Persian")
        assertTrue(subtitlePrompt.contains(".srt"))
        assertTrue(subtitlePrompt.contains("Persian"))

        val pdfOcrPrompt = AiPromptTemplates.pdfOcrInstruction()
        assertTrue(pdfOcrPrompt.contains("OCR"))
    }

    @Test
    fun `sanitizeKey removes whitespace, newlines, and RTL or BOM clipboard markers`() {
        val dirty = "\u200F\uFEFF AIzaSyTestKey_12345\n67890\u200C \r"
        assertEquals("AIzaSyTestKey_1234567890", SecureApiKeyStore.sanitizeKey(dirty))
    }
}
