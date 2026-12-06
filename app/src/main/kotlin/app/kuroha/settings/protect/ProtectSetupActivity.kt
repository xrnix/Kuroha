package app.kuroha.settings.protect

import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.util.ext.observeEvent

private const val MIN_PASSWORD_LENGTH = 4

@AndroidEntryPoint
class ProtectSetupActivity : BaseComposeActivity() {

	private val viewModel by viewModels<ProtectSetupViewModel>()
	private var password by mutableStateOf("")
	private var mismatchError by mutableStateOf<String?>(null)

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
		viewModel.onPasswordSet.observeEvent(this) {
			finishAfterTransition()
		}
		viewModel.onPasswordMismatch.observeEvent(this) {
			mismatchError = getString(R.string.passwords_mismatch)
		}
		viewModel.onClearText.observeEvent(this) {
			password = ""
		}
		setComposeContent {
			ProtectSetupScreen()
		}
	}

	@OptIn(ExperimentalMaterial3Api::class)
	@Composable
	private fun ProtectSetupScreen() {
		val isSecondStep by viewModel.isSecondStep.collectAsState()
		var biometricEnabled by remember { mutableStateOf(viewModel.isBiometricEnabled) }
		val isBiometricAvailable = remember {
			packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
		}
		val isEnoughLength = password.length >= MIN_PASSWORD_LENGTH

		Scaffold(
			topBar = {
				TopAppBar(
					title = { Text(stringResource(R.string.protect_application)) },
					navigationIcon = {
						IconButton(onClick = { finish() }) {
							Icon(
								painter = painterResource(R.drawable.ic_close),
								contentDescription = stringResource(R.string.close),
							)
						}
					},
				)
			},
			bottomBar = {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.navigationBarsPadding()
						.imePadding()
						.padding(horizontal = 16.dp, vertical = 12.dp),
					horizontalArrangement = Arrangement.spacedBy(12.dp),
				) {
					if (!isSecondStep) {
						OutlinedButton(
							onClick = { finish() },
							shape = RoundedCornerShape(50),
							modifier = Modifier.weight(1f),
						) {
							Text(stringResource(android.R.string.cancel))
						}
					}
					Button(
						onClick = { viewModel.onNextClick(password) },
						enabled = isEnoughLength,
						shape = RoundedCornerShape(50),
						modifier = Modifier.weight(1f),
					) {
						Text(stringResource(if (isSecondStep) R.string.confirm else R.string.next))
					}
				}
			},
		) { padding ->
			Column(
				modifier = Modifier
					.fillMaxSize()
					.padding(padding)
					.padding(horizontal = 16.dp, vertical = 16.dp),
			) {
				OutlinedTextField(
					value = password,
					onValueChange = {
						password = it
						mismatchError = null
					},
					label = { Text(stringResource(R.string.password)) },
					supportingText = {
						val helper = mismatchError ?: if (isSecondStep) {
							stringResource(R.string.repeat_password)
						} else if (!isEnoughLength) {
							stringResource(R.string.password_length_hint)
						} else {
							null
						}
						if (helper != null) {
							Text(helper)
						}
					},
					isError = mismatchError != null,
					singleLine = true,
					shape = RoundedCornerShape(20.dp),
					visualTransformation = PasswordVisualTransformation(),
					keyboardOptions = KeyboardOptions(
						keyboardType = KeyboardType.Password,
						imeAction = ImeAction.Done,
					),
					keyboardActions = KeyboardActions(
						onDone = {
							if (isEnoughLength) viewModel.onNextClick(password)
						},
					),
					modifier = Modifier.fillMaxWidth(),
				)
				if (isSecondStep && isBiometricAvailable) {
					Spacer(Modifier.height(16.dp))
					Row(
						modifier = Modifier.fillMaxWidth(),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.SpaceBetween,
					) {
						Text(
							text = stringResource(R.string.use_fingerprint),
							style = MaterialTheme.typography.bodyLarge,
							modifier = Modifier.weight(1f),
						)
						Switch(
							checked = biometricEnabled,
							onCheckedChange = {
								biometricEnabled = it
								viewModel.setBiometricEnabled(it)
							},
						)
					}
				}
			}
		}
	}
}
