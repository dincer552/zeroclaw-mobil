package com.dincer552.zeroclawmobile.feature.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dincer552.zeroclawmobile.core.model.InstallationState

@Composable
fun SetupOverviewScreen(
    onConfigureProvider: () -> Unit,
    onEditConnection: () -> Unit,
    viewModel: SetupOverviewViewModel = viewModel(),
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Setup overview", style = MaterialTheme.typography.titleLarge)
        Text(
            "All setup steps are pending. Nothing has connected to or changed a server.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        viewModel.steps.forEach { step ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(step.title, modifier = Modifier.weight(1f))
                    Text(
                        text = when (step.state) {
                            InstallationState.NOT_STARTED -> "Pending"
                            InstallationState.PLAN_READY -> "Plan ready"
                            InstallationState.AWAITING_APPROVAL -> "Awaiting approval"
                            InstallationState.RUNNING -> "Running"
                            InstallationState.SUCCEEDED -> "Completed"
                            InstallationState.FAILED -> "Failed"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        OutlinedButton(onClick = onEditConnection, modifier = Modifier.fillMaxWidth()) {
            Text("Edit connection details")
        }
        Button(onClick = onConfigureProvider, modifier = Modifier.fillMaxWidth()) {
            Text("Provider configuration")
        }
    }
}
