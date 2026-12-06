package app.kuroha.core.ui.dialog

import android.content.Context
import android.content.DialogInterface
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import app.kuroha.settings.compose.KurohaTheme

class BigButtonsAlertDialog private constructor(
	private val delegate: AlertDialog,
) : DialogInterface by delegate {

	fun show() = delegate.show()

	class Builder(private val context: Context) {

		private var titleText: CharSequence? = null
		@DrawableRes
		private var iconResId: Int = 0
		private var positive: ButtonSpec? = null
		private var neutral: ButtonSpec? = null
		private var negative: ButtonSpec? = null

		private data class ButtonSpec(
			val which: Int,
			@StringRes val textId: Int,
			val listener: DialogInterface.OnClickListener?,
		)

		fun setTitle(@StringRes titleResId: Int): Builder {
			titleText = context.getString(titleResId)
			return this
		}

		fun setTitle(title: CharSequence): Builder {
			titleText = title
			return this
		}

		fun setIcon(@DrawableRes iconId: Int): Builder {
			iconResId = iconId
			return this
		}

		fun setPositiveButton(
			@StringRes textId: Int,
			listener: DialogInterface.OnClickListener,
		): Builder {
			positive = ButtonSpec(DialogInterface.BUTTON_POSITIVE, textId, listener)
			return this
		}

		fun setNegativeButton(
			@StringRes textId: Int,
			listener: DialogInterface.OnClickListener? = null,
		): Builder {
			negative = ButtonSpec(DialogInterface.BUTTON_NEGATIVE, textId, listener)
			return this
		}

		fun setNeutralButton(
			@StringRes textId: Int,
			listener: DialogInterface.OnClickListener? = null,
		): Builder {
			neutral = ButtonSpec(DialogInterface.BUTTON_NEUTRAL, textId, listener)
			return this
		}

		fun create(): BigButtonsAlertDialog {
			val buttons = listOfNotNull(positive, neutral, negative)
			lateinit var dialog: AlertDialog
			val composeView = ComposeView(context).apply {
				setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
				setContent {
					KurohaTheme {
						Column(
							modifier = Modifier
								.fillMaxWidth()
								.padding(24.dp),
							horizontalAlignment = Alignment.CenterHorizontally,
							verticalArrangement = Arrangement.spacedBy(8.dp),
						) {
							if (iconResId != 0) {
								Icon(
									painter = painterResource(iconResId),
									contentDescription = null,
									tint = MaterialTheme.colorScheme.secondary,
									modifier = Modifier.size(32.dp),
								)
							}
							val t = titleText
							if (!t.isNullOrEmpty()) {
								Text(
									text = t.toString(),
									style = MaterialTheme.typography.headlineSmall,
									textAlign = TextAlign.Center,
								)
							}
							Spacer(modifier = Modifier.height(8.dp))
							buttons.forEachIndexed { index, spec ->
								val topCorner = if (index == 0) 20.dp else 6.dp
								val bottomCorner = if (index == buttons.lastIndex) 20.dp else 6.dp
								FilledTonalButton(
									onClick = {
										spec.listener?.onClick(dialog, spec.which)
										dialog.dismiss()
									},
									shape = RoundedCornerShape(
										topStart = topCorner,
										topEnd = topCorner,
										bottomStart = bottomCorner,
										bottomEnd = bottomCorner,
									),
									modifier = Modifier
										.fillMaxWidth()
										.height(52.dp),
								) {
									Text(text = context.getString(spec.textId))
								}
							}
						}
					}
				}
			}
			dialog = MaterialAlertDialogBuilder(context)
				.setView(composeView)
				.create()
			return BigButtonsAlertDialog(dialog)
		}
	}
}
