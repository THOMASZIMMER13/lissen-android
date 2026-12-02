package org.grakovne.lissen.ui.screens.login

import android.widget.Toast
import android.widget.Toast.LENGTH_SHORT
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import org.grakovne.lissen.R
import org.grakovne.lissen.channel.common.AuthMethod
import org.grakovne.lissen.channel.common.makeText
import org.grakovne.lissen.common.isCleartextRemoteUrl
import org.grakovne.lissen.ui.adaptive.isWideLayout
import org.grakovne.lissen.ui.extensions.withMinimumTime
import org.grakovne.lissen.ui.navigation.AppNavigationService
import org.grakovne.lissen.ui.screens.common.hasLocalNetworkPermission
import org.grakovne.lissen.ui.screens.common.localNetworkPermission
import org.grakovne.lissen.viewmodel.LoginViewModel
import org.grakovne.lissen.viewmodel.LoginViewModel.LoginState
import timber.log.Timber

@OptIn(FlowPreview::class)
@Composable
fun LoginScreen(
  navController: AppNavigationService,
  viewModel: LoginViewModel = hiltViewModel(),
) {
  val loginState by viewModel.loginState.collectAsStateWithLifecycle()

  val host by viewModel.host.collectAsStateWithLifecycle()
  val username by viewModel.username.collectAsStateWithLifecycle()
  val password by viewModel.password.collectAsStateWithLifecycle()

  val authMethods by viewModel.authMethods.collectAsStateWithLifecycle()
  val customOAuthLoginButton by viewModel.customOAuthLoginButtonText.collectAsStateWithLifecycle()

  var showPassword by remember { mutableStateOf(false) }

  val context = LocalContext.current

  val pendingAction = remember { mutableStateOf<(() -> Unit)?>(null) }

  val permissionRequestLauncher =
    rememberLauncherForActivityResult(
      ActivityResultContracts.RequestPermission(),
    ) {
      pendingAction.value?.invoke()
      pendingAction.value = null
    }

  fun withNetworkPermission(action: () -> Unit) {
    when (hasLocalNetworkPermission(context)) {
      true -> {
        action()
      }

      false -> {
        pendingAction.value = action
        permissionRequestLauncher.launch(localNetworkPermission())
      }
    }
  }

  LaunchedEffect(loginState) {
    if (loginState is LoginState.Loading) {
      return@LaunchedEffect
    }

    withMinimumTime(300) {
      Timber.d("Tried to log in with result $loginState and possible error is $loginState")
    }

    when (loginState) {
      is LoginState.Success -> {
        navController.showHomeAsRoot()
      }

      is LoginState.Error -> {
        val message = (loginState as LoginState.Error).message

        message.let { Toast.makeText(context, it.makeText(context), LENGTH_SHORT).show() }
      }

      else -> {}
    }
    viewModel.readyToLogin()
  }

  LaunchedEffect(Unit) {
    snapshotFlow { host }
      .debounce(150)
      .collect { viewModel.updateAuthData() }
  }
  Scaffold(
    modifier =
      Modifier
        .testTag("loginScreen")
        .systemBarsPadding()
        .fillMaxSize(),
    content = { innerPadding ->
      Box(
        modifier =
          Modifier
            .padding(innerPadding)
            .fillMaxSize(),
      ) {
        Column(
          modifier =
            Modifier
              .fillMaxSize()
              .verticalScroll(rememberScrollState())
              .imePadding(),
          verticalArrangement = Arrangement.Center,
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Column(
            modifier =
              when (isWideLayout()) {
                true -> Modifier.width(520.dp)
                false -> Modifier.fillMaxWidth(0.8f)
              },
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text(
              text = stringResource(R.string.login_screen_title),
              style =
                TextStyle(
                  fontSize = 24.sp,
                  fontWeight = FontWeight.SemiBold,
                  letterSpacing = 1.5.sp,
                  textAlign = TextAlign.Center,
                ),
              // the screen's heading, so TalkBack users can jump to it and know where they are
              modifier = Modifier.padding(vertical = 32.dp).semantics { heading() },
            )

            OutlinedTextField(
              value = host,
              onValueChange = { viewModel.setHost(it.trim()) },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
              label = { Text(stringResource(R.string.hint_server_url_input)) },
              // A warning, not a block: http:// to a server on the internet sends the password
              // and the listening unencrypted. Shown under the field, read with it by TalkBack
              // and announced politely when it appears.
              supportingText =
                if (isCleartextRemoteUrl(host)) {
                  {
                    Text(
                      text = stringResource(R.string.login_cleartext_warning),
                      color = colorScheme.error,
                      modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                  }
                } else {
                  null
                },
              shape = RoundedCornerShape(16.dp),
              singleLine = true,
              modifier =
                Modifier
                  .fillMaxWidth()
                  .padding(vertical = 4.dp)
                  .testTag("hostInput"),
            )

            OutlinedTextField(
              value = username,
              onValueChange = { viewModel.setUsername(it.trim()) },
              label = { Text(stringResource(R.string.login_screen_login_input)) },
              shape = RoundedCornerShape(16.dp),
              singleLine = true,
              modifier =
                Modifier
                  .fillMaxWidth()
                  .padding(vertical = 12.dp)
                  .testTag("usernameInput"),
            )

            OutlinedTextField(
              value = password,
              visualTransformation = if (!showPassword) PasswordVisualTransformation() else VisualTransformation.None,
              onValueChange = { viewModel.setPassword(it) },
              trailingIcon = {
                IconButton(
                  onClick = { showPassword = !showPassword },
                ) {
                  Icon(
                    imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription =
                      if (showPassword) {
                        stringResource(R.string.login_screen_hide_password_hint)
                      } else {
                        stringResource(R.string.login_screen_show_password_hint)
                      },
                  )
                }
              },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
              label = { Text(stringResource(R.string.login_screen_password_input)) },
              shape = RoundedCornerShape(16.dp),
              singleLine = true,
              modifier =
                Modifier
                  .fillMaxWidth()
                  .padding(vertical = 4.dp)
                  .testTag("passwordInput"),
            )

            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .padding(top = 32.dp),
            ) {
              Button(
                onClick = { withNetworkPermission { viewModel.login() } },
                // no second submission while a login is in flight
                enabled = loginState !is LoginState.Loading,
                modifier =
                  Modifier
                    .weight(1f)
                    .testTag("loginButton"),
                shape =
                  RoundedCornerShape(
                    topStart = 16.dp,
                    bottomStart = 16.dp,
                    topEnd = 0.dp,
                    bottomEnd = 0.dp,
                  ),
              ) {
                Spacer(modifier = Modifier.width(28.dp))
                Box(
                  modifier = Modifier.fillMaxWidth(),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = stringResource(R.string.login_screen_connect_button_text),
                    fontSize = 16.sp,
                  )
                }
              }

              Spacer(modifier = Modifier.width(1.dp))

              Button(
                onClick = {
                  navController.showSettings()
                },
                modifier =
                  Modifier
                    .width(56.dp)
                    .testTag("loginSettingsButton"),
                shape =
                  RoundedCornerShape(
                    topStart = 0.dp,
                    bottomStart = 0.dp,
                    topEnd = 16.dp,
                    bottomEnd = 16.dp,
                  ),
                contentPadding = PaddingValues(0.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.Settings,
                  contentDescription = stringResource(R.string.a11y_settings),
                  modifier = Modifier.size(24.dp),
                )
              }
            }

            val loading = loginState is LoginState.Loading
            val isEnabled = authMethods.contains(AuthMethod.O_AUTH)

            // Only composed when the server offers OpenID: a disabled button with an invisible
            // label used to be a nameless "Button, disabled" stop for TalkBack.
            if (isEnabled) {
              TextButton(
                onClick = { withNetworkPermission { viewModel.startOAuth() } },
                enabled = loading.not(),
                colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurface),
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
              ) {
                Text(
                  text = customOAuthLoginButton ?: stringResource(R.string.login_screen_open_id_button),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  style =
                    typography.bodyMedium.copy(
                      fontSize = 16.sp,
                      fontWeight = FontWeight.Medium,
                      letterSpacing = 0.6.sp,
                      color = colorScheme.primary,
                    ),
                  textAlign = TextAlign.Center,
                  modifier = Modifier.fillMaxWidth(),
                )
              }
            } else {
              // keeps the layout height of the button it replaces
              Spacer(modifier = Modifier.height(52.dp))
            }

            // The spinner is only composed while connecting, and hidden from TalkBack: the
            // status text below speaks for it. It used to be always present, only made
            // invisible, which left a permanent ghost stop.
            Box(
              modifier =
                Modifier
                  .padding(vertical = 20.dp)
                  .size(40.dp),
              contentAlignment = Alignment.Center,
            ) {
              if (loading) {
                CircularProgressIndicator(
                  color = colorScheme.primary,
                  strokeWidth = 4.dp,
                  modifier = Modifier.clearAndSetSemantics {},
                )
              }
            }

            // Always composed (empty when idle, so TalkBack skips it) so that the polite live
            // region reliably announces "Connecting…" as soon as a login starts.
            Text(
              text = if (loading) stringResource(R.string.login_in_progress) else "",
              style = typography.bodyMedium,
              color = colorScheme.onBackground,
              textAlign = TextAlign.Center,
              modifier =
                Modifier
                  .fillMaxWidth()
                  .semantics { liveRegion = LiveRegionMode.Polite },
            )
          }
        }

        if (!isWideLayout()) {
          Text(
            modifier =
              Modifier
                .align(Alignment.BottomCenter)
                .alpha(0.6f)
                .padding(bottom = 32.dp),
            text = stringResource(R.string.audiobookshelf_server_is_required),
            style =
              typography.bodySmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Normal,
                color = colorScheme.onBackground,
                letterSpacing = 0.6.sp,
                lineHeight = 32.sp,
              ),
            textAlign = TextAlign.Center,
          )
        }
      }
    },
  )
}
