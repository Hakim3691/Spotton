package com.daemonlogic.spotton.ui.session

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.daemonlogic.spotton.R
import com.daemonlogic.spotton.ui.theme.Amber
import com.daemonlogic.spotton.ui.theme.Coral

/**
 * Sets FLAG_SECURE while this composable is on screen, blocking screenshots and recents previews
 * of the Session API Key Manager. Clears the flag when the screen leaves composition.
 */
@Composable
fun SecureScreen(enabled: Boolean = true) {
    val view = LocalView.current
    DisposableEffect(enabled) {
        val window = view.context.findActivity()?.window
        if (enabled && window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (enabled && window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun SessionRoute(viewModel: SessionViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SecureScreen(enabled = true)
    SessionKeyManagerScreen(
        state = state,
        onApiKeyChange = viewModel::onApiKeyChange,
        onApiSecretChange = viewModel::onApiSecretChange,
        onToggleSecretVisible = viewModel::onToggleSecretVisible,
        onClearApiKey = viewModel::onClearApiKey,
        onClearClipboard = viewModel::onClearClipboard,
        onUnlock = viewModel::onUnlock,
        onLock = viewModel::onLock,
    )
}

@Suppress("LongMethod")
@Composable
fun SessionKeyManagerScreen(
    state: SessionUiState,
    onApiKeyChange: (String) -> Unit,
    onApiSecretChange: (String) -> Unit,
    onToggleSecretVisible: () -> Unit,
    onClearApiKey: () -> Unit,
    onClearClipboard: () -> Unit,
    onUnlock: () -> Unit,
    onLock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ModeChip(state)
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BrandHeader()
                StatusBadge(unlocked = state.isUnlocked)
                Text(
                    text = state.nextScanText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                )
                Text(
                    text = SessionUiState.MANDATE,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                )
                if (state.isUnlocked) {
                    UnlockedNotice()
                } else {
                    CredentialFields(
                        state = state,
                        onApiKeyChange = onApiKeyChange,
                        onApiSecretChange = onApiSecretChange,
                        onToggleSecretVisible = onToggleSecretVisible,
                        onClearApiKey = onClearApiKey,
                    )
                }
                if (state.clipboardWarning) {
                    ClipboardWarningRow(onClearClipboard = onClearClipboard)
                }
                state.message?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = Coral,
                    )
                }
                SubmitButton(state = state, onUnlock = onUnlock, onLock = onLock)
                if (!state.isUnlocked && state.paperMode) {
                    PaperModeNote(state)
                }
            }
        }
    }
}

@Composable
private fun BrandHeader() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Image(
            painter = painterResource(R.drawable.ic_spotton_mark),
            contentDescription = "Spotton logo",
            modifier = Modifier.size(30.dp),
        )
        Text(
            text = SessionUiState.HEADER,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun ModeChip(state: SessionUiState) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (state.paperMode) colors.primary.copy(alpha = 0.16f) else colors.secondary.copy(alpha = 0.16f),
    ) {
        Text(
            text = state.modeChipLabel,
            style = MaterialTheme.typography.labelLarge,
            color = if (state.paperMode) colors.primary else colors.secondary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun UnlockedNotice() {
    Text(
        text = "Keys are held in this session's RAM only. " +
            "Locking, or leaving the app past the grace window, wipes them.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun PaperModeNote(state: SessionUiState) {
    Text(
        text = "Paper Mode runs without keys. Simulated capital: " +
            SessionUiState.formatUsd(state.activeCapital) + ".",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
    )
}

@Composable
private fun CredentialFields(
    state: SessionUiState,
    onApiKeyChange: (String) -> Unit,
    onApiSecretChange: (String) -> Unit,
    onToggleSecretVisible: () -> Unit,
    onClearApiKey: () -> Unit,
) {
    ApiKeyField(state = state, onApiKeyChange = onApiKeyChange, onClearApiKey = onClearApiKey)
    ApiSecretField(state = state, onApiSecretChange = onApiSecretChange, onToggleSecretVisible = onToggleSecretVisible)
}

@Composable
private fun ApiKeyField(
    state: SessionUiState,
    onApiKeyChange: (String) -> Unit,
    onClearApiKey: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    OutlinedTextField(
        value = state.apiKey,
        onValueChange = onApiKeyChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(SessionUiState.LABEL_KEY) },
        singleLine = true,
        enabled = !state.isValidating,
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.Key,
                contentDescription = "API key icon",
                tint = colors.primary,
            )
        },
        trailingIcon = if (state.apiKey.isNotEmpty() && !state.isValidating) {
            {
                IconButton(onClick = onClearApiKey) {
                    Icon(
                        imageVector = Icons.Filled.Clear,
                        contentDescription = "Clear API key",
                        tint = colors.onSurface.copy(alpha = 0.7f),
                    )
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun ApiSecretField(
    state: SessionUiState,
    onApiSecretChange: (String) -> Unit,
    onToggleSecretVisible: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    OutlinedTextField(
        value = state.apiSecret,
        onValueChange = onApiSecretChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(SessionUiState.LABEL_SECRET) },
        singleLine = true,
        enabled = !state.isValidating,
        visualTransformation = if (state.secretVisible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = "API secret icon",
                tint = colors.primary,
            )
        },
        trailingIcon = {
            IconButton(onClick = onToggleSecretVisible) {
                Icon(
                    imageVector = if (state.secretVisible) {
                        Icons.Filled.VisibilityOff
                    } else {
                        Icons.Filled.Visibility
                    },
                    contentDescription = if (state.secretVisible) "Hide API secret" else "Show API secret",
                    tint = colors.onSurface.copy(alpha = 0.7f),
                )
            }
        },
    )
}

@Composable
private fun ClipboardWarningRow(onClearClipboard: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Amber.copy(alpha = 0.14f),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(
                text = SessionUiState.CLIPBOARD_WARNING,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            TextButton(onClick = onClearClipboard) {
                Text(text = SessionUiState.CLIPBOARD_CLEAR, color = Amber)
            }
        }
    }
}

@Composable
private fun SubmitButton(state: SessionUiState, onUnlock: () -> Unit, onLock: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Button(
        onClick = if (state.isUnlocked) onLock else onUnlock,
        enabled = state.isUnlocked || state.canUnlock,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
        ),
    ) {
        if (state.isValidating) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(18.dp)
                    .testTag("unlockSpinner"),
                strokeWidth = 2.dp,
                color = colors.onPrimary,
            )
            Spacer(modifier = Modifier.width(10.dp))
        }
        Text(text = if (state.isUnlocked) SessionUiState.CTA_LOCK else SessionUiState.CTA_UNLOCK)
    }
}

@Composable
private fun StatusBadge(unlocked: Boolean) {
    val accent = if (unlocked) MaterialTheme.colorScheme.primary else Amber
    Surface(
        shape = CircleShape,
        color = accent.copy(alpha = 0.16f),
        modifier = Modifier.semantics { contentDescription = "Session status: ${if (unlocked) "unlocked" else "locked"}" },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (unlocked) Icons.Filled.CheckCircle else Icons.Filled.Lock,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = if (unlocked) SessionUiState.STATUS_UNLOCKED else SessionUiState.STATUS_LOCKED,
                style = MaterialTheme.typography.labelLarge,
                color = accent,
            )
        }
    }
}
