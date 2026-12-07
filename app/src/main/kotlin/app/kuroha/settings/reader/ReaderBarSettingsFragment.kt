package app.kuroha.settings.reader

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import app.kuroha.settings.compose.SettingsSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.prefs.ReaderControl
import app.kuroha.core.util.ext.HapticEffect
import app.kuroha.core.util.ext.rememberHapticEffect
import app.kuroha.main.ui.nav.rememberAnyDrawablePainter
import app.kuroha.reader.ui.ReaderActionsView
import app.kuroha.settings.compose.BaseComposeSettingsFragment
import app.kuroha.settings.compose.ConfirmDialog
import app.kuroha.settings.compose.KurohaTheme
import app.kuroha.settings.compose.SettingsItem
import app.kuroha.settings.compose.SettingsScaffold
import app.kuroha.settings.compose.groupItemShape
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Customises the reader's bottom bar: one list holding every control, toggled with a switch and
 * reordered by dragging its handle. The preview on top is the real [ReaderActionsView] reading the
 * same preference, so it always matches the reader.
 */
@AndroidEntryPoint
class ReaderBarSettingsFragment :
	BaseComposeSettingsFragment(R.string.reader_controls_in_bottom_bar) {

	@Inject
	lateinit var settings: AppSettings

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View = ComposeView(requireContext()).apply {
		setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		setContent {
			KurohaTheme {
				ReaderBarScreen(
					initial = settings.readerControlsLayout,
					onChanged = { settings.readerControlsLayout = it },
				)
			}
		}
	}
}

private typealias BarLayout = List<Pair<ReaderControl, Boolean>>

@Composable
private fun ReaderBarScreen(
	initial: BarLayout,
	onChanged: (BarLayout) -> Unit,
) {
	var layout by remember { mutableStateOf(initial) }
	val apply: (BarLayout) -> Unit = { value ->
		layout = value
		onChanged(value)
	}
	SettingsScaffold {
		item { BottomBarPreview() }
		item { Spacer(Modifier.height(16.dp).fillMaxWidth()) }
		item { ControlList(layout = layout, onChange = apply) }
	}
}

@Composable
private fun BottomBarPreview() {
	androidx.compose.material3.Surface(
		shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
		color = MaterialTheme.colorScheme.surfaceContainerHigh,
		modifier = Modifier.fillMaxWidth(),
	) {
		Column(
			modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
		) {
			androidx.compose.material3.Slider(
				value = 4f,
				onValueChange = {},
				valueRange = 0f..12f,
				modifier = Modifier.fillMaxWidth(),
			)
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
				verticalAlignment = Alignment.CenterVertically,
			) {
				listOf(
					R.drawable.ic_list,
					R.drawable.ic_bookmark,
					R.drawable.ic_save,
					R.drawable.ic_timer,
					R.drawable.ic_settings,
				).forEach { iconRes ->
					Icon(
						painter = painterResource(iconRes),
						contentDescription = null,
						tint = MaterialTheme.colorScheme.onSurfaceVariant,
						modifier = Modifier.size(22.dp),
					)
				}
			}
		}
	}
}

/**
 * The whole bar as one reorderable settings group. Rows are uniform height, so a drag is turned
 * into an index shift by dividing the accumulated offset by the row pitch.
 */
@Composable
private fun ControlList(
	layout: BarLayout,
	onChange: (BarLayout) -> Unit,
) {
	val haptic = rememberHapticEffect()
	val gap = with(LocalDensity.current) { GROUP_GAP.toPx() }
	var rowPitch by remember { mutableFloatStateOf(0f) }
	var dragIndex by remember { mutableIntStateOf(-1) }
	var dragOffset by remember { mutableFloatStateOf(0f) }

	val onDrag: (Float) -> Unit = { dy ->
		dragOffset += dy
		if (rowPitch > 0f && dragIndex >= 0) {
			val target = (dragIndex + (dragOffset / rowPitch).roundToInt())
				.coerceIn(0, layout.lastIndex)
			if (target != dragIndex) {
				onChange(layout.toMutableList().apply { add(target, removeAt(dragIndex)) })
				dragOffset -= (target - dragIndex) * rowPitch
				dragIndex = target
				haptic(HapticEffect.LIGHT_TICK)
			}
		}
	}

	Column {
		var isConfirmingReset by remember { mutableStateOf(false) }
		SettingsGroupTitle(
			title = stringResource(R.string.customize),
			isResetEnabled = layout != DEFAULT_LAYOUT,
			onResetClick = { isConfirmingReset = true },
		)
		if (isConfirmingReset) {
			ConfirmDialog(
				title = stringResource(R.string.reset),
				message = stringResource(R.string.config_reset_confirm),
				confirmLabel = stringResource(R.string.reset),
				icon = R.drawable.ic_restart,
				onConfirm = {
					onChange(DEFAULT_LAYOUT)
					haptic(HapticEffect.CONFIRM)
				},
				onDismiss = { isConfirmingReset = false },
			)
		}
		layout.forEachIndexed { index, (control, isShown) ->
			// Keyed by control so each row's state — and its slide animation — follows the item as
			// the list reorders instead of staying with the slot.
			key(control) {
				val isDragging = index == dragIndex
				val slide = rememberReorderSlide(index, rowPitch, isDragging)
				ControlRow(
					control = control,
					isShown = isShown,
					shape = groupItemShape(index, layout.size),
					modifier = Modifier
						.zIndex(if (isDragging) 1f else 0f)
						.graphicsLayer {
							translationY = if (isDragging) dragOffset else slide.floatValue
							shadowElevation = if (isDragging) DRAG_ELEVATION.toPx() else 0f
						}
						.onSizeChanged { rowPitch = it.height + gap },
					onToggle = {
						onChange(layout.toMutableList().apply { this[index] = control to !isShown })
					},
					onDragStart = {
						dragIndex = index
						dragOffset = 0f
						haptic(HapticEffect.GESTURE_START)
					},
					onDrag = onDrag,
					onDragEnd = {
						dragIndex = -1
						dragOffset = 0f
						haptic(HapticEffect.GESTURE_END)
					},
				)
			}
			if (index < layout.lastIndex) {
				Spacer(Modifier.height(GROUP_GAP))
			}
		}
	}
}

/**
 * Rows displaced by a drag are re-composed straight into their new slot, which reads as a jump.
 * Offset the row back to where it used to be and spring it into place so it visibly travels.
 * The dragged row is excluded — it already follows the finger.
 *
 * The displacement is seeded during composition, not from the effect: an effect runs after the
 * frame is composed, so the row would be drawn once at its destination before jumping back to
 * start the animation — which is exactly the flicker this avoids.
 */
@Composable
internal fun rememberReorderSlide(
	index: Int,
	pitch: Float,
	isDragging: Boolean,
): FloatState {
	val slide = remember { mutableFloatStateOf(0f) }
	val previousIndex = remember { mutableIntStateOf(index) }
	if (previousIndex.intValue != index) {
		if (pitch > 0f && !isDragging) {
			slide.floatValue += (previousIndex.intValue - index) * pitch
		}
		previousIndex.intValue = index
	}
	LaunchedEffect(index) {
		if (slide.floatValue != 0f) {
			animate(
				initialValue = slide.floatValue,
				targetValue = 0f,
				animationSpec = spring(
					dampingRatio = Spring.DampingRatioNoBouncy,
					stiffness = Spring.StiffnessMediumLow,
				),
			) { value, _ -> slide.floatValue = value }
		}
	}
	return slide
}

/** Group heading with the reset action parked at its end, which is where it stays out of the way. */
@Composable
private fun SettingsGroupTitle(
	title: String,
	isResetEnabled: Boolean,
	onResetClick: () -> Unit,
) {
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Text(
			text = title.uppercase(),
			style = MaterialTheme.typography.labelMedium,
			fontWeight = FontWeight.SemiBold,
			color = MaterialTheme.colorScheme.primary,
			modifier = Modifier.weight(1f),
		)
		TextButton(onClick = onResetClick, enabled = isResetEnabled) {
			Icon(
				painter = painterResource(R.drawable.ic_restart),
				contentDescription = null,
				modifier = Modifier.size(18.dp),
			)
			Spacer(Modifier.width(6.dp))
			Text(stringResource(R.string.reset))
		}
	}
}

@Composable
private fun ControlRow(
	control: ReaderControl,
	isShown: Boolean,
	shape: Shape,
	modifier: Modifier,
	onToggle: () -> Unit,
	onDragStart: () -> Unit,
	onDrag: (Float) -> Unit,
	onDragEnd: () -> Unit,
) {
	SettingsItem(
		title = stringResource(control.titleResId),
		subtitle = control.summaryResId.takeIf { it != 0 }?.let { stringResource(it) },
		icon = control.iconResId,
		shape = shape,
		modifier = modifier,
		onClick = onToggle,
		trailing = {
			Row(verticalAlignment = Alignment.CenterVertically) {
				SettingsSwitch(checked = isShown, onCheckedChange = { onToggle() })
				DragHandle(onDragStart = onDragStart, onDrag = onDrag, onDragEnd = onDragEnd)
			}
		},
	)
}

@Composable
internal fun DragHandle(
	onDragStart: () -> Unit,
	onDrag: (Float) -> Unit,
	onDragEnd: () -> Unit,
) {
	// The gesture outlives recompositions of the list, so always call through to the latest
	// lambdas — a captured one would reorder against a stale list.
	val currentOnDragStart by rememberUpdatedState(onDragStart)
	val currentOnDrag by rememberUpdatedState(onDrag)
	val currentOnDragEnd by rememberUpdatedState(onDragEnd)
	Box(
		modifier = Modifier
			.size(44.dp)
			.pointerInput(Unit) {
				detectDragGestures(
					onDragStart = { currentOnDragStart() },
					onDragEnd = { currentOnDragEnd() },
					onDragCancel = { currentOnDragEnd() },
					onDrag = { change, amount ->
						change.consume()
						currentOnDrag(amount.y)
					},
				)
			},
		contentAlignment = Alignment.Center,
	) {
		Image(
			painter = rememberAnyDrawablePainter(R.drawable.ic_reorder_handle),
			contentDescription = null,
			modifier = Modifier.size(24.dp),
			colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurfaceVariant),
		)
	}
}

/** The bar as it ships: the default controls in their default order, everything else hidden. */
private val DEFAULT_LAYOUT: BarLayout = ReaderControl.DEFAULT.map { it to true } +
	ReaderControl.entries.filterNot { it in ReaderControl.DEFAULT }.map { it to false }

private val GROUP_GAP = 2.dp
private val DRAG_ELEVATION = 8.dp
