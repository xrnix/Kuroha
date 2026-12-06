package app.kuroha.sourcescore.ui

import android.os.Bundle
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import app.kuroha.R
import app.kuroha.core.nav.router
import app.kuroha.settings.compose.KurohaTheme
import app.kuroha.core.ui.sheet.BaseAdaptiveSheet
import app.kuroha.databinding.SheetListModeBinding
import app.kuroha.sourcescore.data.ApiErrorDto
import app.kuroha.sourcescore.data.CommentDto
import java.time.Instant
import java.time.format.DateTimeParseException
import javax.inject.Inject

@AndroidEntryPoint
class CommunityCommentsSheet : BaseAdaptiveSheet<SheetListModeBinding>() {

	@Inject
	lateinit var nameGate: CommunityNameGate

	private val viewModel by viewModels<CommunityCommentsViewModel>()

	private val commentsState = mutableStateOf<List<CommentDto>>(emptyList())
	private val totalState = mutableIntStateOf(0)
	private val isLoadingState = mutableStateOf(false)
	private val isSendingState = mutableStateOf(false)
	private val minLengthState = mutableIntStateOf(MIN_LENGTH)
	private val composeState = mutableStateOf(ComposeTarget())
	private val loadFailedState = mutableStateOf(false)
	private val draftTextState = mutableStateOf("")
	private val spoilerState = mutableStateOf(false)
	private val focusCommentIdState = mutableStateOf<String?>(null)

	override fun onApplyWindowInsets(v: android.view.View, insets: androidx.core.view.WindowInsetsCompat): androidx.core.view.WindowInsetsCompat = insets

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?) =
		SheetListModeBinding.inflate(inflater, container, false)

	override fun onViewBindingCreated(binding: SheetListModeBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		val workId = requireArguments().getString(ARG_WORK_ID) ?: return
		val chapterId = requireArguments().getLong(ARG_CHAPTER_ID, 0L).takeIf { it != 0L }
		if (savedInstanceState == null) {
			focusCommentIdState.value = requireArguments().getString(ARG_FOCUS_COMMENT_ID)
		}

		setExpanded(isExpanded = true, isLocked = false)

		viewModel.comments.observe(viewLifecycleOwner) { commentsState.value = it }
		viewModel.total.observe(viewLifecycleOwner) { totalState.intValue = it }
		viewModel.isLoading.observe(viewLifecycleOwner) { isLoadingState.value = it }
		viewModel.isSending.observe(viewLifecycleOwner) { isSendingState.value = it }
		viewModel.rules.observe(viewLifecycleOwner) { minLengthState.intValue = it?.minLength ?: MIN_LENGTH }
		viewModel.loadFailed.observe(viewLifecycleOwner) { loadFailedState.value = it }
		viewModel.compose.observe(viewLifecycleOwner) { target ->
			composeState.value = target
			if (target.comment == null) {
				draftTextState.value = ""
				spoilerState.value = false
			}
		}
		viewModel.rejection.observe(viewLifecycleOwner) { it?.let(::showRejection) }

		viewModel.start(workId, chapterId)

		binding.composeView.setContent {
			KurohaTheme {
				CommunityCommentsContent(
					comments = commentsState.value,
					total = totalState.intValue,
					isLoading = isLoadingState.value,
					isSending = isSendingState.value,
					minLength = minLengthState.intValue,
					composeTarget = composeState.value,
					loadFailed = loadFailedState.value,
					draftText = draftTextState.value,
					isSpoiler = spoilerState.value,
					focusCommentId = focusCommentIdState.value,
					onFocusConsumed = { focusCommentIdState.value = null },
					onDraftChange = { draftTextState.value = it },
					onSpoilerToggle = { spoilerState.value = !spoilerState.value },
					onSortChange = { viewModel.setSort(it) },
					onVote = { c, v -> viewModel.vote(c, v) },
					onReply = { viewModel.replyTo(it) },
					onEdit = { c ->
						viewModel.editOwn(c)
						draftTextState.value = c.body
					},
					onDelete = ::confirmDelete,
					onCancelCompose = { viewModel.cancelCompose() },
					onSend = ::send,
				)
			}
		}
	}

	private fun confirmDelete(comment: CommentDto) {
		MaterialAlertDialogBuilder(requireContext())
			.setTitle(R.string.community_comment_delete)
			.setMessage(R.string.community_comment_delete_confirm)
			.setNegativeButton(android.R.string.cancel, null)
			.setPositiveButton(R.string.community_comment_delete) { _, _ -> viewModel.delete(comment) }
			.show()
	}

	private fun send() {
		val body = draftTextState.value.trim()
		if (body.isEmpty()) return
		lifecycleScope.launch {
			if (!nameGate.ensureNamed(parentFragmentManager)) return@launch
			if (viewModel.send(body, spoilerState.value)) {
				draftTextState.value = ""
				spoilerState.value = false
			}
		}
	}

	private fun showRejection(rejection: CommentRejection) {
		viewModel.consumeRejection()
		val error = rejection.error
		val message = when (error.error) {
			ApiErrorDto.FILTER_BLOCKED -> getString(R.string.community_comment_blocked, error.term.orEmpty())
			ApiErrorDto.TOO_SHORT -> getString(R.string.community_comment_too_short, error.min ?: MIN_LENGTH)
			ApiErrorDto.CHAIN_DEPTH_EXCEEDED -> getString(R.string.community_comment_chain_depth)
			ApiErrorDto.RATE_LIMITED -> {
				val minutes = error.retryAfterSeconds?.let { ((it + 59) / 60).toInt() }
				if (minutes != null && minutes > 0) {
					resources.getQuantityString(R.plurals.community_comment_rate_limited_in, minutes, minutes)
				} else {
					getString(R.string.community_comment_rate_limited)
				}
			}
			ApiErrorDto.BANNED -> getString(R.string.community_comment_banned)
			ApiErrorDto.UNAUTHORIZED -> getString(R.string.community_comments_unavailable)
			else -> getString(R.string.community_comment_failed)
		}

		val builder = MaterialAlertDialogBuilder(requireContext())
			.setTitle(R.string.community_comment_not_posted)
			.setMessage(message)
			.setPositiveButton(android.R.string.ok, null)

		val blockId = error.blockId
		if (error.error == ApiErrorDto.FILTER_BLOCKED && blockId != null) {
			builder.setNegativeButton(R.string.community_comment_filter_wrong) { _, _ ->
				viewModel.dispute(blockId)
				Toast.makeText(requireContext(), R.string.community_comment_filter_reported, Toast.LENGTH_SHORT).show()
			}
		}
		error.rulesUrl?.let { url ->
			builder.setNeutralButton(R.string.community_rules) { _, _ ->
				router.openExternalBrowser(url, getString(R.string.community_rules))
			}
		}
		builder.show()
	}

	companion object {
		private const val TAG = "CommunityCommentsSheet"
		private const val ARG_WORK_ID = "work_id"
		private const val ARG_CHAPTER_ID = "chapter_id"
		private const val ARG_FOCUS_COMMENT_ID = "focus_comment_id"
		private const val MIN_LENGTH = 10

		fun show(fm: FragmentManager, workId: String, chapterId: Long? = null, focusCommentId: String? = null) {
			(fm.findFragmentByTag(TAG) as? CommunityCommentsSheet)?.dismissAllowingStateLoss()
			CommunityCommentsSheet().apply {
				arguments = Bundle(3).apply {
					putString(ARG_WORK_ID, workId)
					chapterId?.let { putLong(ARG_CHAPTER_ID, it) }
					focusCommentId?.let { putString(ARG_FOCUS_COMMENT_ID, it) }
				}
			}.show(fm, TAG)
		}
	}
}

@Composable
private fun CommunityCommentsContent(
	comments: List<CommentDto>,
	total: Int,
	isLoading: Boolean,
	isSending: Boolean,
	minLength: Int,
	composeTarget: ComposeTarget,
	loadFailed: Boolean,
	draftText: String,
	isSpoiler: Boolean,
	focusCommentId: String?,
	onFocusConsumed: () -> Unit,
	onDraftChange: (String) -> Unit,
	onSpoilerToggle: () -> Unit,
	onSortChange: (String) -> Unit,
	onVote: (CommentDto, Int) -> Unit,
	onReply: (CommentDto) -> Unit,
	onEdit: (CommentDto) -> Unit,
	onDelete: (CommentDto) -> Unit,
	onCancelCompose: () -> Unit,
	onSend: () -> Unit,
) {
	var selectedSort by remember { mutableStateOf(CommunityCommentsViewModel.SORT_TOP) }
	val revealedSpoilers = remember { mutableStateListOf<String>() }
	val listState = rememberLazyListState()

	LaunchedEffect(comments, focusCommentId) {
		val focusId = focusCommentId ?: return@LaunchedEffect
		val idx = comments.indexOfFirst { it.id == focusId }
		if (idx >= 0) {
			onFocusConsumed()
			listState.scrollToItem(idx)
		}
	}

	val trimmed = draftText.trim()
	val charCount = if (trimmed.isEmpty()) 0 else trimmed.codePointCount(0, trimmed.length)
	val canSend = charCount >= minLength && !isSending

	Column(
		modifier = Modifier
			.fillMaxWidth()
			.imePadding()
			.navigationBarsPadding(),
	) {
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 20.dp, vertical = 12.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Column(modifier = Modifier.weight(1f)) {
				Text(
					text = stringResource(R.string.community_comments),
					style = MaterialTheme.typography.titleLarge,
				)
				Text(
					text = stringResource(R.string.community_comments_heading_count, total),
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
				)
			}
			Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				FilterChip(
					selected = selectedSort == CommunityCommentsViewModel.SORT_TOP,
					onClick = {
						selectedSort = CommunityCommentsViewModel.SORT_TOP
						onSortChange(CommunityCommentsViewModel.SORT_TOP)
					},
					label = { Text(stringResource(R.string.community_comments_sort_top)) },
				)
				FilterChip(
					selected = selectedSort == CommunityCommentsViewModel.SORT_NEW,
					onClick = {
						selectedSort = CommunityCommentsViewModel.SORT_NEW
						onSortChange(CommunityCommentsViewModel.SORT_NEW)
					},
					label = { Text(stringResource(R.string.community_comments_sort_new)) },
				)
			}
		}

		HorizontalDivider()

		Box(
			modifier = Modifier
				.fillMaxWidth()
				.heightIn(min = 240.dp, max = 460.dp),
		) {
			when {
				isLoading && comments.isEmpty() -> {
					CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
				}

				comments.isEmpty() -> {
					Text(
						text = stringResource(
							if (loadFailed) R.string.community_comments_unavailable
							else R.string.community_comments_empty,
						),
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
						textAlign = TextAlign.Center,
						modifier = Modifier
							.align(Alignment.Center)
							.padding(24.dp),
					)
				}

				else -> {
					LazyColumn(
						state = listState,
						contentPadding = PaddingValues(16.dp),
						verticalArrangement = Arrangement.spacedBy(10.dp),
						modifier = Modifier.fillMaxWidth(),
					) {
						items(comments, key = { it.id }) { comment ->
							val isReply = comment.depth > 0
							val isRevealed = comment.id in revealedSpoilers
							val showSpoilerMask = comment.isSpoiler && !isRevealed && !comment.deleted
							Surface(
								shape = RoundedCornerShape(16.dp),
								color = if (comment.isMine) {
									MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
								} else if (isReply) {
									MaterialTheme.colorScheme.surfaceContainer
								} else {
									MaterialTheme.colorScheme.surfaceContainerLow
								},
								modifier = Modifier
									.fillMaxWidth()
									.padding(start = (comment.depth.coerceAtMost(3) * 16).dp),
							) {
								Column(modifier = Modifier.padding(12.dp)) {
									Row(verticalAlignment = Alignment.CenterVertically) {
										Text(
											text = buildString {
												if (comment.isSupporter) append("★ ")
												append(comment.author)
											},
											style = MaterialTheme.typography.labelLarge,
											fontWeight = FontWeight.SemiBold,
											modifier = Modifier.weight(1f),
										)
										val relTime = remember(comment.createdAt) {
											try {
												val ms = Instant.parse(comment.createdAt).toEpochMilli()
												DateUtils.getRelativeTimeSpanString(ms).toString()
											} catch (_: DateTimeParseException) {
												""
											}
										}
										if (relTime.isNotEmpty()) {
											Text(
												text = relTime,
												style = MaterialTheme.typography.labelSmall,
												color = MaterialTheme.colorScheme.onSurfaceVariant,
											)
										}
									}

									Spacer(modifier = Modifier.height(6.dp))

									if (showSpoilerMask) {
										Surface(
											shape = RoundedCornerShape(10.dp),
											color = MaterialTheme.colorScheme.surfaceContainerHighest,
											modifier = Modifier
												.fillMaxWidth()
												.clickable { revealedSpoilers.add(comment.id) },
										) {
											Text(
												text = stringResource(R.string.community_comment_spoiler),
												style = MaterialTheme.typography.bodySmall,
												fontStyle = FontStyle.Italic,
												color = MaterialTheme.colorScheme.onSurfaceVariant,
												modifier = Modifier.padding(10.dp),
											)
										}
									} else {
										Text(
											text = comment.body,
											style = MaterialTheme.typography.bodyMedium,
										)
									}

									if (!comment.deleted) {
										Spacer(modifier = Modifier.height(6.dp))
										Row(
											verticalAlignment = Alignment.CenterVertically,
											horizontalArrangement = Arrangement.spacedBy(4.dp),
										) {
											TextButton(
												onClick = { onVote(comment, if (comment.myVote == 1) 0 else 1) },
												contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
											) {
												Text(
													text = "▲ ${comment.up}",
													color = if (comment.myVote == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
												)
											}
											TextButton(
												onClick = { onVote(comment, if (comment.myVote == -1) 0 else -1) },
												contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
											) {
												Text(
													text = "▼ ${comment.down}",
													color = if (comment.myVote == -1) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
												)
											}
											Spacer(modifier = Modifier.weight(1f))
											TextButton(
												onClick = { onReply(comment) },
												contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
											) {
												Text(text = stringResource(R.string.community_comment_reply))
											}
											if (comment.isMine) {
												IconButton(onClick = { onEdit(comment) }, modifier = Modifier.size(32.dp)) {
													Icon(
														painter = painterResource(R.drawable.ic_edit),
														contentDescription = stringResource(R.string.edit),
														modifier = Modifier.size(16.dp),
													)
												}
												IconButton(onClick = { onDelete(comment) }, modifier = Modifier.size(32.dp)) {
													Icon(
														painter = painterResource(R.drawable.ic_delete),
														contentDescription = stringResource(R.string.community_comment_delete),
														modifier = Modifier.size(16.dp),
													)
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

		HorizontalDivider()

		if (composeTarget.comment != null) {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 16.dp, vertical = 4.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Text(
					text = stringResource(
						if (composeTarget.isEditing) R.string.community_comment_editing
						else R.string.community_comment_replying_to,
						composeTarget.comment.author,
					),
					style = MaterialTheme.typography.labelMedium,
					color = MaterialTheme.colorScheme.primary,
					modifier = Modifier.weight(1f),
				)
				IconButton(onClick = onCancelCompose, modifier = Modifier.size(28.dp)) {
					Icon(
						painter = painterResource(R.drawable.ic_close),
						contentDescription = stringResource(android.R.string.cancel),
						modifier = Modifier.size(16.dp),
					)
				}
			}
		}

		Row(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 12.dp, vertical = 8.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			IconButton(onClick = onSpoilerToggle) {
				Icon(
					painter = painterResource(if (isSpoiler) R.drawable.ic_eye_off else R.drawable.ic_eye),
					contentDescription = stringResource(R.string.community_comment_spoiler),
					tint = if (isSpoiler) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
				)
			}
			OutlinedTextField(
				value = draftText,
				onValueChange = onDraftChange,
				placeholder = { Text(stringResource(R.string.community_comment_hint)) },
				supportingText = if (charCount in 1 until minLength) {
					{ Text(stringResource(R.string.community_comment_too_short, minLength)) }
				} else null,
				maxLines = 4,
				shape = RoundedCornerShape(20.dp),
				modifier = Modifier.weight(1f),
			)
			Spacer(modifier = Modifier.width(6.dp))
			Button(
				onClick = onSend,
				enabled = canSend,
				shape = RoundedCornerShape(50),
				contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
			) {
				Text(text = stringResource(R.string.community_comment_send))
			}
		}
	}
}
