package org.koitharu.kotatsu.reader.translate

import android.graphics.RectF

enum class TranslationEngine(val label: String) {
	GOOGLE_FREE("Google Translate (Recommended)"),
	MLKIT_OFFLINE("On-Device (Offline • Basic)"),
	GOOGLE_CLOUD("Google Cloud Translate API"),
	GEMINI("Gemini API (BYOK)"),
	OPENAI_COMPAT("OpenAI / Groq / Custom"),
}

enum class BubbleCleaningMode(val label: String) {
	AUTO("Auto (match bubble)"),
	SOLID("Solid bubble fill"),
	SCRIM("Soft tinted scrim"),
}

enum class TranslationSourceLang(
	val label: String,
	val googleCode: String,
	val mlKitCode: String?,
) {
	AUTO("Auto-detect", "auto", null),
	JAPANESE("Japanese (日本語)", "ja", "ja"),
	KOREAN("Korean (한국어)", "ko", "ko"),
	CHINESE("Chinese (中文)", "zh-CN", "zh"),
	ENGLISH("English", "en", "en"),
}

enum class TranslationTargetLang(
	val label: String,
	val googleCode: String,
	val mlKitCode: String,
) {
	ENGLISH("English", "en", "en"),
	SPANISH("Español", "es", "es"),
	FRENCH("Français", "fr", "fr"),
	GERMAN("Deutsch", "de", "de"),
	PORTUGUESE("Português", "pt", "pt"),
	RUSSIAN("Русский", "ru", "ru"),
	INDONESIAN("Bahasa Indonesia", "id", "id"),
	VIETNAMESE("Tiếng Việt", "vi", "vi"),
	HINDI("हिन्दी", "hi", "hi"),
	ARABIC("العربية", "ar", "ar"),
	TURKISH("Türkçe", "tr", "tr"),
}

data class OcrBubble(
	val id: Int,
	val text: String,
	val rawRect: RectF,
	val isVertical: Boolean,
	val detectedScript: String,
)

data class TranslatedBubble(
	val id: Int,
	val originalText: String,
	val translatedText: String,
	val rawRect: RectF,
	val bubbleRect: RectF,
	val bgColor: Int,
	val fgColor: Int,
	val isSolid: Boolean,
	val needsOutline: Boolean,
	val isVertical: Boolean,
	val isOval: Boolean = true,
)

data class PageTranslationResult(
	val pageId: Long,
	val imageWidth: Int,
	val imageHeight: Int,
	val bubbles: List<TranslatedBubble>,
	val sourceLang: String,
	val targetLang: String,
	val engine: TranslationEngine,
	val errorMessage: String? = null,
)
