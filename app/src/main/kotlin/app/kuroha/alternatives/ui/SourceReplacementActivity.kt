package app.kuroha.alternatives.ui

import android.os.Bundle
import android.widget.Toast
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.alternatives.domain.AlternativeSourceScope
import app.kuroha.core.model.getTitle
import app.kuroha.core.nav.router
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.list.ui.model.ButtonFooter
import app.kuroha.list.ui.model.EmptyState
import app.kuroha.list.ui.model.LoadingFooter
import app.kuroha.list.ui.model.LoadingState
import org.koitharu.kotatsu.parsers.model.Manga

@AndroidEntryPoint
class SourceReplacementActivity : BaseComposeActivity() {

	private val viewModel by viewModels<SourceReplacementViewModel>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		viewModel.onMigrated.observeEvent(this) { result ->
			if (result.remaining > 0) {
				Toast.makeText(this, R.string.migration_completed, Toast.LENGTH_SHORT).show()
			}
		}
		viewModel.onBatchMigrated.observeEvent(this) { result ->
			if (result.remaining > 0) {
				val message = getString(
					R.string.source_replacement_batch_completed,
					result.replaced,
					result.remaining,
				)
				Toast.makeText(this, message, Toast.LENGTH_LONG).show()
			}
		}
		viewModel.onPlanReady.observeEvent(this) {
			viewModel.showSourceComparison()
		}
		setComposeContent {
			SourceReplacementScreen(
				viewModel = viewModel,
				onBack = { finishAfterTransition() },
				onOpenDetails = { router.openDetails(it) },
			)
		}
	}

	override fun onStop() {
		if (isFinishing) {
			viewModel.cancelPendingChecks()
		}
		super.onStop()
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourceReplacementScreen(
	viewModel: SourceReplacementViewModel,
	onBack: () -> Unit,
	onOpenDetails: (Manga) -> Unit,
) {
	val context = LocalContext.current
	val list by viewModel.list.collectAsState()
	val currentManga by viewModel.currentManga.collectAsState()
	val queuePosition by viewModel.queuePosition.collectAsState()
	val queueSize by viewModel.queueSize.collectAsState()
	val selectedSource by viewModel.selectedSource.collectAsState()
	val isPlanning by viewModel.isPlanning.collectAsState()
	val planningStep by viewModel.planningStep.collectAsState()
	val planningProgress by viewModel.planningProgress.collectAsState()
	val planningTotal by viewModel.planningTotal.collectAsState()
	val planningSourcesRemaining by viewModel.planningSourcesRemaining.collectAsState()
	val planningSampleSize by viewModel.planningSampleSize.collectAsState()
	val planningCurrentSource by viewModel.planningCurrentSource.collectAsState()
	val isManualMode by viewModel.isManualMode.collectAsState()
	val isComparingSources by viewModel.isComparingSources.collectAsState()
	val sourceScope by viewModel.sourceScope.collectAsState()
	val scopeOptions by viewModel.scopeOptions.collectAsState()
	val summary by viewModel.replacementSummary.collectAsState()

	val snackbarHostState = remember { SnackbarHostState() }
	var searchOpen by remember { mutableStateOf(false) }
	var queryInput by remember(currentManga.title) { mutableStateOf(currentManga.title) }
	var menuExpanded by remember { mutableStateOf(false) }
	var migrateTarget by remember { mutableStateOf<Manga?>(null) }

	LaunchedEffect(viewModel) {
		viewModel.onError.collect { event ->
			val error = event.consume() ?: return@collect
			snackbarHostState.showSnackbar(error.getDisplayMessage(context.resources).toString())
		}
	}

	migrateTarget?.let { target ->
		AlertDialog(
			onDismissRequest = { migrateTarget = null },
			icon = { Icon(painterResource(R.drawable.ic_replace), contentDescription = null) },
			title = { Text(stringResource(R.string.replace_source)) },
			text = {
				Text(
					text = stringResource(
						R.string.migrate_confirmation,
						viewModel.manga.title,
						viewModel.manga.source.getTitle(context),
						target.title,
						target.source.getTitle(context),
					),
				)
			},
			confirmButton = {
				Button(
					onClick = {
						migrateTarget = null
						viewModel.migrate(target)
					},
					shape = RoundedCornerShape(50),
				) {
					Text(stringResource(R.string.replace))
				}
			},
			dismissButton = {
				TextButton(onClick = { migrateTarget = null }) {
					Text(stringResource(android.R.string.cancel))
				}
			},
		)
	}

	val titleText = if (summary != null) {
		stringResource(R.string.source_replacement_summary_title)
	} else {
		stringResource(R.string.replace_source)
	}

	val subtitleText = when {
		summary != null || isPlanning -> null
		isComparingSources -> stringResource(R.string.compare_source_matches)
		else -> {
			val target = selectedSource?.getTitle(context) ?: stringResource(R.string.top_source_matches)
			if (queueSize > 1) {
				stringResource(
					R.string.source_replacement_subtitle_batch,
					currentManga.title,
					queuePosition,
					queueSize,
					target,
				)
			} else {
				stringResource(R.string.source_replacement_subtitle, currentManga.title, target)
			}
		}
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = {
					Column {
						Text(text = titleText, maxLines = 1, overflow = TextOverflow.Ellipsis)
						if (!subtitleText.isNullOrEmpty()) {
							Text(
								text = subtitleText,
								style = MaterialTheme.typography.bodySmall,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
						}
					}
				},
				navigationIcon = {
					IconButton(onClick = onBack) {
						Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null)
					}
				},
				actions = {
					if (summary == null && !isPlanning) {
						if (isManualMode && !isComparingSources && selectedSource != null) {
							IconButton(onClick = { searchOpen = !searchOpen }) {
								Icon(
									painter = painterResource(if (searchOpen) R.drawable.ic_close else R.drawable.ic_search),
									contentDescription = stringResource(R.string.search),
								)
							}
						}
						Box {
							IconButton(onClick = { menuExpanded = true }) {
								Icon(painterResource(R.drawable.ic_more_horiz), contentDescription = null)
							}
							DropdownMenu(
								expanded = menuExpanded,
								onDismissRequest = { menuExpanded = false },
							) {
								if (!isComparingSources) {
									DropdownMenuItem(
										text = { Text(stringResource(R.string.choose_source)) },
										onClick = {
											menuExpanded = false
											viewModel.showSourceComparison()
										},
									)
								}
								if (isManualMode && !isComparingSources) {
									DropdownMenuItem(
										text = { Text(stringResource(R.string.next)) },
										onClick = {
											menuExpanded = false
											viewModel.selectNextSource()
										},
									)
								}
								if (isManualMode) {
									DropdownMenuItem(
										text = { Text(stringResource(R.string.skip)) },
										onClick = {
											menuExpanded = false
											viewModel.skipCurrent()
										},
									)
								}
								scopeOptions?.presets?.forEach { preset ->
									val scope = AlternativeSourceScope.Preset(preset.id)
									DropdownMenuItem(
										text = { Text(preset.title) },
										trailingIcon = {
											if (sourceScope == scope) Icon(painterResource(R.drawable.ic_check), null)
										},
										onClick = {
											menuExpanded = false
											viewModel.selectSourceScope(scope)
										},
									)
								}
								DropdownMenuItem(
									text = { Text(stringResource(R.string.enabled_sources)) },
									trailingIcon = {
										if (sourceScope == AlternativeSourceScope.Enabled) Icon(painterResource(R.drawable.ic_check), null)
									},
									onClick = {
										menuExpanded = false
										viewModel.selectSourceScope(AlternativeSourceScope.Enabled)
									},
								)
								if (scopeOptions?.hasDisabledSources == true) {
									DropdownMenuItem(
										text = { Text(stringResource(R.string.disabled_sources)) },
										trailingIcon = {
											if (sourceScope == AlternativeSourceScope.Disabled) Icon(painterResource(R.drawable.ic_check), null)
										},
										onClick = {
											menuExpanded = false
											viewModel.selectSourceScope(AlternativeSourceScope.Disabled)
										},
									)
								}
							}
						}
					}
				},
			)
		},
		snackbarHost = { SnackbarHost(snackbarHostState) },
	) { padding ->
		Box(
			modifier = Modifier
				.fillMaxSize()
				.padding(padding),
		) {
			val repSummary = summary
			when {
				repSummary != null -> {
					Column(
						modifier = Modifier
							.fillMaxSize()
							.padding(24.dp),
						verticalArrangement = Arrangement.Center,
						horizontalAlignment = Alignment.CenterHorizontally,
					) {
						Text(
							text = stringResource(
								when (repSummary.replaced) {
									0 -> R.string.source_replacement_summary_zero_title
									1 -> R.string.source_replacement_summary_one_title
									else -> R.string.source_replacement_summary_many_title
								},
							),
							style = MaterialTheme.typography.headlineSmall,
							fontWeight = FontWeight.SemiBold,
							textAlign = TextAlign.Center,
						)
						Spacer(modifier = Modifier.height(8.dp))
						Text(
							text = when (repSummary.replaced) {
								0 -> stringResource(R.string.source_replacement_summary_zero_message)
								1 -> stringResource(R.string.source_replacement_summary_one_message)
								else -> stringResource(R.string.source_replacement_summary_many_message, repSummary.replaced)
							},
							style = MaterialTheme.typography.bodyMedium,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
							textAlign = TextAlign.Center,
						)
						if (repSummary.sources.isNotEmpty()) {
							Spacer(modifier = Modifier.height(16.dp))
							Text(
								text = repSummary.sources.joinToString(" • ") {
									context.getString(
										R.string.source_replacement_summary_source_item,
										it.source.getTitle(context),
										it.count,
									)
								},
								style = MaterialTheme.typography.bodySmall,
								color = MaterialTheme.colorScheme.primary,
								textAlign = TextAlign.Center,
							)
						}
						Spacer(modifier = Modifier.height(24.dp))
						Button(
							onClick = onBack,
							shape = RoundedCornerShape(50),
							modifier = Modifier.fillMaxWidth(),
						) {
							Text(stringResource(R.string.done))
						}
					}
				}

				isPlanning -> {
					val remaining = (planningTotal - planningProgress).coerceAtLeast(0)
					val stepText = when (planningStep) {
						SourceReplacementStep.COMPARING_SOURCES -> if (planningTotal == 0) {
							stringResource(R.string.source_replacement_step_preparing)
						} else {
							stringResource(R.string.source_replacement_step_comparing, planningSampleSize)
						}
						SourceReplacementStep.MATCHING_TITLES -> stringResource(
							R.string.source_replacement_step_matching,
							selectedSource?.getTitle(context) ?: stringResource(R.string.automatic),
						)
						SourceReplacementStep.SMART_MIX -> stringResource(
							R.string.source_replacement_step_smart_mix,
							planningCurrentSource?.getTitle(context) ?: stringResource(R.string.automatic),
						)
						SourceReplacementStep.APPLYING_MATCHES -> stringResource(R.string.source_replacement_step_applying)
					}
					val remText = when (planningStep) {
						SourceReplacementStep.COMPARING_SOURCES -> if (planningTotal == 0) null else stringResource(
							R.string.source_replacement_remaining_checks,
							planningSourcesRemaining,
							remaining,
						)
						SourceReplacementStep.MATCHING_TITLES -> stringResource(
							R.string.source_replacement_remaining_titles,
							remaining,
						)
						SourceReplacementStep.SMART_MIX -> stringResource(
							R.string.source_replacement_remaining_mix,
							planningSourcesRemaining,
							remaining,
						)
						SourceReplacementStep.APPLYING_MATCHES -> stringResource(
							R.string.source_replacement_remaining_replacements,
							remaining,
						)
					}
					Column(
						modifier = Modifier
							.fillMaxSize()
							.padding(32.dp),
						verticalArrangement = Arrangement.Center,
						horizontalAlignment = Alignment.CenterHorizontally,
					) {
						Text(
							text = stepText,
							style = MaterialTheme.typography.titleMedium,
							textAlign = TextAlign.Center,
						)
						if (remText != null) {
							Spacer(modifier = Modifier.height(6.dp))
							Text(
								text = remText,
								style = MaterialTheme.typography.bodySmall,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
								textAlign = TextAlign.Center,
							)
						}
						Spacer(modifier = Modifier.height(16.dp))
						if (planningTotal > 0) {
							LinearProgressIndicator(
								progress = { (planningProgress.toFloat() / planningTotal).coerceIn(0f, 1f) },
								modifier = Modifier.fillMaxWidth(),
							)
						} else {
							LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
						}
					}
				}

				else -> {
					Column(modifier = Modifier.fillMaxSize()) {
						if (searchOpen) {
							OutlinedTextField(
								value = queryInput,
								onValueChange = { queryInput = it },
								placeholder = { Text(stringResource(R.string.search_manga)) },
								singleLine = true,
								shape = RoundedCornerShape(50),
								keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
								keyboardActions = KeyboardActions(
									onSearch = {
										viewModel.search(queryInput)
										searchOpen = false
									},
								),
								modifier = Modifier
									.fillMaxWidth()
									.padding(horizontal = 16.dp, vertical = 8.dp),
							)
						}

						LazyColumn(
							contentPadding = PaddingValues(16.dp),
							verticalArrangement = Arrangement.spacedBy(10.dp),
							modifier = Modifier.fillMaxSize(),
						) {
							items(list, key = { item ->
								when (item) {
									is MangaAlternativeModel -> "alt_${item.manga.id}"
									is SourceReplacementModel -> "sr_${item.source?.name ?: "manual"}"
									else -> item.javaClass.simpleName
								}
							}) { item ->
								when (item) {
									is MangaAlternativeModel -> {
										AlternativeMangaCard(
											item = item,
											onOpenDetails = { onOpenDetails(item.manga) },
											onSourceClick = { viewModel.selectSource(item.manga.source) },
											onMigrateClick = { migrateTarget = item.manga },
										)
									}

									is SourceReplacementModel -> {
										val src = item.source
										Surface(
											shape = RoundedCornerShape(16.dp),
											color = MaterialTheme.colorScheme.surfaceContainerLow,
											modifier = Modifier
												.fillMaxWidth()
												.clickable { viewModel.selectSource(src) },
										) {
											Column(modifier = Modifier.padding(14.dp)) {
												Row(verticalAlignment = Alignment.CenterVertically) {
													Text(
														text = src?.getTitle(context)
															?: stringResource(R.string.handle_remaining_manually),
														style = MaterialTheme.typography.titleSmall,
														fontWeight = FontWeight.Medium,
														modifier = Modifier.weight(1f),
													)
													if (src != null) {
														Text(
															text = stringResource(R.string.percent_format, item.matchPercent),
															style = MaterialTheme.typography.labelLarge,
															color = MaterialTheme.colorScheme.primary,
														)
													}
													if (item.isSelected) {
														Spacer(modifier = Modifier.width(6.dp))
														Icon(
															painter = painterResource(R.drawable.ic_check),
															contentDescription = null,
															tint = MaterialTheme.colorScheme.primary,
															modifier = Modifier.size(18.dp),
														)
													}
												}
												Spacer(modifier = Modifier.height(4.dp))
												Text(
													text = if (src == null) {
														stringResource(R.string.handle_remaining_manually_summary)
													} else {
														stringResource(R.string.source_match_rate_summary, item.matched, item.total)
													},
													style = MaterialTheme.typography.bodySmall,
													color = MaterialTheme.colorScheme.onSurfaceVariant,
												)
												if (src != null) {
													Spacer(modifier = Modifier.height(8.dp))
													LinearProgressIndicator(
														progress = { (item.matchPercent / 100f).coerceIn(0f, 1f) },
														modifier = Modifier.fillMaxWidth(),
													)
												}
											}
										}
									}

									is EmptyState -> {
										Column(
											modifier = Modifier
												.fillMaxWidth()
												.padding(24.dp),
											horizontalAlignment = Alignment.CenterHorizontally,
										) {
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
											Spacer(modifier = Modifier.height(14.dp))
											Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
												FilledTonalButton(
													onClick = { searchOpen = true },
													shape = RoundedCornerShape(50),
												) {
													Text(stringResource(R.string.search))
												}
												OutlinedButton(
													onClick = { viewModel.skipCurrent() },
													shape = RoundedCornerShape(50),
												) {
													Text(stringResource(R.string.skip))
												}
											}
										}
									}

									is ButtonFooter -> {
										FilledTonalButton(
											onClick = {
												if (isComparingSources) viewModel.skipRemaining() else viewModel.skipCurrent()
											},
											shape = RoundedCornerShape(50),
											modifier = Modifier.fillMaxWidth(),
										) {
											Text(stringResource(item.textResId))
										}
									}

									is LoadingState, is LoadingFooter -> {
										Box(
											modifier = Modifier
												.fillMaxWidth()
												.padding(vertical = 20.dp),
											contentAlignment = Alignment.Center,
										) {
											CircularProgressIndicator()
										}
									}
								}
							}
						}
					}
				}
			}
		}
	}
}
