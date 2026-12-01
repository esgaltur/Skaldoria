package com.skaldoria.ui.components

import androidx.compose.runtime.Composable
import com.skaldoria.state.PresentationState

@Composable
expect fun RemotePairingDialog(state: PresentationState, onDismiss: () -> Unit)
