package app.kuroha.details.ui.scrobbling

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.activityViewModels
import coil3.compose.AsyncImage
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.nav.router
import app.kuroha.core.ui.compose.KurohaTheme
import app.kuroha.core.ui.sheet.BaseAdaptiveSheet
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.core.util.ext.sanitize
import app.kuroha.databinding.SheetListModeBinding
import app.kuroha.details.ui.DetailsViewModel
import app.kuroha.scrobbling.common.domain.model.ScrobblingInfo
import app.kuroha.scrobbling.common.domain.model.ScrobblingStatus

@AndroidEntryPoint
class ScrobblingInfoSheet : BaseAdaptiveSheet<SheetListModeBinding>() {

	private val viewModel by activityViewModels<DetailsViewModel>()
	private var scrobblerIndex: Int = -1

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		scrobblerIndex = requireArguments().getInt(AppRouter.KEY_INDEX, scrobblerIndex)
	}

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?): SheetListModeBinding {
		return SheetListModeBinding.inflate(inflater, container, false)
	}

	override fun onViewBindingCreated(binding: SheetListModeBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		viewModel.onError.observeEvent(viewLifecycleOwner) {
			Toast.makeText(binding.root.context, it.getDisplayMessage(binding.root.resources), Toast.LENGTH_SHORT)
				.show()
		}

		binding.composeView.setContent {
			KurohaTheme {
				val scrobblings by viewModel.scrobblingInfo.collectAsState()
				val scrobbling = scrobblings.getOrNull(scrobblerIndex)
				if (scrobbling == null) {
					LaunchedEffect(Unit) { dismissAllowingStateLoss() }
				} else {
					ScrobblingInfoContent(
						scrobbling = scrobbling,
						onUpdate = { rating, status ->
							viewModel.updateScrobbling(
								index = scrobblerIndex,
								rating = rating,
								status = status,
							)
						},
						onOpenCover = {
							router.openImage(
								url = scrobbling.coverUrl,
								source = null,
								anchor = binding.composeView,
							)
						},
						onOpenBrowser = {
							if (!router.openExternalBrowser(scrobbling.externalUrl, getString(R.string.open_in_browser))) {
								Toast.makeText(requireContext(), R.string.operation_not_supported, Toast.LENGTH_SHORT).show()
							}
						},
						onEdit = {
							val manga = viewModel.manga.value ?: return@ScrobblingInfoContent
							activity?.router?.showScrobblingSelectorSheet(manga, scrobbling.scrobbler)
							dismiss()
						},
						onUnregister = {
							viewModel.unregisterScrobbling(scrobblerIndex)
							dismiss()
						},
					)
				}
			}
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScrobblingInfoContent(
	scrobbling: ScrobblingInfo,
	onUpdate: (Float, ScrobblingStatus?) -> Unit,
	onOpenCover: () -> Unit,
	onOpenBrowser: () -> Unit,
	onEdit: () -> Unit,
	onUnregister: () -> Unit,
) {
	val statusLabels = stringArrayResource(R.array.scrobbling_statuses)
	var menuExpanded by remember { mutableStateOf(false) }
	var statusExpanded by remember { mutableStateOf(false) }
	var ratingSlider by remember(scrobbling.rating) { mutableFloatStateOf(scrobbling.rating.coerceIn(0f, 1f)) }

	Column(
		modifier = Modifier
			.fillMaxWidth()
			.verticalScroll(rememberScrollState())
			.navigationBarsPadding()
			.padding(horizontal = 20.dp, vertical = 16.dp),
	) {
		Row(
			verticalAlignment = Alignment.CenterVertically,
			modifier = Modifier.fillMaxWidth(),
		) {
			Icon(
				painter = painterResource(scrobbling.scrobbler.iconResId),
				contentDescription = stringResource(scrobbling.scrobbler.titleResId),
				modifier = Modifier.size(24.dp),
			)
			Spacer(modifier = Modifier.width(10.dp))
			Text(
				text = scrobbling.title,
				style = MaterialTheme.typography.titleLarge,
				fontWeight = FontWeight.SemiBold,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
				modifier = Modifier.weight(1f),
			)
			Box {
				IconButton(onClick = { menuExpanded = true }) {
					Icon(
						painter = painterResource(R.drawable.ic_more_horiz),
						contentDescription = null,
					)
				}
				DropdownMenu(
					expanded = menuExpanded,
					onDismissRequest = { menuExpanded = false },
				) {
					DropdownMenuItem(
						text = { Text(stringResource(R.string.open_in_browser)) },
						onClick = {
							menuExpanded = false
							onOpenBrowser()
						},
					)
					DropdownMenuItem(
						text = { Text(stringResource(R.string.edit)) },
						onClick = {
							menuExpanded = false
							onEdit()
						},
					)
					DropdownMenuItem(
						text = { Text(stringResource(R.string.remove)) },
						onClick = {
							menuExpanded = false
							onUnregister()
						},
					)
				}
			}
		}

		Spacer(modifier = Modifier.height(14.dp))

		Row(
			horizontalArrangement = Arrangement.spacedBy(14.dp),
			verticalAlignment = Alignment.Top,
			modifier = Modifier.fillMaxWidth(),
		) {
			AsyncImage(
				model = scrobbling.coverUrl,
				contentDescription = null,
				contentScale = ContentScale.Crop,
				modifier = Modifier
					.width(86.dp)
					.aspectRatio(2f / 3f)
					.clip(RoundedCornerShape(12.dp))
					.clickable(onClick = onOpenCover),
			)
			Column(modifier = Modifier.weight(1f)) {
				ExposedDropdownMenuBox(
					expanded = statusExpanded,
					onExpandedChange = { statusExpanded = it },
				) {
					val selectedLabel = scrobbling.status?.let { statusLabels.getOrNull(it.ordinal) }.orEmpty()
					OutlinedTextField(
						value = selectedLabel,
						onValueChange = {},
						readOnly = true,
						trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = statusExpanded) },
						shape = RoundedCornerShape(14.dp),
						modifier = Modifier
							.menuAnchor(MenuAnchorType.PrimaryNotEditable)
							.fillMaxWidth(),
					)
					ExposedDropdownMenu(
						expanded = statusExpanded,
						onDismissRequest = { statusExpanded = false },
					) {
						ScrobblingStatus.entries.forEach { st ->
							DropdownMenuItem(
								text = { Text(statusLabels.getOrNull(st.ordinal) ?: st.name) },
								onClick = {
									statusExpanded = false
									onUpdate(ratingSlider, st)
								},
							)
						}
					}
				}

				Spacer(modifier = Modifier.height(12.dp))

				Text(
					text = "★ ${(ratingSlider * 100).toInt() / 10f} / 10",
					style = MaterialTheme.typography.labelLarge,
					color = MaterialTheme.colorScheme.primary,
				)
				Slider(
					value = ratingSlider,
					onValueChange = { ratingSlider = it },
					onValueChangeFinished = {
						onUpdate(ratingSlider, scrobbling.status)
					},
					valueRange = 0f..1f,
					steps = 9,
					modifier = Modifier.fillMaxWidth(),
				)
			}
		}

		val desc = scrobbling.description?.sanitize()?.toString()
		if (!desc.isNullOrBlank()) {
			Spacer(modifier = Modifier.height(14.dp))
			Text(
				text = desc,
				style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
			)
		}
	}
}
