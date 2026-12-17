package ar.edu.dai.robotmonitor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ar.edu.dai.robotmonitor.data.RobotFilter

@Composable
fun RobotScreen(
    state: RobotUiState,
    onRefresh: () -> Unit,
    onFilterSelected: (RobotFilter) -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onRequestOperation: (String) -> Unit,
    onFetchOperator: () -> Unit
) {
    Scaffold { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text("Robot Operations Monitor", style = MaterialTheme.typography.headlineSmall)
                Text("DAI · Monitoreo de flota", style = MaterialTheme.typography.labelMedium)
            }

            item {
                OperatorCard(
                    operator = state.operator,
                    onFetchOperator = onFetchOperator
                )
            }

            item {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchQueryChanged,
                    label = { Text("Buscar por nombre o ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = state.filter == RobotFilter.ALL,
                        onClick = { onFilterSelected(RobotFilter.ALL) },
                        label = { Text("Todos (${state.totalRobotsCount})") }
                    )
                    FilterChip(
                        selected = state.filter == RobotFilter.CRITICAL,
                        onClick = { onFilterSelected(RobotFilter.CRITICAL) },
                        label = { Text("Críticos (${state.criticalRobotsCount})") }
                    )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = onRefresh,
                        enabled = !state.isRefreshing,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (state.isRefreshing) "Actualizando..." else "Actualizar")
                    }
                    if (state.isRefreshing) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    FleetStatusBanner(state.fleetStatus)
                    Text(
                        text = "Última solicitud: ${state.lastOperationSummary}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            item {
                Text(
                    text = "Robots visibles: ${state.visibleRobots.size}",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (state.totalRobotsCount > 0 && state.visibleRobots.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Ningún robot coincide con el filtro o búsqueda actual.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            items(state.visibleRobots, key = { it.robot.id }) { item ->
                RobotCard(
                    item = item,
                    onRequestOperation = { onRequestOperation(item.robot.id) }
                )
            }
        }
    }
}

@Composable
private fun OperatorCard(
    operator: OperatorUiState,
    onFetchOperator: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text("Operador", style = MaterialTheme.typography.titleSmall)
            OutlinedButton(
                onClick = onFetchOperator,
                enabled = !operator.isLoading
            ) {
                Text("Consultar operador")
            }
            if (operator.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Text(operator.message, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun FleetStatusBanner(status: FleetStatus) {
    val isError = status is FleetStatus.ErrorWithoutData || status is FleetStatus.ErrorWithCachedData
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    val text = when (status) {
        FleetStatus.InitialLoading -> "Carga inicial: consultando flota..."
        FleetStatus.Loaded -> "Flota sincronizada con datos locales actualizados."
        FleetStatus.ConfirmedEmpty -> "Flota vacía confirmada (el servicio informó 0 robots)."
        is FleetStatus.ErrorWithoutData -> "Error sin datos almacenados: ${status.message}"
        is FleetStatus.ErrorWithCachedData ->
            "Error al actualizar: ${status.message} Se muestran los últimos datos almacenados."
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        )
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(12.dp)
        )
    }
}

@Composable
private fun RobotCard(
    item: RobotItemUiState,
    onRequestOperation: () -> Unit
) {
    val robot = item.robot
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${robot.id} · ${robot.name}", style = MaterialTheme.typography.titleMedium)
                if (item.isCritical) {
                    Text(
                        text = "CRÍTICO",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            Text("Sector: ${robot.sector}")
            Text("Batería: ${robot.battery}% · Estado: ${robot.status}")
            LinearProgressIndicator(
                progress = { (robot.battery / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "Antigüedad de telemetría: ${item.telemetryAgeSeconds}s",
                style = MaterialTheme.typography.bodySmall
            )

            Button(
                onClick = onRequestOperation,
                enabled = item.canRequestOperation,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (item.operationStatus is OperationStatus.InProgress) {
                        "Solicitud en curso..."
                    } else {
                        "Solicitar operación"
                    }
                )
            }

            if (!item.canRequestOperation) {
                Text(
                    text = "Motivo: ${item.validationErrors.joinToString(" · ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            item.operationStatus?.let { status ->
                OperationFeedback(status)
            }
        }
    }
}

@Composable
private fun OperationFeedback(status: OperationStatus) {
    when (status) {
        OperationStatus.InProgress -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Solicitud en curso...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        is OperationStatus.Accepted -> {
            Text(
                text = "Aceptada (${status.detail}). La aceptación no demuestra ejecución física.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        is OperationStatus.Rejected -> {
            Text(
                text = "Rechazada explícitamente: ${status.detail}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        is OperationStatus.UnknownOutcome -> {
            Text(
                text = "Resultado desconocido por falla de comunicación: ${status.reason}. No se reenviará automáticamente.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        is OperationStatus.ValidationBlocked -> {
            Text(
                text = "Solicitud no permitida: ${status.reasons.joinToString(" · ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}
