package com.dincer552.zeroclawmobile.feature.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun WelcomeScreen(onStartSetup: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Your agent. Your server.",
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = "ZeroClaw Mobile will guide you through connecting your own VM or VPS, " +
                "installing ZeroClaw, and configuring it from your phone.",
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = "This foundation build contains the guided screens only. It will not " +
                "connect to a server or claim that ZeroClaw is installed.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onStartSetup) {
            Text("Start setup")
        }
    }
}
