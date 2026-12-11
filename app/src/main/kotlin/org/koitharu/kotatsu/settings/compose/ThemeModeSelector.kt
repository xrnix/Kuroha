package org.koitharu.kotatsu.settings.compose

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.ThemeSwitchCoverActivity
import org.koitharu.kotatsu.core.util.ext.HapticEffect
import org.koitharu.kotatsu.core.util.ext.rememberHapticEffect

enum class ThemeModeOption(
	val nightMode: Int,
	val amoled: Boolean,
) {
	SYSTEM(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, false),
	LIGHT(AppCompatDelegate.MODE_NIGHT_NO, false),
	DARK(AppCompatDelegate.MODE_NIGHT_YES, false),
	BLACK(AppCompatDelegate.MODE_NIGHT_YES, true),
	;

	companion object {
		fun from(nightMode: Int, amoled: Boolean): ThemeModeOption = when {
			amoled && nightMode != AppCompatDelegate.MODE_NIGHT_NO -> BLACK
			nightMode == AppCompatDelegate.MODE_NIGHT_NO -> LIGHT
			nightMode == AppCompatDelegate.MODE_NIGHT_YES -> DARK
			else -> SYSTEM
		}
	}
}

/**
 * Unified animated theme mode selector (System / Light / Dark / AMOLED Black) paired with a
 * live light/dark/black skeleton mini-screen preview beside it. Tapping any mode records the
 * control's window center so [ThemeSwitchCoverActivity] expands its circular reveal from there.
 */
@Composable
fun ThemeModeSelectorItem(
	selectedMode: ThemeModeOption,
	systemLabel: String,
	lightLabel: String,
	darkLabel: String,
	blackLabel: String,
	onSelectMode: (ThemeModeOption) -> Unit,
	modifier: Modifier = Modifier,
	shape: Shape = MaterialTheme.shapes.medium,
) {
	val cs = MaterialTheme.colorScheme
	val haptic = rememberHapticEffect()
	val options = remember(systemLabel, lightLabel, darkLabel, blackLabel) {
		listOf(
			ThemeModeOption.SYSTEM to systemLabel,
			ThemeModeOption.LIGHT to lightLabel,
			ThemeModeOption.DARK to darkLabel,
			ThemeModeOption.BLACK to blackLabel,
		)
	}

	Surface(
		modifier = modifier.fillMaxWidth(),
		shape = shape,
		color = cs.surfaceContainer,
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 16.dp, vertical = 14.dp),
		) {
			Row(
				verticalAlignment = Alignment.CenterVertically,
				modifier = Modifier.fillMaxWidth(),
			) {
				Icon(
					painter = painterResource(R.drawable.ic_theme_mode),
					contentDescription = null,
					tint = cs.onSurfaceVariant,
					modifier = Modifier.size(22.dp),
				)
				Spacer(Modifier.width(12.dp))
				Text(
					text = stringResource(R.string.theme),
					style = MaterialTheme.typography.titleMedium,
					color = cs.onSurface,
					modifier = Modifier.weight(1f),
				)
				val activeLabel = options.firstOrNull { it.first == selectedMode }?.second.orEmpty()
				Surface(
					shape = RoundedCornerShape(100),
					color = cs.secondaryContainer,
				) {
					Text(
						text = activeLabel,
						style = MaterialTheme.typography.labelSmall,
						fontWeight = FontWeight.SemiBold,
						color = cs.onSecondaryContainer,
						modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
					)
				}
			}

			Spacer(Modifier.height(14.dp))

			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.spacedBy(14.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				ThemeSkeletonPreview(
					mode = selectedMode,
					modifier = Modifier
						.width(114.dp)
						.aspectRatio(0.64f),
				)

				Column(
					modifier = Modifier.weight(1f),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					options.forEach { (option, label) ->
						ThemeModePillButton(
							option = option,
							label = label,
							selected = option == selectedMode,
							onClick = {
								haptic(HapticEffect.CONFIRM)
								onSelectMode(option)
							},
						)
					}
				}
			}
		}
	}
}

@Composable
private fun ThemeSkeletonPreview(
	mode: ThemeModeOption,
	modifier: Modifier = Modifier,
) {
	val cs = MaterialTheme.colorScheme
	val motion = MaterialTheme.motionScheme
	val accent = cs.primary

	val lightBg = Color(0xFFF6F2F8)
	val lightCard = Color(0xFFFFFFFF)
	val lightInk = Color(0xFF1D1B20)

	val darkBg = Color(0xFF141218)
	val darkCard = Color(0xFF211F26)
	val darkInk = Color(0xFFE6E0E9)

	val blackBg = Color(0xFF000000)
	val blackCard = Color(0xFF121214)
	val blackInk = Color(0xFFF2EFF4)

	val targetBg = when (mode) {
		ThemeModeOption.LIGHT -> lightBg
		ThemeModeOption.DARK -> darkBg
		ThemeModeOption.BLACK -> blackBg
		ThemeModeOption.SYSTEM -> lightBg
	}
	val targetCard = when (mode) {
		ThemeModeOption.LIGHT -> lightCard
		ThemeModeOption.DARK -> darkCard
		ThemeModeOption.BLACK -> blackCard
		ThemeModeOption.SYSTEM -> lightCard
	}
	val targetInk = when (mode) {
		ThemeModeOption.LIGHT -> lightInk
		ThemeModeOption.DARK -> darkInk
		ThemeModeOption.BLACK -> blackInk
		ThemeModeOption.SYSTEM -> lightInk
	}

	val animatedBg by animateColorAsState(targetBg, motion.defaultEffectsSpec(), label = "skelBg")
	val animatedCard by animateColorAsState(targetCard, motion.defaultEffectsSpec(), label = "skelCard")
	val animatedInk by animateColorAsState(targetInk, motion.defaultEffectsSpec(), label = "skelInk")
	val splitAlpha by animateFloatAsState(
		targetValue = if (mode == ThemeModeOption.SYSTEM) 1f else 0f,
		animationSpec = motion.defaultEffectsSpec(),
		label = "skelSplit",
	)

	val frameShape = RoundedCornerShape(20.dp)
	Box(
		modifier = modifier
			.clip(frameShape)
			.border(1.5.dp, cs.outlineVariant, frameShape),
	) {
		Canvas(modifier = Modifier.matchParentSize()) {
			drawSkeletonScreen(
				bg = animatedBg,
				card = animatedCard,
				ink = animatedInk,
				accent = accent,
			)
			if (splitAlpha > 0.01f) {
				val diagonalHalf = Path().apply {
					moveTo(size.width, 0f)
					lineTo(size.width, size.height)
					lineTo(0f, size.height)
					close()
				}
				clipPath(diagonalHalf) {
					drawSkeletonScreen(
						bg = darkBg.copy(alpha = splitAlpha),
						card = darkCard.copy(alpha = splitAlpha),
						ink = darkInk.copy(alpha = splitAlpha),
						accent = accent.copy(alpha = splitAlpha),
					)
				}
			}
		}
	}
}

private fun DrawScope.drawSkeletonScreen(
	bg: Color,
	card: Color,
	ink: Color,
	accent: Color,
) {
	fun rect(color: Color, x: Float, y: Float, w: Float, h: Float, r: Float = 0.06f) {
		drawRoundRect(
			color = color,
			topLeft = Offset(x * size.width, y * size.height),
			size = Size(w * size.width, h * size.height),
			cornerRadius = CornerRadius(r * size.width),
		)
	}

	drawRect(bg)

	// Status bar skeleton
	rect(ink.copy(alpha = 0.35f), 0.10f, 0.045f, 0.18f, 0.022f, r = 0.04f)
	rect(ink.copy(alpha = 0.35f), 0.76f, 0.045f, 0.14f, 0.022f, r = 0.04f)

	// Top bar: back circle + title pill + action circle
	drawCircle(
		color = card,
		radius = size.width * 0.065f,
		center = Offset(size.width * 0.16f, size.height * 0.135f),
	)
	rect(ink.copy(alpha = 0.80f), 0.27f, 0.118f, 0.38f, 0.034f, r = 0.04f)
	drawCircle(
		color = card,
		radius = size.width * 0.065f,
		center = Offset(size.width * 0.84f, size.height * 0.135f),
	)

	// 2x2 manga cover grid skeleton
	val cols = listOf(0.09f, 0.525f)
	val rows = listOf(0.22f, 0.535f)
	val cardW = 0.385f
	val coverH = 0.225f
	rows.forEachIndexed { rIdx, ry ->
		cols.forEachIndexed { cIdx, cx ->
			rect(card, cx, ry, cardW, coverH, r = 0.08f)
			// Subtle accent badge on first cover
			if (rIdx == 0 && cIdx == 0) {
				rect(accent, cx + cardW - 0.13f, ry + 0.02f, 0.10f, 0.042f, r = 0.04f)
			}
			// Title & subtitle skeleton lines
			rect(ink.copy(alpha = 0.65f), cx + 0.02f, ry + coverH + 0.022f, cardW * 0.78f, 0.022f, r = 0.03f)
			rect(ink.copy(alpha = 0.30f), cx + 0.02f, ry + coverH + 0.052f, cardW * 0.48f, 0.018f, r = 0.03f)
		}
	}

	// Floating bottom navigation pill
	rect(card, 0.10f, 0.865f, 0.80f, 0.085f, r = 0.18f)
	rect(accent, 0.16f, 0.888f, 0.22f, 0.040f, r = 0.10f)
	drawCircle(
		color = ink.copy(alpha = 0.35f),
		radius = size.width * 0.034f,
		center = Offset(size.width * 0.54f, size.height * 0.908f),
	)
	drawCircle(
		color = ink.copy(alpha = 0.35f),
		radius = size.width * 0.034f,
		center = Offset(size.width * 0.76f, size.height * 0.908f),
	)
}

@Composable
private fun ThemeModePillButton(
	option: ThemeModeOption,
	label: String,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val cs = MaterialTheme.colorScheme
	val motion = MaterialTheme.motionScheme
	val interactionSource = remember { MutableInteractionSource() }
	val pressed by interactionSource.collectIsPressedAsState()
	val scale by animateFloatAsState(
		targetValue = if (pressed) 0.96f else 1f,
		animationSpec = motion.fastSpatialSpec(),
		label = "modePressScale",
	)
	val containerColor by animateColorAsState(
		targetValue = if (selected) cs.primaryContainer else cs.surfaceContainerHigh,
		animationSpec = motion.fastEffectsSpec(),
		label = "modeBg",
	)
	val contentColor by animateColorAsState(
		targetValue = if (selected) cs.onPrimaryContainer else cs.onSurface,
		animationSpec = motion.fastEffectsSpec(),
		label = "modeFg",
	)
	val borderColor by animateColorAsState(
		targetValue = if (selected) cs.primary else Color.Transparent,
		animationSpec = motion.fastEffectsSpec(),
		label = "modeBorder",
	)
	val cornerRadius by animateDpAsState(
		targetValue = if (selected) 16.dp else 12.dp,
		animationSpec = motion.fastSpatialSpec(),
		label = "modeCorner",
	)

	val shape = RoundedCornerShape(cornerRadius)
	val centerHolder = remember { arrayOf(Offset.Unspecified) }

	Row(
		modifier = Modifier
			.fillMaxWidth()
			.onGloballyPositioned { coords ->
				centerHolder[0] = coords.boundsInWindow().center
			}
			.graphicsLayer {
				scaleX = scale
				scaleY = scale
			}
			.clip(shape)
			.background(containerColor)
			.border(1.5.dp, borderColor, shape)
			.clickable(
				interactionSource = interactionSource,
				indication = LocalIndication.current,
				role = Role.RadioButton,
				onClick = {
					val c = centerHolder[0]
					if (c != Offset.Unspecified) {
						ThemeSwitchCoverActivity.recordRevealOrigin(c.x, c.y)
					}
					onClick()
				},
			)
			.padding(horizontal = 12.dp, vertical = 10.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		ModeSwatchDot(option = option, borderColor = cs.outlineVariant)
		Spacer(Modifier.width(10.dp))
		Text(
			text = label,
			style = MaterialTheme.typography.labelLarge,
			fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
			color = contentColor,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier.weight(1f),
		)
		AnimatedVisibility(
			visible = selected,
			enter = fadeIn(motion.fastEffectsSpec()) + scaleIn(motion.fastSpatialSpec(), initialScale = 0.6f),
			exit = fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastSpatialSpec(), targetScale = 0.6f),
		) {
			Box(
				modifier = Modifier
					.size(20.dp)
					.clip(CircleShape)
					.background(cs.primary),
				contentAlignment = Alignment.Center,
			) {
				Icon(
					painter = painterResource(R.drawable.ic_check),
					contentDescription = null,
					tint = cs.onPrimary,
					modifier = Modifier.size(13.dp),
				)
			}
		}
	}
}

@Composable
private fun ModeSwatchDot(
	option: ThemeModeOption,
	borderColor: Color,
) {
	Canvas(modifier = Modifier.size(18.dp)) {
		val r = size.minDimension / 2f
		when (option) {
			ThemeModeOption.SYSTEM -> {
				drawCircle(Color(0xFFF6F2F8), radius = r)
				val half = Path().apply {
					moveTo(size.width, 0f)
					lineTo(size.width, size.height)
					lineTo(0f, size.height)
					close()
				}
				clipPath(half) {
					drawCircle(Color(0xFF1D1B20), radius = r)
				}
			}
			ThemeModeOption.LIGHT -> drawCircle(Color(0xFFF6F2F8), radius = r)
			ThemeModeOption.DARK -> drawCircle(Color(0xFF211F26), radius = r)
			ThemeModeOption.BLACK -> drawCircle(Color.Black, radius = r)
		}
		drawCircle(
			color = borderColor,
			radius = r - 0.75.dp.toPx(),
			style = Stroke(width = 1.5.dp.toPx()),
		)
	}
}
