package org.koitharu.kotatsu.core.ui.compose

import android.view.inputmethod.EditorInfo
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.inputmethod.EditorInfoCompat
import org.koitharu.kotatsu.R

val M3EActiveSearchBarHeight = 56.dp

/**
 * Full-width M3E pill search bar with an integrated leading back button, matching the Home screen
 * search bar's color scheme (`surfaceContainerHigh`) with zero detached plates or gaps.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun M3EMergedSearchBar(
	query: String,
	onQueryChange: (String) -> Unit,
	onBack: () -> Unit,
	onSubmit: (String) -> Unit,
	hint: String,
	focusRequester: FocusRequester,
	modifier: Modifier = Modifier,
	isIncognito: Boolean = false,
	showSubmitButton: Boolean = true,
	onVoiceSearch: (() -> Unit)? = null,
) {
	val colors = MaterialTheme.colorScheme
	val motion = MaterialTheme.motionScheme

	Row(
		modifier = modifier
			.fillMaxWidth()
			.height(M3EActiveSearchBarHeight)
			.clip(CircleShape)
			.background(colors.surfaceContainerHigh)
			.padding(start = 4.dp, end = 6.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		IconButton(
			onClick = onBack,
			modifier = Modifier.size(48.dp),
		) {
			Icon(
				painter = painterResource(R.drawable.ic_arrow_back),
				contentDescription = stringResource(R.string.close),
				tint = colors.onSurface,
				modifier = Modifier.size(22.dp),
			)
		}

		Box(
			modifier = Modifier
				.weight(1f)
				.padding(end = 4.dp),
			contentAlignment = Alignment.CenterStart,
		) {
			if (query.isEmpty()) {
				Text(
					text = hint,
					style = MaterialTheme.typography.bodyLarge,
					color = colors.onSurfaceVariant,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}
			IncognitoTextInput(enabled = isIncognito) {
				BasicTextField(
					value = query,
					onValueChange = onQueryChange,
					singleLine = true,
					textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
					cursorBrush = SolidColor(colors.primary),
					keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
					keyboardActions = KeyboardActions(
						onSearch = {
							val trimmed = query.trim()
							if (trimmed.isNotEmpty()) {
								onSubmit(trimmed)
							}
						},
					),
					modifier = Modifier
						.fillMaxWidth()
						.focusRequester(focusRequester),
				)
			}
		}

		if (query.isEmpty()) {
			Row(
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(2.dp),
			) {
				if (isIncognito) {
					Icon(
						painter = painterResource(R.drawable.ic_incognito),
						contentDescription = stringResource(R.string.incognito_mode),
						tint = colors.primary,
						modifier = Modifier
							.padding(end = 6.dp)
							.size(20.dp),
					)
				}
				if (onVoiceSearch != null) {
					IconButton(
						onClick = onVoiceSearch,
						modifier = Modifier.size(44.dp),
					) {
						Icon(
							painter = painterResource(R.drawable.ic_voice_input),
							contentDescription = stringResource(R.string.voice_search),
							tint = colors.onSurfaceVariant,
							modifier = Modifier.size(22.dp),
						)
					}
				}
			}
		} else {
			Row(
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(4.dp),
			) {
				AnimatedVisibility(
					visible = query.isNotEmpty(),
					enter = fadeIn(motion.fastEffectsSpec()) + scaleIn(motion.fastSpatialSpec(), initialScale = 0.78f),
					exit = fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastSpatialSpec(), targetScale = 0.78f),
				) {
					IconButton(
						onClick = { onQueryChange("") },
						modifier = Modifier.size(40.dp),
					) {
						Icon(
							painter = painterResource(R.drawable.ic_close),
							contentDescription = stringResource(R.string.clear),
							tint = colors.onSurfaceVariant,
							modifier = Modifier.size(20.dp),
						)
					}
				}
				if (showSubmitButton) {
					AnimatedVisibility(
						visible = query.isNotBlank(),
						enter = fadeIn(motion.fastEffectsSpec()) + scaleIn(motion.fastSpatialSpec(), initialScale = 0.78f),
						exit = fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastSpatialSpec(), targetScale = 0.78f),
					) {
						Surface(
							onClick = {
								val trimmed = query.trim()
								if (trimmed.isNotEmpty()) onSubmit(trimmed)
							},
							shape = CircleShape,
							color = colors.primaryContainer,
							modifier = Modifier.size(42.dp),
						) {
							Box(contentAlignment = Alignment.Center) {
								Icon(
									painter = painterResource(R.drawable.ic_search),
									contentDescription = stringResource(R.string.search),
									tint = colors.onPrimaryContainer,
									modifier = Modifier.size(20.dp),
								)
							}
						}
					}
				}
			}
		}
		Spacer(Modifier.width(2.dp))
	}
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun IncognitoTextInput(
	enabled: Boolean,
	content: @Composable () -> Unit,
) {
	if (!enabled) {
		content()
		return
	}
	InterceptPlatformTextInput(
		interceptor = { request, nextHandler ->
			val wrapped = PlatformTextInputMethodRequest { outAttributes: EditorInfo ->
				val ic = request.createInputConnection(outAttributes)
				outAttributes.imeOptions = outAttributes.imeOptions or EditorInfoCompat.IME_FLAG_NO_PERSONALIZED_LEARNING
				ic
			}
			nextHandler.startInputMethod(wrapped)
		},
		content = content,
	)
}
