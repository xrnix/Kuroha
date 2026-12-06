package app.kuroha.sourcescore.ui

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import app.kuroha.R
import app.kuroha.core.nav.router
import app.kuroha.settings.compose.KurohaTheme
import app.kuroha.sourcescore.data.CommunityApi
import app.kuroha.sourcescore.data.CommunitySettings
import app.kuroha.sourcescore.data.IdentityResponse
import app.kuroha.sourcescore.data.nicknameRejection
import javax.inject.Inject

@AndroidEntryPoint
class CommunityOnboardingDialog : DialogFragment() {

	@Inject
	lateinit var settings: CommunitySettings

	@Inject
	lateinit var syncScheduler: SourceScoreSyncWorker.Scheduler

	@Inject
	lateinit var api: CommunityApi

	private var restored: IdentityResponse? = null

	private val isNameOnly: Boolean
		get() = arguments?.getBoolean(ARG_NAME_ONLY) == true

	override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
		val composeView = ComposeView(requireContext()).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent {
				KurohaTheme {
					OnboardingContent()
				}
			}
		}
		val dialog = MaterialAlertDialogBuilder(requireContext())
			.setView(composeView)
			.setCancelable(false)
			.create()
		dialog.setCanceledOnTouchOutside(false)
		isCancelable = false
		if (isNameOnly) tryRestore()
		return dialog
	}

	@Composable
	private fun OnboardingContent() {
		val scope = rememberCoroutineScope()
		var step by remember { mutableIntStateOf(if (isNameOnly) STEP_NICKNAME else STEP_INTRO) }
		var nickname by remember { mutableStateOf("") }
		var nicknameError by remember { mutableStateOf<String?>(null) }
		var isBusy by remember { mutableStateOf(false) }
		var showRecoverDialog by remember { mutableStateOf(false) }

		if (showRecoverDialog) {
			RecoverKeyDialog(
				onDismiss = { showRecoverDialog = false },
				onRestored = { identity ->
					showRecoverDialog = false
					restored = identity
					settings.isEnabled = true
					settings.hasSeenOnboarding = true
					Toast.makeText(
						requireContext(),
						getString(R.string.community_recover_done, identity.displayName),
						Toast.LENGTH_LONG,
					).show()
					syncScheduler.schedule()
					step = STEP_TELEMETRY
				},
			)
		}

		val heroIcon = when (step) {
			STEP_INTRO -> R.drawable.ic_info_outline
			STEP_TELEMETRY -> R.drawable.ic_chart
			STEP_NICKNAME -> R.drawable.ic_user
			else -> R.drawable.ic_heart
		}
		val titleRes = when (step) {
			STEP_INTRO -> R.string.community_intro_title
			STEP_TELEMETRY -> R.string.community_telemetry_title
			STEP_NICKNAME -> R.string.community_nickname_title
			else -> R.string.community_sponsor_title
		}
		val positiveRes = when (step) {
			STEP_INTRO -> R.string.community_intro_optin
			STEP_TELEMETRY -> R.string.community_telemetry_yes
			STEP_NICKNAME -> R.string.community_nickname_continue
			else -> R.string.community_sponsor_open
		}
		val negativeRes = when (step) {
			STEP_INTRO -> R.string.community_intro_skip
			STEP_TELEMETRY -> R.string.community_telemetry_no
			STEP_NICKNAME -> R.string.community_nickname_back
			else -> R.string.community_sponsor_dismiss
		}

		Column(
			modifier = Modifier
				.fillMaxWidth()
				.verticalScroll(rememberScrollState())
				.padding(24.dp)
				.animateContentSize(),
			horizontalAlignment = Alignment.CenterHorizontally,
		) {
			Surface(
				shape = CircleShape,
				color = MaterialTheme.colorScheme.primaryContainer,
				modifier = Modifier.size(56.dp),
			) {
				Box(contentAlignment = Alignment.Center) {
					Icon(
						painter = painterResource(heroIcon),
						contentDescription = null,
						tint = MaterialTheme.colorScheme.onPrimaryContainer,
						modifier = Modifier.size(28.dp),
					)
				}
			}

			Spacer(modifier = Modifier.height(14.dp))

			Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
				for (i in 0..3) {
					val active = i == step
					Box(
						modifier = Modifier
							.height(6.dp)
							.width(if (active) 20.dp else 6.dp)
							.clip(CircleShape)
							.background(
								if (active) MaterialTheme.colorScheme.primary
								else MaterialTheme.colorScheme.outlineVariant,
							),
					)
				}
			}

			Spacer(modifier = Modifier.height(14.dp))

			Text(
				text = stringResource(titleRes),
				style = MaterialTheme.typography.headlineSmall,
				fontWeight = FontWeight.SemiBold,
				textAlign = TextAlign.Center,
			)

			Spacer(modifier = Modifier.height(12.dp))

			when (step) {
				STEP_INTRO -> {
					Text(
						text = stringResource(R.string.community_intro_body),
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
					Spacer(modifier = Modifier.height(8.dp))
					Text(
						text = stringResource(R.string.community_age_notice),
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
					Spacer(modifier = Modifier.height(10.dp))
					Row(
						horizontalArrangement = Arrangement.spacedBy(16.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						val base = settings.serverUrl
						Text(
							text = stringResource(R.string.community_terms),
							style = MaterialTheme.typography.labelMedium,
							color = MaterialTheme.colorScheme.primary,
							textDecoration = TextDecoration.Underline,
							modifier = Modifier.clickable {
								router.openExternalBrowser("$base/terms", getString(R.string.community_terms))
							},
						)
						Text(
							text = stringResource(R.string.community_privacy),
							style = MaterialTheme.typography.labelMedium,
							color = MaterialTheme.colorScheme.primary,
							textDecoration = TextDecoration.Underline,
							modifier = Modifier.clickable {
								router.openExternalBrowser("$base/privacy", getString(R.string.community_privacy))
							},
						)
					}
				}

				STEP_TELEMETRY -> {
					Text(
						text = stringResource(R.string.community_telemetry_body),
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
				}

				STEP_NICKNAME -> {
					Text(
						text = stringResource(R.string.community_nickname_body),
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
					Spacer(modifier = Modifier.height(12.dp))
					OutlinedTextField(
						value = nickname,
						onValueChange = {
							nickname = it
							nicknameError = null
						},
						label = { Text(stringResource(R.string.community_nickname)) },
						singleLine = true,
						isError = nicknameError != null,
						supportingText = nicknameError?.let { { Text(it) } },
						shape = RoundedCornerShape(14.dp),
						modifier = Modifier.fillMaxWidth(),
					)
					val trimmed = nickname.trim()
					if (trimmed.isNotEmpty()) {
						Spacer(modifier = Modifier.height(4.dp))
						Text(
							text = stringResource(R.string.community_nickname_preview, "$trimmed#••••"),
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.primary,
						)
					}
				}

				STEP_SPONSOR -> {
					Text(
						text = stringResource(R.string.community_sponsor_body),
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
					Spacer(modifier = Modifier.height(8.dp))
					Text(
						text = stringResource(R.string.community_sponsor_perk),
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
					Spacer(modifier = Modifier.height(4.dp))
					Text(
						text = stringResource(R.string.community_sponsor_reports),
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
				}
			}

			Spacer(modifier = Modifier.height(20.dp))

			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.End,
				verticalAlignment = Alignment.CenterVertically,
			) {
				if (step == STEP_INTRO) {
					TextButton(onClick = { showRecoverDialog = true }) {
						Text(text = stringResource(R.string.community_recover))
					}
					Spacer(modifier = Modifier.weight(1f))
				}
				TextButton(
					enabled = !isBusy,
					onClick = {
						when (step) {
							STEP_INTRO -> {
								settings.isEnabled = false
								settings.isTelemetryEnabled = false
								finishOnboarding()
							}
							STEP_TELEMETRY -> {
								settings.isTelemetryEnabled = false
								step = nextAfterTelemetry()
							}
							STEP_NICKNAME -> step = STEP_INTRO
							STEP_SPONSOR -> finishOnboarding()
						}
					},
				) {
					Text(text = stringResource(negativeRes))
				}
				Spacer(modifier = Modifier.width(6.dp))
				Button(
					enabled = !isBusy,
					shape = RoundedCornerShape(50),
					onClick = {
						when (step) {
							STEP_INTRO -> {
								settings.isEnabled = true
								tryRestore()
								settings.hasSeenOnboarding = true
								step = STEP_TELEMETRY
							}
							STEP_TELEMETRY -> {
								settings.isTelemetryEnabled = true
								step = nextAfterTelemetry()
							}
							STEP_NICKNAME -> {
								val value = nickname.trim()
								val err = when {
									value.isEmpty() -> getString(R.string.community_nickname_required)
									value.length < NICKNAME_MIN -> getString(R.string.community_nickname_too_short)
									value.any { !it.isLetterOrDigit() && !it.isWhitespace() && it != '_' && it != '-' } ->
										getString(R.string.community_nickname_invalid)
									else -> null
								}
								if (err != null) {
									nicknameError = err
									return@Button
								}
								isBusy = true
								scope.launch {
									val result = runCatchingCancellable { api.setNickname(value) }
									isBusy = false
									result.exceptionOrNull()?.let(::nicknameRejection)?.let { rejection ->
										nicknameError = nicknameRejectionMessage(requireContext(), rejection)
										return@launch
									}
									settings.nickname = value
									if (result.isSuccess) settings.syncedNickname = value
									if (isNameOnly) finishOnboarding() else step = STEP_SPONSOR
								}
							}
							STEP_SPONSOR -> {
								router.openExternalBrowser(SPONSOR_URL, getString(R.string.community_sponsor))
								finishOnboarding()
							}
						}
					},
				) {
					Text(text = stringResource(positiveRes))
				}
			}
		}
	}

	@Composable
	private fun RecoverKeyDialog(
		onDismiss: () -> Unit,
		onRestored: (IdentityResponse) -> Unit,
	) {
		val scope = rememberCoroutineScope()
		var keyText by remember { mutableStateOf("") }
		var error by remember { mutableStateOf<String?>(null) }
		var busy by remember { mutableStateOf(false) }

		AlertDialog(
			onDismissRequest = onDismiss,
			title = { Text(stringResource(R.string.community_recover_title)) },
			text = {
				Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
					Text(
						text = stringResource(R.string.community_recover_body),
						style = MaterialTheme.typography.bodyMedium,
					)
					OutlinedTextField(
						value = keyText,
						onValueChange = {
							keyText = it
							error = null
						},
						label = { Text(stringResource(R.string.community_recover_hint)) },
						singleLine = true,
						isError = error != null,
						supportingText = error?.let { { Text(it) } },
						shape = RoundedCornerShape(14.dp),
						modifier = Modifier.fillMaxWidth(),
					)
				}
			},
			confirmButton = {
				Button(
					enabled = !busy,
					shape = RoundedCornerShape(50),
					onClick = {
						val key = keyText.trim()
						if (!settings.isPlausibleSecret(key)) {
							error = getString(R.string.community_recover_malformed)
							return@Button
						}
						busy = true
						scope.launch {
							when (val outcome = adopt(key)) {
								is Recovery.Restored -> onRestored(outcome.identity)
								Recovery.Unknown -> error = getString(R.string.community_recover_unknown)
								Recovery.Unreachable -> error = getString(R.string.community_recover_failed)
							}
							busy = false
						}
					},
				) {
					Text(stringResource(R.string.community_recover_action))
				}
			},
			dismissButton = {
				TextButton(onClick = onDismiss) {
					Text(stringResource(android.R.string.cancel))
				}
			},
		)
	}

	private sealed interface Recovery {
		data class Restored(val identity: IdentityResponse) : Recovery
		data object Unknown : Recovery
		data object Unreachable : Recovery
	}

	private suspend fun adopt(key: String): Recovery {
		val previous = settings.peekSecret()
		if (!settings.adoptSecret(key)) return Recovery.Unknown
		val result = runCatchingCancellable { api.helloWithStatus() }.getOrNull()
		if (result == null) {
			settings.revertSecret(previous)
			return Recovery.Unreachable
		}
		if (result.created) {
			settings.revertSecret(previous)
			return Recovery.Unknown
		}
		settings.isRegistered = true
		settings.nickname = result.identity.nickname
		settings.syncedNickname = result.identity.nickname
		settings.replyCursor = null
		settings.lastProbeUploadDay = Long.MIN_VALUE
		return Recovery.Restored(result.identity)
	}

	private fun tryRestore() {
		if (settings.peekSecret() == null) return
		lifecycleScope.launch {
			val result = runCatchingCancellable { api.helloWithStatus() }.getOrNull() ?: return@launch
			settings.isRegistered = true
			val identity = result.identity
			if (result.created || identity.nickname.isNullOrEmpty()) return@launch
			restored = identity
			settings.nickname = identity.nickname
			settings.syncedNickname = identity.nickname
			if (isNameOnly) {
				finishOnboarding()
			}
			Toast.makeText(
				requireContext(),
				getString(R.string.community_recover_done, identity.displayName),
				Toast.LENGTH_LONG,
			).show()
		}
	}

	private fun nextAfterTelemetry(): Int =
		if (restored?.nickname.isNullOrEmpty()) STEP_NICKNAME else STEP_SPONSOR

	private fun finishOnboarding() {
		settings.hasSeenOnboarding = true
		syncScheduler.schedule()
		dismissAllowingStateLoss()
	}

	companion object {
		private const val TAG = "community_onboarding"
		private const val ARG_NAME_ONLY = "name_only"
		private const val STEP_INTRO = 0
		private const val STEP_TELEMETRY = 1
		private const val STEP_NICKNAME = 2
		private const val STEP_SPONSOR = 3
		private const val NICKNAME_MIN = 2
		const val SPONSOR_URL = "https://github.com/xrnix/Kuroha"

		fun showIfNeeded(context: Context, settings: CommunitySettings, fm: FragmentManager) {
			if (fm.findFragmentByTag(TAG) != null) return
			if (settings.isEnabled && settings.nickname.isNullOrEmpty()) {
				showNicknameStep(fm)
				return
			}
			if (!isNeeded(settings)) return
			CommunityOnboardingDialog().show(fm, TAG)
		}

		fun isNeeded(settings: CommunitySettings): Boolean {
			if (settings.isEnabled && settings.nickname.isNullOrEmpty()) return true
			return !settings.hasSeenOnboarding && !settings.isEnabled
		}

		fun showNicknameStep(fm: FragmentManager) {
			if (fm.findFragmentByTag(TAG) != null) return
			CommunityOnboardingDialog().apply {
				arguments = Bundle(1).apply { putBoolean(ARG_NAME_ONLY, true) }
			}.show(fm, TAG)
		}

		fun show(fm: FragmentManager) {
			if (fm.findFragmentByTag(TAG) == null) CommunityOnboardingDialog().show(fm, TAG)
		}
	}
}
