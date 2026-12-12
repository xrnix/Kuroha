package org.koitharu.kotatsu.search.ui.suggestion

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import coil3.ImageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.compose.M3EActiveSearchBarHeight
import org.koitharu.kotatsu.core.ui.compose.M3EMergedSearchBar
import org.koitharu.kotatsu.search.ui.suggestion.model.SearchSuggestionItem
import kotlin.math.roundToInt

private val EmphasizedDecelerateEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

/**
 * Full-screen Compose search overlay with a smooth GPU-Canvas hero morph expanding directly from
 * the inactive SearchBar's exact window bounds into the M3E active pill bar, followed by
 * [SearchSuggestionScreen] (no genre strip).
 */
@Composable
fun SearchOverlayScreen(
	isOpen: Boolean,
	anchorBoundsInWindow: Rect?,
	query: String,
	hint: String,
	isIncognito: Boolean,
	suggestions: List<SearchSuggestionItem>,
	imageLoader: ImageLoader,
	listener: SearchSuggestionListener,
	onQueryChange: (String) -> Unit,
	onSubmit: (String) -> Unit,
	onRequestClose: () -> Unit,
	onFullyClosed: () -> Unit,
	onDeleteQuery: (String) -> Unit,
	onClearHistory: () -> Unit,
	onVoiceSearch: (() -> Unit)? = null,
) {
	val colors = MaterialTheme.colorScheme
	val density = LocalDensity.current
	val keyboard = LocalSoftwareKeyboardController.current
	val focusRequester = remember { FocusRequester() }

	val openProgress = remember { Animatable(0f) }
	val bgReveal = remember { Animatable(0f) }
	var isPredictiveBacking by remember { mutableStateOf(false) }

	val systemBarPadding = WindowInsets.systemBars
		.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
		.asPaddingValues()
	val topInsetPx = with(density) { systemBarPadding.calculateTopPadding().toPx() }
	val startInsetPx = with(density) { systemBarPadding.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr).toPx() }
	val endInsetPx = with(density) { systemBarPadding.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr).toPx() }
	val barHorizontalPaddingPx = with(density) { 12.dp.toPx() }
	val barTopPaddingPx = with(density) { 8.dp.toPx() }
	val targetBarHeightPx = with(density) { M3EActiveSearchBarHeight.toPx() }
	val contentSlidePx = with(density) { 14.dp.toPx() }

	LaunchedEffect(isOpen) {
		if (isOpen) {
			isPredictiveBacking = false
			coroutineScope {
				launch {
					openProgress.animateTo(
						targetValue = 1f,
						animationSpec = tween(durationMillis = 320, easing = EmphasizedDecelerateEasing),
					)
				}
				launch {
					bgReveal.animateTo(
						targetValue = 1f,
						animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
					)
				}
				launch {
					delay(110L)
					runCatching { focusRequester.requestFocus() }
					keyboard?.show()
				}
			}
		} else {
			keyboard?.hide()
			coroutineScope {
				launch {
					openProgress.animateTo(
						targetValue = 0f,
						animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
					)
				}
				launch {
					bgReveal.animateTo(
						targetValue = 0f,
						animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
					)
				}
			}
			onFullyClosed()
		}
	}

	PredictiveBackHandler(enabled = isOpen) { progressFlow ->
		isPredictiveBacking = true
		keyboard?.hide()
		try {
			progressFlow.collect { backEvent ->
				val p = (1f - backEvent.progress * 0.65f).coerceIn(0.25f, 1f)
				openProgress.snapTo(p)
				bgReveal.snapTo(p)
			}
			isPredictiveBacking = false
			onRequestClose()
		} catch (_: CancellationException) {
			isPredictiveBacking = false
			coroutineScope {
				launch {
					openProgress.animateTo(
						targetValue = 1f,
						animationSpec = tween(durationMillis = 220, easing = EmphasizedDecelerateEasing),
					)
				}
				launch {
					bgReveal.animateTo(
						targetValue = 1f,
						animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
					)
				}
			}
		}
	}

	val p = openProgress.value
	val b = bgReveal.value
	val smoothB = b * b * (3f - 2f * b)

	val bgColor = colors.background
	val pillColor = colors.surfaceContainerHigh

	Box(modifier = Modifier.fillMaxSize()) {
		// GPU-rendered backdrop veil + expanding surface + morphing hero pill
		Canvas(modifier = Modifier.fillMaxSize()) {
			val viewportW = size.width
			val viewportH = size.height
			if (viewportW <= 0f || viewportH <= 0f) return@Canvas

			val targetLeft = startInsetPx + barHorizontalPaddingPx
			val targetRight = (viewportW - endInsetPx - barHorizontalPaddingPx).coerceAtLeast(targetLeft + 1f)
			val targetTop = topInsetPx + barTopPaddingPx
			val targetBottom = targetTop + targetBarHeightPx

			val startLeft = anchorBoundsInWindow?.left ?: targetLeft
			val startTop = anchorBoundsInWindow?.top ?: targetTop
			val startRight = anchorBoundsInWindow?.right ?: targetRight
			val startBottom = anchorBoundsInWindow?.bottom ?: targetBottom

			// 1. Soft backdrop veil
			if (smoothB > 0.001f) {
				drawRect(
					color = bgColor.copy(alpha = (smoothB * 0.42f).coerceIn(0f, 1f)),
					size = size,
				)
			}

			// 2. Expanding surface container morphing from anchor pill -> full viewport
			val surfLeft = lerp(startLeft, 0f, smoothB)
			val surfTop = lerp(startTop, 0f, smoothB)
			val surfRight = lerp(startRight, viewportW, smoothB)
			val surfBottom = lerp(startBottom, viewportH, smoothB)
			val startRadius = ((startBottom - startTop) / 2f).coerceAtLeast(1f)
			val surfRadius = lerp(startRadius, 0f, smoothB)
			if (smoothB > 0.001f) {
				drawRoundRect(
					color = bgColor.copy(alpha = (smoothB * 1.15f).coerceIn(0f, 1f)),
					topLeft = Offset(surfLeft, surfTop),
					size = Size(
						width = (surfRight - surfLeft).coerceAtLeast(0f),
						height = (surfBottom - surfTop).coerceAtLeast(0f),
					),
					cornerRadius = CornerRadius(surfRadius, surfRadius),
				)
			}

			// 3. Hero pill morphing smoothly from anchor bounds -> target active search bar
			val pillLeft = lerp(startLeft, targetLeft, p)
			val pillTop = lerp(startTop, targetTop, p)
			val pillRight = lerp(startRight, targetRight, p)
			val pillBottom = lerp(startBottom, targetBottom, p)
			val pillH = (pillBottom - pillTop).coerceAtLeast(1f)
			val pillRadius = pillH / 2f

			// Draw the morphing pill while animating so there is never a gap or flash
			if (p < 0.995f || isPredictiveBacking) {
				drawRoundRect(
					color = pillColor,
					topLeft = Offset(pillLeft, pillTop),
					size = Size(
						width = (pillRight - pillLeft).coerceAtLeast(0f),
						height = pillH,
					),
					cornerRadius = CornerRadius(pillRadius, pillRadius),
				)
			}
		}

		// Cross-fading inactive hint label gliding cleanly inside the morphing pill (zero upward text glitch!)
		val hintAlpha = (1f - p / 0.36f).coerceIn(0f, 1f)
		if (hintAlpha > 0.01f && anchorBoundsInWindow != null) {
			val targetTop = topInsetPx + barTopPaddingPx
			val pillTop = lerp(anchorBoundsInWindow.top, targetTop, p)
			val pillHeight = lerp(anchorBoundsInWindow.height, targetBarHeightPx, p)
			val pillCenterY = pillTop + pillHeight / 2f
			Box(
				modifier = Modifier
					.fillMaxWidth()
					.graphicsLayer {
						alpha = hintAlpha
						translationY = pillCenterY - (targetBarHeightPx / 2f)
					},
				contentAlignment = Alignment.Center,
			) {
				Row(
					modifier = Modifier.padding(horizontal = 24.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					Icon(
						painter = painterResource(R.drawable.ic_search),
						contentDescription = null,
						tint = colors.onSurfaceVariant,
						modifier = Modifier.size(20.dp),
					)
					Spacer(Modifier.width(8.dp))
					Text(
						text = query.ifEmpty { hint },
						style = MaterialTheme.typography.bodyLarge,
						color = colors.onSurfaceVariant,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
				}
			}
		}

		// Foreground: active M3E merged search bar + Kuroha suggestions (no genre strip)
		val activeBarAlpha = ((p - 0.24f) / 0.46f).coerceIn(0f, 1f)
		val contentAlpha = ((p - 0.34f) / 0.50f).coerceIn(0f, 1f)

		Column(
			modifier = Modifier
				.fillMaxSize()
				.padding(
					top = systemBarPadding.calculateTopPadding() + 8.dp,
					start = systemBarPadding.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
					end = systemBarPadding.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
				),
		) {
			M3EMergedSearchBar(
				query = query,
				onQueryChange = onQueryChange,
				onBack = {
					keyboard?.hide()
					onRequestClose()
				},
				onSubmit = { submitted ->
					keyboard?.hide()
					onSubmit(submitted)
				},
				hint = hint,
				focusRequester = focusRequester,
				isIncognito = isIncognito,
				showSubmitButton = true,
				onVoiceSearch = onVoiceSearch,
				modifier = Modifier
					.padding(horizontal = 12.dp)
					.graphicsLayer { alpha = activeBarAlpha },
			)

			Box(
				modifier = Modifier
					.fillMaxWidth()
					.weight(1f)
					.graphicsLayer {
						alpha = contentAlpha
						translationY = contentSlidePx * (1f - contentAlpha)
					},
			) {
				SearchSuggestionScreen(
					items = suggestions,
					imageLoader = imageLoader,
					listener = listener,
					onDeleteQuery = onDeleteQuery,
					onClearHistory = onClearHistory,
				)
			}
		}
	}
}
