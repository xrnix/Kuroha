package org.koitharu.kotatsu.novel

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Typeface
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.novel.addon.NovelReaderCallbacks
import org.koitharu.kotatsu.novel.addon.NovelReaderState
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private enum class ReaderThemePreset(
    val label: String,
    val bg: Color?,
    val fg: Color?,
    val swatchBg: Color,
    val swatchFg: Color,
) {
    SYSTEM("System", null, null, Color(0xFF6E7681), Color(0xFFFFFFFF)),
    PAPER("Paper", Color(0xFFFAF8F5), Color(0xFF1F1C18), Color(0xFFFAF8F5), Color(0xFF1F1C18)),
    SEPIA("Sepia", Color(0xFFF4ECD8), Color(0xFF3E2F1C), Color(0xFFF4ECD8), Color(0xFF3E2F1C)),
    DARK("Dark", Color(0xFF14161B), Color(0xFFDCE0E8), Color(0xFF14161B), Color(0xFFDCE0E8)),
    OLED("OLED", Color(0xFF000000), Color(0xFFD5D5D5), Color(0xFF000000), Color(0xFFD5D5D5)),
}

private data class ReaderSettings(
    val fontSizeSp: Float = 18f,
    val lineHeightMult: Float = 1.6f,
    val paragraphSpacingDp: Float = 12f,
    val sideMarginDp: Float = 20f,
    val fontFamilyKey: String = "serif",
    val customFontPath: String? = null,
    val justify: Boolean = false,
    val bionicReading: Boolean = false,
    val paragraphIndent: Boolean = false,
    val pagedMode: Boolean = false,
    val keepScreenOn: Boolean = true,
    val autoScrollSpeed: Float = 3f,
    val ttsSpeed: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    val themeName: String = ReaderThemePreset.SYSTEM.name,
) {
    fun save(file: File) {
        runCatching {
            file.parentFile?.mkdirs()
            val obj = JSONObject().apply {
                put("fontSizeSp", fontSizeSp.toDouble())
                put("lineHeightMult", lineHeightMult.toDouble())
                put("paragraphSpacingDp", paragraphSpacingDp.toDouble())
                put("sideMarginDp", sideMarginDp.toDouble())
                put("fontFamilyKey", fontFamilyKey)
                put("customFontPath", customFontPath ?: "")
                put("justify", justify)
                put("bionicReading", bionicReading)
                put("paragraphIndent", paragraphIndent)
                put("pagedMode", pagedMode)
                put("keepScreenOn", keepScreenOn)
                put("autoScrollSpeed", autoScrollSpeed.toDouble())
                put("ttsSpeed", ttsSpeed.toDouble())
                put("ttsPitch", ttsPitch.toDouble())
                put("themeName", themeName)
            }
            file.writeText(obj.toString())
        }
    }

    companion object {
        fun load(file: File): ReaderSettings {
            if (!file.exists()) return ReaderSettings()
            return runCatching {
                val obj = JSONObject(file.readText())
                ReaderSettings(
                    fontSizeSp = obj.optDouble("fontSizeSp", 18.0).toFloat().coerceIn(12f, 34f),
                    lineHeightMult = obj.optDouble("lineHeightMult", 1.6).toFloat().coerceIn(1.1f, 2.4f),
                    paragraphSpacingDp = obj.optDouble("paragraphSpacingDp", 12.0).toFloat().coerceIn(0f, 32f),
                    sideMarginDp = obj.optDouble("sideMarginDp", 20.0).toFloat().coerceIn(8f, 48f),
                    fontFamilyKey = obj.optString("fontFamilyKey", "serif"),
                    customFontPath = obj.optString("customFontPath").takeIf { it.isNotBlank() && File(it).exists() },
                    justify = obj.optBoolean("justify", false),
                    bionicReading = obj.optBoolean("bionicReading", false),
                    paragraphIndent = obj.optBoolean("paragraphIndent", false),
                    pagedMode = obj.optBoolean("pagedMode", false),
                    keepScreenOn = obj.optBoolean("keepScreenOn", true),
                    autoScrollSpeed = obj.optDouble("autoScrollSpeed", 3.0).toFloat().coerceIn(1f, 10f),
                    ttsSpeed = obj.optDouble("ttsSpeed", 1.0).toFloat().coerceIn(0.5f, 2.5f),
                    ttsPitch = obj.optDouble("ttsPitch", 1.0).toFloat().coerceIn(0.5f, 2.0f),
                    themeName = obj.optString("themeName", ReaderThemePreset.SYSTEM.name),
                )
            }.getOrDefault(ReaderSettings())
        }
    }
}

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KurohaNovelReaderScreen(
    addonDataDir: File,
    state: NovelReaderState,
    callbacks: NovelReaderCallbacks,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findActivity() }
    val prefsFile = remember { File(addonDataDir, "reader_prefs.json") }
    var settings by remember { mutableStateOf(ReaderSettings.load(prefsFile)) }
    var showChrome by remember { mutableStateOf(false) }
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var showTocSheet by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeMatchIdx by remember { mutableIntStateOf(0) }
    var autoScrollActive by remember { mutableStateOf(false) }

    // TTS state
    var ttsPanelVisible by remember { mutableStateOf(false) }
    var ttsPlaying by remember { mutableStateOf(false) }
    var ttsBlockIndex by remember { mutableIntStateOf(-1) }
    var ttsReady by remember { mutableStateOf(false) }
    var ttsEngine by remember { mutableStateOf<TextToSpeech?>(null) }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val theme = remember(settings.themeName) {
        ReaderThemePreset.entries.firstOrNull { it.name == settings.themeName } ?: ReaderThemePreset.SYSTEM
    }
    val bgColor = theme.bg ?: MaterialTheme.colorScheme.background
    val fgColor = theme.fg ?: MaterialTheme.colorScheme.onBackground
    val isLightBg = remember(bgColor) { bgColor.luminance() > 0.5f }

    // Sync status/nav bar icon contrast with active reading theme
    DisposableEffect(activity, view, isLightBg) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = isLightBg
            controller.isAppearanceLightNavigationBars = isLightBg
        }
        onDispose {}
    }

    // Keep screen on toggle
    DisposableEffect(activity, settings.keepScreenOn) {
        val window = activity?.window
        if (window != null && settings.keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (window != null && settings.keepScreenOn) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    val fontFamily = remember(settings.fontFamilyKey, settings.customFontPath) {
        when {
            settings.fontFamilyKey == "custom" && !settings.customFontPath.isNullOrBlank() -> {
                runCatching { FontFamily(Typeface.createFromFile(settings.customFontPath)) }
                    .getOrDefault(FontFamily.Serif)
            }
            settings.fontFamilyKey == "sans" -> FontFamily.SansSerif
            settings.fontFamilyKey == "mono" -> FontFamily.Monospace
            else -> FontFamily.Serif
        }
    }

    val blocks = remember(state.htmlContent, settings.bionicReading) {
        if (state.htmlContent.isNullOrBlank()) {
            emptyList()
        } else {
            NovelHtmlParser.parse(state.htmlContent, bionicReading = settings.bionicReading)
        }
    }

    val blockPlainTexts = remember(blocks) {
        blocks.map { block ->
            when (block) {
                is NovelBlock.Paragraph -> block.text.text
                is NovelBlock.Heading -> block.text.text
                is NovelBlock.BlockQuote -> block.text.text
                is NovelBlock.SceneBreak -> ""
            }
        }
    }

    val blockCharStarts = remember(blockPlainTexts) {
        var acc = 0
        blockPlainTexts.map { t ->
            val start = acc
            acc += t.length + 1
            start
        }
    }

    val searchMatches = remember(blockPlainTexts, searchQuery) {
        val q = searchQuery.trim()
        if (q.length < 2) {
            emptyList()
        } else {
            blockPlainTexts.mapIndexedNotNull { idx, text ->
                if (text.contains(q, ignoreCase = true)) idx else null
            }
        }
    }

    // Initialize / dispose Android TTS engine
    DisposableEffect(context) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale.getDefault()
                ttsReady = true
            }
        }
        ttsEngine = engine
        onDispose {
            runCatching { engine.stop() }
            runCatching { engine.shutdown() }
            ttsEngine = null
            ttsReady = false
        }
    }

    fun speakFromBlock(index: Int) {
        val engine = ttsEngine ?: return
        if (!ttsReady) return
        var target = index.coerceAtLeast(0)
        while (target < blockPlainTexts.size && blockPlainTexts[target].isBlank()) {
            target++
        }
        if (target >= blockPlainTexts.size) {
            ttsPlaying = false
            ttsBlockIndex = -1
            if (state.chapterIndex + 1 < state.chapters.size) {
                callbacks.onSelectChapter(state.chapterIndex + 1)
            }
            return
        }
        ttsBlockIndex = target
        ttsPlaying = true
        engine.setSpeechRate(settings.ttsSpeed)
        engine.setPitch(settings.ttsPitch)
        engine.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) {
                    val finishedIdx = utteranceId?.toIntOrNull() ?: return
                    scope.launch {
                        if (ttsPlaying && ttsBlockIndex == finishedIdx) {
                            speakFromBlock(finishedIdx + 1)
                        }
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    scope.launch { ttsPlaying = false }
                }
            },
        )
        scope.launch {
            runCatching { listState.animateScrollToItem(target + 1) }
        }
        engine.speak(blockPlainTexts[target], TextToSpeech.QUEUE_FLUSH, null, target.toString())
    }

    fun stopTts() {
        ttsPlaying = false
        ttsBlockIndex = -1
        runCatching { ttsEngine?.stop() }
    }

    // Stop TTS and restore scroll offset when chapter changes
    LaunchedEffect(state.chapterIndex, blocks.size) {
        stopTts()
        autoScrollActive = false
        if (blocks.isEmpty()) return@LaunchedEffect
        val targetOffset = state.initialCharOffset
        if (targetOffset > 0) {
            val idx = blockCharStarts.indexOfLast { it <= targetOffset }.coerceAtLeast(0)
            listState.scrollToItem(idx + 1)
        } else {
            listState.scrollToItem(0)
        }
    }

    // Auto-scroll loop
    LaunchedEffect(autoScrollActive, settings.autoScrollSpeed) {
        if (!autoScrollActive) return@LaunchedEffect
        while (isActive && autoScrollActive) {
            val pxPerTick = settings.autoScrollSpeed * 0.9f
            val consumed = listState.scrollBy(pxPerTick)
            if (consumed <= 0.01f && !listState.canScrollForward) {
                autoScrollActive = false
                break
            }
            delay(16L)
        }
    }

    // Report reading progress
    var progressFraction by remember(state.chapterIndex) { mutableStateOf(0f) }
    LaunchedEffect(listState, blocks.size, state.chapterIndex) {
        if (blocks.isEmpty()) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { itemIdx ->
                val blockIdx = (itemIdx - 1).coerceIn(0, blocks.lastIndex)
                val charOffset = blockCharStarts.getOrElse(blockIdx) { 0 }
                val frac = if (blocks.size <= 1) 1f else blockIdx.toFloat() / blocks.lastIndex.toFloat()
                progressFraction = frac.coerceIn(0f, 1f)
                callbacks.onCharOffsetChanged(state.chapterIndex, charOffset, progressFraction)
            }
    }

    fun updateSettings(transform: (ReaderSettings) -> ReaderSettings) {
        val next = transform(settings)
        settings = next
        next.save(prefsFile)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
    ) {
        when {
            state.isLoading -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = state.chapterTitle.ifBlank { "Loading chapter…" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = fgColor.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 32.dp),
                    )
                }
            }

            !state.errorMessage.isNullOrBlank() -> {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Couldn't load chapter",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = state.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = callbacks::onBack, shape = CircleShape) {
                                Text("Back")
                            }
                            Button(onClick = callbacks::onRetry, shape = CircleShape) {
                                Text("Try again")
                            }
                        }
                    }
                }
            }

            else -> {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        start = settings.sideMarginDp.dp,
                        end = settings.sideMarginDp.dp,
                        top = 72.dp,
                        bottom = 112.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(settings.paragraphSpacingDp.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(settings.pagedMode) {
                            detectTapGestures(
                                onTap = { offset ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    if (settings.pagedMode && !showChrome) {
                                        when {
                                            offset.x < w * 0.25f -> {
                                                scope.launch { listState.animateScrollBy(-(h * 0.85f)) }
                                            }
                                            offset.x > w * 0.75f -> {
                                                scope.launch { listState.animateScrollBy(h * 0.85f) }
                                            }
                                            else -> showChrome = true
                                        }
                                    } else {
                                        showChrome = !showChrome
                                    }
                                },
                            )
                        },
                ) {
                    // Chapter title header
                    item(key = "chapter_header_${state.chapterIndex}") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (state.chapters.isNotEmpty()) {
                                Text(
                                    text = "CHAPTER ${state.chapterIndex + 1} OF ${state.chapters.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = fgColor.copy(alpha = 0.55f),
                                    letterSpacing = 1.sp,
                                )
                            }
                            Text(
                                text = state.chapterTitle.ifBlank { state.bookTitle },
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = fontFamily,
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = (settings.fontSizeSp * 1.45f).sp,
                                ),
                                color = fgColor,
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(top = 8.dp),
                                color = fgColor.copy(alpha = 0.14f),
                            )
                        }
                    }

                    // Chapter blocks
                    itemsIndexed(
                        items = blocks,
                        key = { index, _ -> "${state.chapterIndex}_$index" },
                    ) { idx, block ->
                        val isTtsActive = ttsBlockIndex == idx
                        val isSearchHit = searchMatches.contains(idx)
                        val highlightBg = when {
                            isTtsActive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            isSearchHit -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)
                            else -> Color.Transparent
                        }

                        when (block) {
                            is NovelBlock.Heading -> {
                                val scale = when (block.level) {
                                    1 -> 1.45f
                                    2 -> 1.28f
                                    else -> 1.14f
                                }
                                Text(
                                    text = highlightQuery(block.text, searchQuery),
                                    color = fgColor,
                                    fontFamily = fontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = (settings.fontSizeSp * scale).sp,
                                    lineHeight = (settings.fontSizeSp * scale * 1.3f).sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(highlightBg)
                                        .padding(top = 8.dp, bottom = 4.dp, start = 4.dp, end = 4.dp),
                                )
                            }

                            is NovelBlock.BlockQuote -> {
                                val barColor = fgColor.copy(alpha = 0.35f)
                                Text(
                                    text = highlightQuery(block.text, searchQuery),
                                    color = fgColor.copy(alpha = 0.86f),
                                    fontFamily = fontFamily,
                                    fontStyle = FontStyle.Italic,
                                    fontSize = (settings.fontSizeSp * 0.96f).sp,
                                    lineHeight = (settings.fontSizeSp * settings.lineHeightMult).sp,
                                    textAlign = if (settings.justify) TextAlign.Justify else TextAlign.Start,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(highlightBg)
                                        .drawBehind {
                                            drawLine(
                                                color = barColor,
                                                start = Offset(4.dp.toPx(), 4.dp.toPx()),
                                                end = Offset(4.dp.toPx(), size.height - 4.dp.toPx()),
                                                strokeWidth = 3.dp.toPx(),
                                            )
                                        }
                                        .padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                                )
                            }

                            is NovelBlock.SceneBreak -> {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 40.dp),
                                    color = fgColor.copy(alpha = 0.22f),
                                )
                            }

                            is NovelBlock.Paragraph -> {
                                val displayText = remember(block.text, searchQuery, settings.paragraphIndent) {
                                    val base = if (settings.paragraphIndent) {
                                        buildAnnotatedString {
                                            append("\u2003\u2003")
                                            append(block.text)
                                        }
                                    } else {
                                        block.text
                                    }
                                    highlightQuery(base, searchQuery)
                                }
                                Text(
                                    text = displayText,
                                    color = fgColor,
                                    fontFamily = fontFamily,
                                    fontSize = settings.fontSizeSp.sp,
                                    lineHeight = (settings.fontSizeSp * settings.lineHeightMult).sp,
                                    textAlign = if (settings.justify) TextAlign.Justify else TextAlign.Start,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(highlightBg)
                                        .padding(horizontal = if (highlightBg != Color.Transparent) 4.dp else 0.dp),
                                )
                            }
                        }
                    }

                    // End-of-chapter expressive navigation card
                    item(key = "chapter_footer_${state.chapterIndex}") {
                        val hasNext = state.chapterIndex + 1 < state.chapters.size
                        val nextChapter = if (hasNext) state.chapters[state.chapterIndex + 1] else null
                        Spacer(Modifier.height(16.dp))
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = fgColor.copy(alpha = 0.06f),
                            border = BorderStroke(1.dp, fgColor.copy(alpha = 0.10f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = if (hasNext) "Up Next" else "End of Chapters",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = fgColor.copy(alpha = 0.6f),
                                )
                                if (nextChapter != null) {
                                    Text(
                                        text = nextChapter.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = fgColor,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Button(
                                        onClick = { callbacks.onSelectChapter(state.chapterIndex + 1) },
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                                    ) {
                                        Text("Next Chapter")
                                        Spacer(Modifier.width(6.dp))
                                        Icon(
                                            painter = painterResource(R.drawable.ic_chevron_right),
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                } else {
                                    Text(
                                        text = "You've reached the latest chapter.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = fgColor.copy(alpha = 0.72f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Minimal reading footer when chrome is hidden
        AnimatedVisibility(
            visible = !showChrome && !state.isLoading && state.errorMessage == null && !ttsPanelVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = state.chapterTitle.ifBlank { state.bookTitle },
                    style = MaterialTheme.typography.labelSmall,
                    color = fgColor.copy(alpha = 0.45f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "${(progressFraction * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = fgColor.copy(alpha = 0.5f),
                )
            }
        }

        // Kuroha M3E Floating Pill Top Bar
        AnimatedVisibility(
            visible = showChrome || showSearchBar,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 6.dp,
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = callbacks::onBack) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = "Back",
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp),
                        ) {
                            Text(
                                text = state.bookTitle.ifBlank { "Novel Reader" },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = state.chapterTitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { showSearchBar = !showSearchBar }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_search),
                                contentDescription = "Search in chapter",
                                tint = if (showSearchBar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = {
                                ttsPanelVisible = !ttsPanelVisible
                                if (ttsPanelVisible && !ttsPlaying) {
                                    val startIdx = (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
                                    speakFromBlock(startIdx)
                                } else if (!ttsPanelVisible) {
                                    stopTts()
                                }
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_voice_input),
                                contentDescription = "Read aloud (TTS)",
                                tint = if (ttsPanelVisible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { showTocSheet = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_list),
                                contentDescription = "Chapters",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { showAppearanceSheet = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings),
                                contentDescription = "Appearance",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // In-chapter search bar
                AnimatedVisibility(visible = showSearchBar) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 6.dp,
                        shadowElevation = 4.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = {
                                    searchQuery = it
                                    activeMatchIdx = 0
                                },
                                placeholder = { Text("Search in chapter") },
                                singleLine = true,
                                shape = CircleShape,
                                modifier = Modifier.weight(1f),
                            )
                            if (searchMatches.isNotEmpty()) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Text(
                                        text = "${activeMatchIdx + 1}/${searchMatches.size}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        activeMatchIdx = (activeMatchIdx + 1) % searchMatches.size
                                        scope.launch { listState.animateScrollToItem(searchMatches[activeMatchIdx] + 1) }
                                    },
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_chevron_right),
                                        contentDescription = "Next match",
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    searchQuery = ""
                                    showSearchBar = false
                                },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = "Close search",
                                )
                            }
                        }
                    }
                }
            }
        }

        // Floating Bottom Stack (TTS bar + M3E Bottom Capsule)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Floating TTS Player Pill
            AnimatedVisibility(
                visible = ttsPanelVisible,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    tonalElevation = 6.dp,
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val prev = (ttsBlockIndex - 1).coerceAtLeast(0)
                                    speakFromBlock(prev)
                                },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_prev),
                                    contentDescription = "Previous paragraph",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            FilledTonalIconButton(
                                onClick = {
                                    if (ttsPlaying) {
                                        ttsPlaying = false
                                        runCatching { ttsEngine?.stop() }
                                    } else {
                                        val startIdx = if (ttsBlockIndex >= 0) ttsBlockIndex else (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
                                        speakFromBlock(startIdx)
                                    }
                                },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                Icon(
                                    painter = painterResource(if (ttsPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                                    contentDescription = if (ttsPlaying) "Pause TTS" else "Play TTS",
                                )
                            }
                            IconButton(
                                onClick = {
                                    val next = (ttsBlockIndex + 1).coerceAtMost(blocks.lastIndex.coerceAtLeast(0))
                                    speakFromBlock(next)
                                },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_chevron_right),
                                    contentDescription = "Next paragraph",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                                    val nextIdx = (speeds.indexOfFirst { it >= settings.ttsSpeed } + 1) % speeds.size
                                    updateSettings { it.copy(ttsSpeed = speeds[nextIdx]) }
                                    if (ttsPlaying && ttsBlockIndex >= 0) speakFromBlock(ttsBlockIndex)
                                },
                        ) {
                            Text(
                                text = String.format(Locale.US, "%.2gx", settings.ttsSpeed),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }

                        IconButton(
                            onClick = {
                                stopTts()
                                ttsPanelVisible = false
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_stop),
                                contentDescription = "Stop TTS",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }

            // Kuroha M3E Floating Bottom Control Capsule
            AnimatedVisibility(
                visible = showChrome,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 6.dp,
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = "${(progressFraction * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            Slider(
                                value = progressFraction,
                                onValueChange = { frac ->
                                    progressFraction = frac
                                    if (blocks.isNotEmpty()) {
                                        val target = (frac * blocks.lastIndex).roundToInt().coerceIn(0, blocks.lastIndex)
                                        scope.launch { listState.scrollToItem(target + 1) }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = if (state.chapters.isNotEmpty()) "${state.chapterIndex + 1}/${state.chapters.size}" else "1/1",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilledTonalIconButton(
                                onClick = {
                                    if (state.chapterIndex > 0) callbacks.onSelectChapter(state.chapterIndex - 1)
                                },
                                enabled = state.chapterIndex > 0,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_prev),
                                    contentDescription = "Previous chapter",
                                )
                            }

                            FilledTonalButton(
                                onClick = { autoScrollActive = !autoScrollActive },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Icon(
                                    painter = painterResource(if (autoScrollActive) R.drawable.ic_pause else R.drawable.ic_play),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (autoScrollActive) "Scrolling" else "Auto-scroll",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }

                            FilledTonalButton(
                                onClick = {
                                    val entries = ReaderThemePreset.entries
                                    val next = entries[(entries.indexOf(theme) + 1) % entries.size]
                                    updateSettings { it.copy(themeName = next.name) }
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(theme.swatchBg)
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = theme.label,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }

                            FilledTonalIconButton(
                                onClick = {
                                    if (state.chapterIndex + 1 < state.chapters.size) {
                                        callbacks.onSelectChapter(state.chapterIndex + 1)
                                    }
                                },
                                enabled = state.chapterIndex + 1 < state.chapters.size,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_chevron_right),
                                    contentDescription = "Next chapter",
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Kuroha M3E Appearance & Reading Bottom Sheet
    if (showAppearanceSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAppearanceSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "Reading Appearance",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )

                // Theme Swatches
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    ReaderThemePreset.entries.forEach { preset ->
                        val selected = preset.name == settings.themeName
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { updateSettings { it.copy(themeName = preset.name) } }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(preset.swatchBg)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        shape = CircleShape,
                                    ),
                            ) {
                                Text(
                                    text = "Aa",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = preset.swatchFg,
                                )
                            }
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Font Family & Reading Mode Segmented Controls
                ReaderSegmentedRow(
                    label = "Font Family",
                    options = listOf("serif" to "Serif", "sans" to "Sans", "mono" to "Mono", "custom" to "Custom"),
                    selectedKey = settings.fontFamilyKey,
                    onSelect = { key ->
                        if (key == "custom" && settings.customFontPath.isNullOrBlank()) {
                            callbacks.onPickCustomFont { path ->
                                if (!path.isNullOrBlank()) {
                                    updateSettings { it.copy(fontFamilyKey = "custom", customFontPath = path) }
                                }
                            }
                        } else {
                            updateSettings { it.copy(fontFamilyKey = key) }
                        }
                    },
                )

                ReaderSegmentedRow(
                    label = "Navigation Mode",
                    options = listOf("scroll" to "Scroll", "paged" to "Paged"),
                    selectedKey = if (settings.pagedMode) "paged" else "scroll",
                    onSelect = { key -> updateSettings { it.copy(pagedMode = key == "paged") } },
                )

                // Typography Sliders Card
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ReaderSliderRow(
                            label = "Font Size",
                            valueText = "${settings.fontSizeSp.roundToInt()} sp",
                            value = settings.fontSizeSp,
                            range = 12f..34f,
                            onChange = { v -> updateSettings { it.copy(fontSizeSp = v) } },
                        )
                        ReaderSliderRow(
                            label = "Line Height",
                            valueText = String.format(Locale.US, "%.2fx", settings.lineHeightMult),
                            value = settings.lineHeightMult,
                            range = 1.1f..2.4f,
                            onChange = { v -> updateSettings { it.copy(lineHeightMult = v) } },
                        )
                        ReaderSliderRow(
                            label = "Paragraph Spacing",
                            valueText = "${settings.paragraphSpacingDp.roundToInt()} dp",
                            value = settings.paragraphSpacingDp,
                            range = 0f..32f,
                            onChange = { v -> updateSettings { it.copy(paragraphSpacingDp = v) } },
                        )
                        ReaderSliderRow(
                            label = "Side Margins",
                            valueText = "${settings.sideMarginDp.roundToInt()} dp",
                            value = settings.sideMarginDp,
                            range = 8f..48f,
                            onChange = { v -> updateSettings { it.copy(sideMarginDp = v) } },
                        )
                        ReaderSliderRow(
                            label = "Auto-Scroll Speed",
                            valueText = "${settings.autoScrollSpeed.roundToInt()}/10",
                            value = settings.autoScrollSpeed,
                            range = 1f..10f,
                            onChange = { v -> updateSettings { it.copy(autoScrollSpeed = v) } },
                        )
                        ReaderSliderRow(
                            label = "TTS Speech Rate",
                            valueText = String.format(Locale.US, "%.2gx", settings.ttsSpeed),
                            value = settings.ttsSpeed,
                            range = 0.5f..2.5f,
                            onChange = { v -> updateSettings { it.copy(ttsSpeed = v) } },
                        )
                    }
                }

                // Toggles Card
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        ReaderSwitchRow(
                            title = "Justify Text",
                            subtitle = "Align both left and right edges",
                            checked = settings.justify,
                            onCheckedChange = { v -> updateSettings { it.copy(justify = v) } },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        ReaderSwitchRow(
                            title = "Bionic Reading",
                            subtitle = "Emphasize word beginnings for faster scanning",
                            checked = settings.bionicReading,
                            onCheckedChange = { v -> updateSettings { it.copy(bionicReading = v) } },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        ReaderSwitchRow(
                            title = "Paragraph Indent",
                            subtitle = "Add classic book first-line indentation",
                            checked = settings.paragraphIndent,
                            onCheckedChange = { v -> updateSettings { it.copy(paragraphIndent = v) } },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        ReaderSwitchRow(
                            title = "Keep Screen On",
                            subtitle = "Prevent screen sleep while reading",
                            checked = settings.keepScreenOn,
                            onCheckedChange = { v -> updateSettings { it.copy(keepScreenOn = v) } },
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        callbacks.onPickCustomFont { path ->
                            if (!path.isNullOrBlank()) {
                                updateSettings { it.copy(fontFamilyKey = "custom", customFontPath = path) }
                            }
                        }
                    },
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (settings.customFontPath != null) {
                            "Custom Font: ${File(settings.customFontPath!!).name}"
                        } else {
                            "Import Custom Font (.ttf / .otf)"
                        },
                    )
                }
            }
        }
    }

    // Kuroha M3E Chapters (TOC) Bottom Sheet
    if (showTocSheet) {
        var tocQuery by remember { mutableStateOf("") }
        val filteredChapters = remember(state.chapters, tocQuery) {
            val q = tocQuery.trim()
            state.chapters.mapIndexedNotNull { idx, ch ->
                if (q.isEmpty() || ch.name.contains(q, ignoreCase = true) || "${idx + 1}".contains(q)) {
                    idx to ch
                } else {
                    null
                }
            }
        }
        ModalBottomSheet(
            onDismissRequest = { showTocSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Chapters",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = "${state.chapters.size} total",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = tocQuery,
                    onValueChange = { tocQuery = it },
                    placeholder = { Text("Filter chapters…") },
                    singleLine = true,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth(),
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    itemsIndexed(
                        items = filteredChapters,
                        key = { _, pair -> pair.first },
                    ) { _, (origIdx, chapter) ->
                        val isCurrent = origIdx == state.chapterIndex
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    showTocSheet = false
                                    callbacks.onSelectChapter(origIdx)
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = (14 + chapter.depth * 14).dp,
                                        end = 14.dp,
                                        top = 12.dp,
                                        bottom = 12.dp,
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "${origIdx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isCurrent) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                                Text(
                                    text = chapter.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCurrent) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderSegmentedRow(
    label: String,
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            options.forEach { (key, title) ->
                val selected = key == selectedKey
                Surface(
                    shape = CircleShape,
                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .clickable { onSelect(key) },
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
        )
    }
}

@Composable
private fun ReaderSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun highlightQuery(source: AnnotatedString, query: String): AnnotatedString {
    val q = query.trim()
    if (q.length < 2) return source
    val text = source.text
    val lowerText = text.lowercase()
    val lowerQ = q.lowercase()
    if (!lowerText.contains(lowerQ)) return source
    return buildAnnotatedString {
        append(source)
        var start = 0
        while (true) {
            val idx = lowerText.indexOf(lowerQ, start)
            if (idx < 0) break
            addStyle(
                SpanStyle(
                    background = Color(0xFFFFD54F),
                    color = Color(0xFF1A1A1A),
                    fontWeight = FontWeight.SemiBold,
                ),
                idx,
                idx + lowerQ.length,
            )
            start = idx + lowerQ.length
        }
    }
}
