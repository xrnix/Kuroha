package app.kuroha.scrobbling.kitsu.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.kuroha.R
import app.kuroha.core.ui.BaseComposeActivity
import org.koitharu.kotatsu.parsers.util.urlEncoded

class KitsuAuthActivity : BaseComposeActivity() {

	private val regexEmail = Regex("^[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,6}$", RegexOption.IGNORE_CASE)

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setComposeContent {
			KitsuAuthScreen()
		}
	}

	@OptIn(ExperimentalMaterial3Api::class)
	@Composable
	private fun KitsuAuthScreen() {
		var email by rememberSaveable { mutableStateOf("") }
		var password by rememberSaveable { mutableStateOf("") }
		val focusManager = LocalFocusManager.current
		val canSubmit = remember(email, password) {
			val e = email.trim()
			val p = password.trim()
			e.isNotEmpty() && p.length >= 3 && regexEmail.matches(e)
		}

		Scaffold(
			topBar = {
				TopAppBar(
					title = { Text(stringResource(R.string.kitsu)) },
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
					OutlinedButton(
						onClick = { finish() },
						shape = RoundedCornerShape(50),
						modifier = Modifier.weight(1f),
					) {
						Text(stringResource(android.R.string.cancel))
					}
					Button(
						onClick = { continueAuth(email.trim(), password.trim()) },
						enabled = canSubmit,
						shape = RoundedCornerShape(50),
						modifier = Modifier.weight(1f),
					) {
						Text(stringResource(R.string.sign_in))
					}
				}
			},
		) { padding ->
			Column(
				modifier = Modifier
					.fillMaxSize()
					.padding(padding)
					.padding(horizontal = 16.dp, vertical = 12.dp),
			) {
				OutlinedTextField(
					value = email,
					onValueChange = { email = it },
					label = { Text(stringResource(R.string.email)) },
					singleLine = true,
					shape = RoundedCornerShape(20.dp),
					keyboardOptions = KeyboardOptions(
						keyboardType = KeyboardType.Email,
						imeAction = ImeAction.Next,
					),
					keyboardActions = KeyboardActions(
						onNext = { focusManager.moveFocus(FocusDirection.Down) },
					),
					modifier = Modifier.fillMaxWidth(),
				)
				Spacer(Modifier.height(12.dp))
				OutlinedTextField(
					value = password,
					onValueChange = { password = it },
					label = { Text(stringResource(R.string.password)) },
					singleLine = true,
					shape = RoundedCornerShape(20.dp),
					visualTransformation = PasswordVisualTransformation(),
					keyboardOptions = KeyboardOptions(
						keyboardType = KeyboardType.Password,
						imeAction = ImeAction.Done,
					),
					keyboardActions = KeyboardActions(
						onDone = {
							if (canSubmit) continueAuth(email.trim(), password.trim())
						},
					),
					modifier = Modifier.fillMaxWidth(),
				)
			}
		}
	}

	@SuppressLint("UnsafeImplicitIntentLaunch")
	private fun continueAuth(email: String, password: String) {
		val url = "kotatsu://kitsu-auth?code=" + "$email;$password".urlEncoded()
		val intent = Intent(Intent.ACTION_VIEW, url.toUri())
		startActivity(intent)
		finishAfterTransition()
	}
}
