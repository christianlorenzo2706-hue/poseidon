package com.poseidon.browser.ui.screens

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.poseidon.browser.AppContainer
import com.poseidon.browser.R
import com.poseidon.browser.data.LockMethod
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope

fun biometricAvailable(activity: FragmentActivity): Boolean =
    BiometricManager.from(activity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

fun showBiometricPrompt(activity: FragmentActivity, title: String, onSuccess: () -> Unit, onError: (String) -> Unit = {}) {
    val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON && errorCode != BiometricPrompt.ERROR_USER_CANCELED) onError(errString.toString())
        }
    })
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle("Poséidon")
        .setNegativeButtonText("Utiliser le code")
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        .build()
    prompt.authenticate(info)
}

@Composable
fun LockScreen(container: AppContainer, activity: FragmentActivity) {
    val lock = container.lock
    val settings = container.browser.settings
    val isPin = settings.lockMethod == LockMethod.PIN
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var showPw by remember { mutableStateOf(false) }
    var lockout by remember { mutableLongStateOf(lock.lockoutRemaining()) }
    val bioAvailable = remember { settings.lockBiometric && biometricAvailable(activity) }

    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    fun attempt() {
        if (input.isEmpty() || checking) return
        if (lock.lockoutRemaining() > 0) { lockout = lock.lockoutRemaining(); return }
        val secret = input
        checking = true
        scope.launch {
            // Dérivation PBKDF2 hors du thread principal
            val ok = withContext(Dispatchers.Default) { lock.tryUnlock(secret) }
            checking = false
            if (!ok) {
                input = ""
                lockout = lock.lockoutRemaining()
                error = if (lockout > 0) null else "Code incorrect"
            }
        }
    }

    LaunchedEffect(Unit) {
        if (bioAvailable) showBiometricPrompt(activity, "Déverrouiller Poséidon", onSuccess = { lock.unlock() }, onError = { error = it })
    }
    LaunchedEffect(lockout) {
        while (lockout > 0) { delay(1000); lockout = lock.lockoutRemaining() }
    }

    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
            Image(painterResource(R.drawable.ic_trident), contentDescription = null, modifier = Modifier.size(88.dp))
            Spacer(Modifier.height(8.dp))
            Text("Poséidon est verrouillé", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(if (isPin) "Saisissez votre code PIN" else "Saisissez votre mot de passe", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(20.dp))
            if (lockout > 0) {
                Text("Trop d'essais. Réessayez dans ${(lockout + 999) / 1000} s", color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(12.dp))
            }
            if (isPin) {
                Text(if (input.isEmpty()) " " else "●".repeat(input.length), fontSize = 28.sp, letterSpacing = 6.sp)
                Spacer(Modifier.height(16.dp))
                PinPad(
                    enabled = lockout <= 0,
                    onDigit = { if (input.length < 12) { input += it; error = null } },
                    onDelete = { input = input.dropLast(1) },
                    onOk = { attempt() }
                )
            } else {
                OutlinedTextField(
                    value = input, onValueChange = { input = it; error = null },
                    singleLine = true, enabled = lockout <= 0,
                    label = { Text("Mot de passe") },
                    visualTransformation = if (showPw) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { attempt() }),
                    trailingIcon = {
                        IconButton(onClick = { showPw = !showPw }) {
                            Icon(if (showPw) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Afficher")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = { attempt() }, enabled = lockout <= 0, modifier = Modifier.fillMaxWidth()) { Text("Déverrouiller") }
            }
            error?.let { Spacer(Modifier.height(8.dp)); Text(it, color = MaterialTheme.colorScheme.error) }
            if (bioAvailable) {
                Spacer(Modifier.height(16.dp))
                TextButton(onClick = { showBiometricPrompt(activity, "Déverrouiller Poséidon", { lock.unlock() }, { error = it }) }) {
                    Icon(Icons.Default.Fingerprint, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Empreinte digitale")
                }
            }
        }
    }
}

@Composable
fun PinPad(enabled: Boolean, onDigit: (String) -> Unit, onDelete: () -> Unit, onOk: () -> Unit) {
    val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "OK"))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { key ->
                    FilledTonalButton(
                        onClick = {
                            when (key) { "⌫" -> onDelete(); "OK" -> onOk(); else -> onDigit(key) }
                        },
                        enabled = enabled, shape = CircleShape, modifier = Modifier.size(68.dp)
                    ) {
                        if (key == "⌫") Icon(Icons.AutoMirrored.Filled.Backspace, "Effacer")
                        else Text(key, fontSize = if (key == "OK") 16.sp else 22.sp)
                    }
                }
            }
        }
    }
}
