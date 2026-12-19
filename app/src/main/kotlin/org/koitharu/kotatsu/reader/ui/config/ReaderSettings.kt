package org.koitharu.kotatsu.reader.ui.config

import android.graphics.Bitmap
import android.view.View
import androidx.annotation.CheckResult
import androidx.collection.scatterSetOf
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.davemorrissey.labs.subscaleview.decoder.SkiaImageDecoder
import com.davemorrissey.labs.subscaleview.decoder.SkiaImageRegionDecoder
import com.davemorrissey.labs.subscaleview.decoder.SkiaPooledImageRegionDecoder
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.core.model.ZoomMode
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.ReaderBackground
import org.koitharu.kotatsu.core.prefs.ReaderMode
import org.koitharu.kotatsu.core.util.MediatorStateFlow
import org.koitharu.kotatsu.core.util.ext.isLowRamDevice
import org.koitharu.kotatsu.core.util.ext.processLifecycleScope
import org.koitharu.kotatsu.reader.domain.ReaderColorFilter
import org.koitharu.kotatsu.reader.domain.ReaderDownsamplingKernel
import org.koitharu.kotatsu.reader.domain.ReaderUpsamplingMode
import org.koitharu.kotatsu.reader.ui.erase.MaskedRegionDecoder

data class ReaderSettings(
	val zoomMode: ZoomMode,
	val background: ReaderBackground,
	val colorFilter: ReaderColorFilter?,
	val isReaderOptimizationEnabled: Boolean,
	val bitmapConfig: Bitmap.Config,
	val isPagesNumbersEnabled: Boolean,
	val isPagesCropEnabledStandard: Boolean,
	val isPagesCropEnabledWebtoon: Boolean,
	val upsamplingMode: ReaderUpsamplingMode,
	val downsamplingKernel: ReaderDownsamplingKernel,
	val isLinearLightDownsampling: Boolean,
	val isStretchSmallImages: Boolean,
	val isReaderUpscaleEnabled: Boolean,
	val isTranslateEnabled: Boolean,
	val translateSourceLang: org.koitharu.kotatsu.reader.translate.TranslationSourceLang,
	val translateTargetLang: org.koitharu.kotatsu.reader.translate.TranslationTargetLang,
	val translateEngine: org.koitharu.kotatsu.reader.translate.TranslationEngine,
	val isTranslateAllCaps: Boolean,
	val translateFontScale: Float,
	val translateCleaningMode: org.koitharu.kotatsu.reader.translate.BubbleCleaningMode,
	val translateOverlayOpacity: Int,
	val isTranslatePretranslateNext: Boolean,
	val mangaId: Long,
) {

	private constructor(
		settings: AppSettings,
		colorFilterOverride: ReaderColorFilter?,
		mangaId: Long = 0L,
		translateAddonEnabled: Boolean = false,
		upscaleAddonEnabled: Boolean = false,
	) : this(
		zoomMode = settings.zoomMode,
		background = settings.readerBackground,
		colorFilter = colorFilterOverride?.takeUnless { it.isEmpty } ?: settings.readerColorFilter,
		isReaderOptimizationEnabled = settings.isReaderOptimizationEnabled,
		bitmapConfig = if (settings.is32BitColorsEnabled) {
			Bitmap.Config.ARGB_8888
		} else {
			Bitmap.Config.RGB_565
		},
		isPagesNumbersEnabled = settings.isPagesNumbersEnabled,
		isPagesCropEnabledStandard = settings.isPagesCropEnabled(ReaderMode.STANDARD),
		isPagesCropEnabledWebtoon = settings.isPagesCropEnabled(ReaderMode.WEBTOON),
		upsamplingMode = settings.resolveReaderUpsamplingMode(mangaId),
		downsamplingKernel = settings.resolveReaderDownsamplingKernel(mangaId),
		isLinearLightDownsampling = settings.resolveReaderLinearLightDownsampling(mangaId),
		isStretchSmallImages = settings.resolveReaderStretchSmallImages(mangaId),
		isReaderUpscaleEnabled = upscaleAddonEnabled && settings.isReaderUpscaleEnabled,
		isTranslateEnabled = translateAddonEnabled && settings.isReaderTranslateEnabled,
		translateSourceLang = settings.readerTranslateSourceLang,
		translateTargetLang = settings.readerTranslateTargetLang,
		translateEngine = settings.readerTranslateEngine,
		isTranslateAllCaps = settings.isReaderTranslateAllCaps,
		translateFontScale = settings.readerTranslateFontScale,
		translateCleaningMode = settings.readerTranslateCleaningMode,
		translateOverlayOpacity = settings.readerTranslateOverlayOpacity,
		isTranslatePretranslateNext = settings.isReaderTranslatePretranslateNext,
		mangaId = mangaId,
	)

	fun applyBackground(view: View) {
		view.background = background.resolve(view.context)
		view.backgroundTintList = if (background.isLight(view.context)) {
			colorFilter?.getBackgroundTint()
		} else {
			null
		}
	}

	fun isPagesCropEnabled(isWebtoon: Boolean) = if (isWebtoon) {
		isPagesCropEnabledWebtoon
	} else {
		isPagesCropEnabledStandard
	}

	@CheckResult
	fun applyBitmapConfig(ssiv: SubsamplingScaleImageView): Boolean {
		val config = bitmapConfig
		ReaderUpscaleEffect.apply(
			view = ssiv,
			upsamplingMode = upsamplingMode,
			isGpuSharpenEnabled = isReaderUpscaleEnabled,
			is32BitColor = config == Bitmap.Config.ARGB_8888,
		)
		val needsRustDecoder = config == Bitmap.Config.ARGB_8888 ||
			downsamplingKernel != ReaderDownsamplingKernel.DEFAULT ||
			upsamplingMode != ReaderUpsamplingMode.BILINEAR ||
			isStretchSmallImages
		val currentUnwrapped = (ssiv.regionDecoderFactory as? MaskedRegionDecoder.Factory)?.delegate
			?: ssiv.regionDecoderFactory

		val matches = if (needsRustDecoder) {
			currentUnwrapped is RustResamplingRegionDecoder.Factory &&
				currentUnwrapped.bitmapConfig == config &&
				currentUnwrapped.downsamplingKernel == downsamplingKernel &&
				currentUnwrapped.upsamplingMode == upsamplingMode &&
				currentUnwrapped.linearLight == isLinearLightDownsampling &&
				currentUnwrapped.stretchSmallImages == isStretchSmallImages
		} else {
			currentUnwrapped !is RustResamplingRegionDecoder.Factory &&
				currentUnwrapped.bitmapConfig == config
		}

		return if (!matches) {
			val baseRegionFactory = if (ssiv.context.isLowRamDevice()) {
				SkiaImageRegionDecoder.Factory(config)
			} else {
				SkiaPooledImageRegionDecoder.Factory(config)
			}
			val baseImageFactory = SkiaImageDecoder.Factory(config)
			if (needsRustDecoder) {
				ssiv.regionDecoderFactory = RustResamplingRegionDecoder.Factory(
					delegate = baseRegionFactory,
					bitmapConfig = config,
					downsamplingKernel = downsamplingKernel,
					upsamplingMode = upsamplingMode,
					linearLight = isLinearLightDownsampling,
					stretchSmallImages = isStretchSmallImages,
				)
				ssiv.bitmapDecoderFactory = RustResamplingImageDecoder.Factory(
					delegate = baseImageFactory,
					bitmapConfig = config,
					downsamplingKernel = downsamplingKernel,
					upsamplingMode = upsamplingMode,
					linearLight = isLinearLightDownsampling,
					stretchSmallImages = isStretchSmallImages,
				)
			} else {
				ssiv.regionDecoderFactory = baseRegionFactory
				ssiv.bitmapDecoderFactory = baseImageFactory
			}
			true
		} else {
			false
		}
	}

	class Producer @AssistedInject constructor(
		@Assisted private val mangaId: Flow<Long>,
		private val settings: AppSettings,
		private val mangaDataRepository: MangaDataRepository,
		private val translateAddonManager: org.koitharu.kotatsu.reader.translate.TranslateAddonManager,
		private val upscaleAddonManager: org.koitharu.kotatsu.reader.upscale.UpscaleAddonManager,
	) : MediatorStateFlow<ReaderSettings>(
		ReaderSettings(
			settings = settings,
			colorFilterOverride = null,
			translateAddonEnabled = translateAddonManager.isEnabled,
			upscaleAddonEnabled = upscaleAddonManager.isEnabled,
		),
	) {

		private val settingsKeys = scatterSetOf(
			AppSettings.KEY_ZOOM_MODE,
			AppSettings.KEY_PAGES_NUMBERS,
			AppSettings.KEY_READER_BACKGROUND,
			AppSettings.KEY_32BIT_COLOR,
			AppSettings.KEY_READER_OPTIMIZE,
			AppSettings.KEY_CF_CONTRAST,
			AppSettings.KEY_CF_BRIGHTNESS,
			AppSettings.KEY_CF_INVERTED,
			AppSettings.KEY_CF_GRAYSCALE,
			AppSettings.KEY_READER_CROP,
			AppSettings.KEY_READER_UPSCALE,
			AppSettings.KEY_READER_UPSAMPLING,
			AppSettings.KEY_READER_DOWNSAMPLING,
			AppSettings.KEY_READER_LINEAR_LIGHT,
			AppSettings.KEY_READER_STRETCH_SMALL,
			AppSettings.KEY_READER_SAMPLING_OVERRIDE_REV,
			AppSettings.KEY_READER_TRANSLATE,
			AppSettings.KEY_READER_TRANSLATE_SRC,
			AppSettings.KEY_READER_TRANSLATE_DST,
			AppSettings.KEY_READER_TRANSLATE_ENGINE,
			AppSettings.KEY_READER_TRANSLATE_API_KEY,
			AppSettings.KEY_READER_TRANSLATE_CLOUD_API_KEY,
			AppSettings.KEY_READER_TRANSLATE_GEMINI_MODEL,
			AppSettings.KEY_READER_TRANSLATE_ENDPOINT,
			AppSettings.KEY_READER_TRANSLATE_MODEL,
			AppSettings.KEY_READER_TRANSLATE_ALL_CAPS,
			AppSettings.KEY_READER_TRANSLATE_FONT_SCALE,
			AppSettings.KEY_READER_TRANSLATE_CLEANING_MODE,
			AppSettings.KEY_READER_TRANSLATE_OVERLAY_OPACITY,
			AppSettings.KEY_READER_TRANSLATE_STYLE,
			AppSettings.KEY_READER_TRANSLATE_PRETRANSLATE,
			AppSettings.KEY_READER_UPSCALE_STRENGTH,
		)
		private var job: Job? = null

		override fun onActive() {
			assert(job?.isActive != true)
			job?.cancel()
			job = processLifecycleScope.launch(Dispatchers.Default) {
				observeImpl()
			}
		}

		override fun onInactive() {
			job?.cancel()
			job = null
		}

		private suspend fun observeImpl() {
			combine(
				mangaId,
				mangaId.flatMapLatest { mangaDataRepository.observeColorFilter(it) },
				settings.observeChanges().filter { x -> x == null || x in settingsKeys }.onStart { emit(null) },
				translateAddonManager.status,
				upscaleAddonManager.status,
			) { id, mangaCf, _, _, _ ->
				ReaderSettings(
					settings = settings,
					colorFilterOverride = mangaCf,
					mangaId = id,
					translateAddonEnabled = translateAddonManager.isEnabled,
					upscaleAddonEnabled = upscaleAddonManager.isEnabled,
				)
			}.collect {
				publishValue(it)
			}
		}

		@AssistedFactory
		interface Factory {

			fun create(mangaId: Flow<Long>): Producer
		}
	}
}
