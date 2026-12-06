package app.kuroha.alternatives.ui

import android.content.Context
import android.content.DialogInterface
import androidx.annotation.UiContext
import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import app.kuroha.R
import app.kuroha.core.model.getTitle
import app.kuroha.core.model.isLocal
import app.kuroha.core.ui.dialog.DialogCornerAction
import app.kuroha.core.ui.dialog.ExpressiveDialogCard
import app.kuroha.core.ui.dialog.ExpressivePillButton
import app.kuroha.settings.compose.KurohaTheme
import org.koitharu.kotatsu.parsers.model.Manga

class MangaUnavailableDialog private constructor(
	private val delegate: AlertDialog,
) : DialogInterface by delegate {

	val isShowing: Boolean
		get() = delegate.isShowing

	fun show() {
		delegate.show()
	}

	class Builder(@UiContext private val context: Context, private val manga: Manga) {

		private var onAlternatives: Runnable? = null

		fun setOnAlternativesClickListener(listener: Runnable) = apply {
			onAlternatives = listener
		}

		fun create(): MangaUnavailableDialog {
			val sourceTitle = if (manga.isLocal) null else manga.source.getTitle(context)
			val message = if (sourceTitle != null) {
				context.getString(R.string.manga_unavailable_message, manga.title, sourceTitle)
			} else {
				context.getString(R.string.manga_unavailable_message_no_source, manga.title)
			}

			lateinit var dialog: AlertDialog
			val composeView = ComposeView(context).apply {
				setContent {
					KurohaTheme {
						ExpressiveDialogCard(
							icon = painterResource(R.drawable.ic_error_large),
							title = stringResource(R.string.manga_unavailable_title),
							cornerAction = DialogCornerAction(
								icon = painterResource(R.drawable.ic_close),
								label = stringResource(R.string.close),
								onClick = { dialog.dismiss() },
							),
							footer = {
								ExpressivePillButton(
									text = stringResource(R.string.alternatives),
									primary = true,
								) {
									dialog.dismiss()
									onAlternatives?.run()
								}
							},
						) {
							Row(
								modifier = Modifier.fillMaxWidth(),
								verticalAlignment = Alignment.CenterVertically,
							) {
								AsyncImage(
									model = manga.coverUrl,
									contentDescription = manga.title,
									contentScale = ContentScale.Crop,
									modifier = Modifier
										.width(64.dp)
										.aspectRatio(13f / 18f)
										.clip(RoundedCornerShape(12.dp)),
								)
								Spacer(Modifier.width(12.dp))
								Text(
									text = message,
									style = MaterialTheme.typography.bodyMedium,
									color = MaterialTheme.colorScheme.onSurfaceVariant,
									modifier = Modifier.weight(1f),
								)
							}
						}
					}
				}
			}

			dialog = MaterialAlertDialogBuilder(context)
				.setView(composeView)
				.create()
			dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
			return MangaUnavailableDialog(dialog)
		}
	}
}
