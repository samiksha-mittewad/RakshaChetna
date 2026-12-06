package com.rakshachetna.app.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.rakshachetna.app.domain.model.validEmail
import com.rakshachetna.app.domain.model.validName
import com.rakshachetna.app.domain.model.validNewPassword
import com.rakshachetna.app.ui.AccountState
import com.rakshachetna.app.ui.AccountViewModel
import com.rakshachetna.app.ui.components.PageHeading
import com.rakshachetna.app.ui.components.SafetyPage
import com.rakshachetna.app.ui.components.SupportingText

internal enum class AuthForm(val title: String) {
    Login("Sign in"), Register("Create account"), Reset("Reset password"), Recover("Choose new password")
}

@Composable
internal fun AuthScreen(
    form: AuthForm,
    state: AccountState,
    model: AccountViewModel,
    onChange: (AuthForm) -> Unit,
    onBack: () -> Unit,
    onEmergency: () -> Unit
) {
    var name by remember(form) { mutableStateOf("") }
    var email by remember(form) { mutableStateOf("") }
    var password by remember(form) { mutableStateOf("") }
    val signedIn = state.owner != null && !state.recovery
    SafetyPage {
        if (form != AuthForm.Recover) BackButton(onBack)
        PageHeading(if (signedIn) "Account" else form.title)
        TextButton(onClick = onEmergency) { Text("Emergency options") }
        if (state.busy || state.restoring) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.message?.let { SupportingText(it) }
        when {
            !state.configured -> SupportingText("Account services are unavailable in this build.")
            signedIn || (state.refreshFailed && !state.recovery) -> Button(onClick = model::logout, enabled = !state.busy) { Text("Sign out") }
            else -> {
                if (form == AuthForm.Register) {
                    OutlinedTextField(name, { name = it }, label = { Text("Full name") }, singleLine = true)
                }
                if (form != AuthForm.Recover) {
                    OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                }
                if (form != AuthForm.Reset) {
                    OutlinedTextField(password, { password = it }, label = { Text("Password") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation())
                }
                if (form == AuthForm.Register || form == AuthForm.Recover) {
                    SupportingText("Use at least 8 characters and at most 72 UTF-8 bytes.")
                }
                val valid = when (form) {
                    AuthForm.Login -> validEmail(email) && password.isNotBlank()
                    AuthForm.Register -> validName(name) && validEmail(email) && validNewPassword(password)
                    AuthForm.Reset -> validEmail(email)
                    AuthForm.Recover -> state.owner != null && validNewPassword(password)
                }
                Button(enabled = valid && !state.busy && !state.restoring, onClick = {
                    when (form) {
                        AuthForm.Login -> model.login(email, password)
                        AuthForm.Register -> model.register(name, email, password)
                        AuthForm.Reset -> model.reset(email)
                        AuthForm.Recover -> model.updatePassword(password)
                    }
                    password = ""
                }) { Text(if (form == AuthForm.Reset) "Send reset link" else form.title) }
                if (form == AuthForm.Recover) {
                    TextButton(onClick = model::logout, enabled = !state.busy) { Text("Cancel recovery") }
                } else {
                    if (form != AuthForm.Login) TextButton(onClick = { onChange(AuthForm.Login) }) { Text("Sign in") }
                    if (form != AuthForm.Register) TextButton(onClick = { onChange(AuthForm.Register) }) { Text("Create account") }
                    if (form != AuthForm.Reset) TextButton(onClick = { onChange(AuthForm.Reset) }) { Text("Forgot password?") }
                }
            }
        }
    }
}
