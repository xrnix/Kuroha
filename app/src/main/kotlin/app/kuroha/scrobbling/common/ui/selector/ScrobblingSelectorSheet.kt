package app.kuroha.scrobbling.common.ui.selector

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.viewModels
import coil3.compose.AsyncImage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import app.kuroha.R
import app.kuroha.core.exceptions.resolve.ExceptionResolver
import app.kuroha.core.nav.AppRouter
import app.kuroha.settings.compose.KurohaTheme
import app.kuroha.core.ui.sheet.BaseAdaptiveSheet
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.core.util.ext.viewLifecycleScope
import app.kuroha.databinding.SheetListModeBinding
import app.kuroha.list.ui.model.LoadingFooter
import app.kuroha.list.ui.model.LoadingState
import app.kuroha.scrobbling.common.domain.model.ScrobblerManga
import app.kuroha.scrobbling.common.ui.selector.model.ScrobblerHint

@AndroidEntryPoint
class ScrobblingSelectorSheet : BaseAdaptiveSheet<SheetListModeBinding>() {

	private val viewModel by viewModels<ScrobblingSelectorViewModel>()

	override fun onApplyWindowInsets(v: android.view.View, insets: androidx.core.view.WindowInsetsCompat): androidx.core.view.WindowInsetsCompat = insets

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?): SheetListModeBinding {
		return SheetListModeBinding.inflate(inflater, container, false)
	}

	override fun onViewBindingCreated(binding: SheetListModeBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		disableFitToContents()

		val initialSelectedId = arguments?.getInt(AppRouter.KEY_ID, -1) ?: -1
		if (initialSelectedId != -1) {
			val idx = viewModel.availableScrobblers.indexOfFirst { it.scrobblerService.id == initialSelectedId }
			if (idx >= 0) {
				viewModel.setScrobblerIndex(idx)
			}
		}

		viewModel.onError.observeEvent(viewLifecycleOwner, ::onError)
		viewModel.onClose.observeEvent(viewLifecycleOwner) {
			dismiss()
		}

		binding.composeView.setContent {
			KurohaTheme {
				ScrobblingSelectorContent(
					viewModel = viewModel,
					onRetry = ::onRetryClick,
				)
			}
		}
	}

	private fun onRetryClick(error: Throwable) {
		if (ExceptionResolver.canResolve(error)) {
			viewLifecycleScope.launch {
				if (exceptionResolver.resolve(error)) {
					viewModel.retry()
				}
			}
		} else {
			viewModel.retry()
		}
	}

	private fun onError(e: Throwable) {
		Toast.makeText(requireContext(), e.getDisplayMessage(resources), Toast.LENGTH_LONG).show()
		if (viewModel.isEmpty) {
			dismissAllowingStateLoss()
		}
	}
}

@Composable
private fun ScrobblingSelectorContent(
	viewModel: ScrobblingSelectorViewModel,
	onRetry: (Throwable) -> Unit,
) {
	val content by viewModel.content.collectAsState()
	val selectedItemId by viewModel.selectedItemId.collectAsState()
	val isLoading by viewModel.isLoading.collectAsState()
	val selectedTabIndex by viewModel.selectedScrobblerIndex.collectAsState()
	val scrobblers = viewModel.availableScrobblers

	var searchOpen by remember { mutableStateOf(false) }
	var query by remember { mutableStateOf("") }

	Column(
		modifier = Modifier
			.fillMaxWidth()
			.navigationBarsPadding()
			.padding(top = 8.dp),
	) {
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 16.dp, vertical = 4.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Text(
				text = stringResource(R.string.tracking),
				style = MaterialTheme.typography.titleLarge,
				modifier = Modifier.weight(1f),
			)
			IconButton(onClick = { searchOpen = !searchOpen }) {
				Icon(
					painter = painterResource(if (searchOpen) R.drawable.ic_close else R.drawable.ic_search),
					contentDescription = stringResource(R.string.search),
				)
			}
			Spacer(modifier = Modifier.width(4.dp))
			Button(
				onClick = { viewModel.onDoneClick() },
				enabled = !isLoading,
				shape = RoundedCornerShape(50),
				contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
			) {
				if (isLoading) {
					CircularProgressIndicator(
						modifier = Modifier.size(18.dp),
						strokeWidth = 2.dp,
					)
				} else {
					Icon(
						painter = painterResource(R.drawable.ic_check),
						contentDescription = null,
						modifier = Modifier.size(18.dp),
					)
					Spacer(modifier = Modifier.width(6.dp))
					Text(text = stringResource(R.string.done))
				}
			}
		}

		if (searchOpen) {
			OutlinedTextField(
				value = query,
				onValueChange = { query = it },
				placeholder = { Text(stringResource(R.string.search)) },
				singleLine = true,
				shape = RoundedCornerShape(50),
				keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
				keyboardActions = KeyboardActions(
					onSearch = {
						if (query.length >= 3) {
							viewModel.search(query)
							searchOpen = false
						}
					},
				),
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 16.dp, vertical = 8.dp),
			)
		}

		if (scrobblers.size > 1) {
			PrimaryScrollableTabRow(
				selectedTabIndex = selectedTabIndex.coerceIn(0, (scrobblers.size - 1).coerceAtLeast(0)),
				edgePadding = 12.dp,
			) {
				scrobblers.forEachIndexed { index, scrobbler ->
					Tab(
						selected = index == selectedTabIndex,
						enabled = !isLoading,
						onClick = { viewModel.setScrobblerIndex(index) },
						text = { Text(stringResource(scrobbler.scrobblerService.titleResId)) },
						icon = {
							Icon(
								painter = painterResource(scrobbler.scrobblerService.iconResId),
								contentDescription = null,
								modifier = Modifier.size(18.dp),
							)
						},
					)
				}
			}
		}

		LazyColumn(
			contentPadding = PaddingValues(16.dp),
			verticalArrangement = Arrangement.spacedBy(10.dp),
			modifier = Modifier
				.fillMaxWidth()
				.heightIn(min = 240.dp, max = 520.dp),
		) {
			itemsIndexed(content, key = { index, item ->
				when (item) {
					is ScrobblerManga -> "sm_${item.id}"
					else -> "other_${index}_${item.javaClass.simpleName}"
				}
			}) { index, item ->
				if (index >= content.lastIndex - 3) {
					LaunchedEffect(content.size) {
						viewModel.loadNextPage()
					}
				}
				when (item) {
					is ScrobblerManga -> {
						val isSelected = item.id == selectedItemId
						Surface(
							shape = RoundedCornerShape(16.dp),
							color = if (isSelected) {
								MaterialTheme.colorScheme.secondaryContainer
							} else {
								MaterialTheme.colorScheme.surfaceContainerLow
							},
							border = if (isSelected) {
								BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
							} else {
								null
							},
							modifier = Modifier
								.fillMaxWidth()
								.clickable { viewModel.selectItem(item.id) },
						) {
							Row(
								modifier = Modifier.padding(12.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								AsyncImage(
									model = item.cover,
									contentDescription = null,
									contentScale = ContentScale.Crop,
									modifier = Modifier
										.width(48.dp)
										.aspectRatio(2f / 3f)
										.clip(RoundedCornerShape(8.dp)),
								)
								Spacer(modifier = Modifier.width(12.dp))
								Column(modifier = Modifier.weight(1f)) {
									Text(
										text = item.name,
										style = MaterialTheme.typography.bodyLarge,
										fontWeight = FontWeight.Medium,
										maxLines = 2,
										overflow = TextOverflow.Ellipsis,
									)
									if (!item.altName.isNullOrBlank()) {
										Spacer(modifier = Modifier.height(2.dp))
										Text(
											text = item.altName,
											style = MaterialTheme.typography.bodySmall,
											color = MaterialTheme.colorScheme.onSurfaceVariant,
											maxLines = 1,
											overflow = TextOverflow.Ellipsis,
										)
									}
								}
								if (isSelected) {
									Spacer(modifier = Modifier.width(8.dp))
									Icon(
										painter = painterResource(R.drawable.ic_check),
										contentDescription = null,
										tint = MaterialTheme.colorScheme.primary,
									)
								}
							}
						}
					}

					is LoadingFooter, is LoadingState -> {
						Box(
							modifier = Modifier
								.fillMaxWidth()
								.padding(vertical = 20.dp),
							contentAlignment = Alignment.Center,
						) {
							CircularProgressIndicator(modifier = Modifier.size(28.dp))
						}
					}

					is ScrobblerHint -> {
						Column(
							modifier = Modifier
								.fillMaxWidth()
								.padding(24.dp),
							horizontalAlignment = Alignment.CenterHorizontally,
						) {
							if (item.icon != 0) {
								Icon(
									painter = painterResource(item.icon),
									contentDescription = null,
									tint = MaterialTheme.colorScheme.onSurfaceVariant,
									modifier = Modifier.size(40.dp),
								)
								Spacer(modifier = Modifier.height(10.dp))
							}
							Text(
								text = stringResource(item.textPrimary),
								style = MaterialTheme.typography.titleMedium,
								textAlign = TextAlign.Center,
							)
							if (item.textSecondary != 0) {
								Spacer(modifier = Modifier.height(4.dp))
								Text(
									text = stringResource(item.textSecondary),
									style = MaterialTheme.typography.bodyMedium,
									color = MaterialTheme.colorScheme.onSurfaceVariant,
									textAlign = TextAlign.Center,
								)
							}
							if (item.actionStringRes != 0) {
								Spacer(modifier = Modifier.height(12.dp))
								Button(
									onClick = {
										val err = item.error
										if (err != null) {
											onRetry(err)
										} else {
											searchOpen = true
										}
									},
									shape = RoundedCornerShape(50),
								) {
									Text(text = stringResource(item.actionStringRes))
								}
							}
						}
					}
				}
			}
		}
	}
}
