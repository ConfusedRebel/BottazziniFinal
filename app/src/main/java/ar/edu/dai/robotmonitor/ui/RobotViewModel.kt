package ar.edu.dai.robotmonitor.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import ar.edu.dai.robotmonitor.data.FleetRefreshResult
import ar.edu.dai.robotmonitor.data.OperationResult
import ar.edu.dai.robotmonitor.data.OperatorResult
import ar.edu.dai.robotmonitor.data.Robot
import ar.edu.dai.robotmonitor.data.RobotFilter
import ar.edu.dai.robotmonitor.data.RobotRepository
import ar.edu.dai.robotmonitor.data.RobotRules
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

sealed interface FleetStatus {
    data object InitialLoading : FleetStatus
    data object Loaded : FleetStatus
    data object ConfirmedEmpty : FleetStatus
    data class ErrorWithoutData(val message: String) : FleetStatus
    data class ErrorWithCachedData(val message: String) : FleetStatus
}

sealed interface OperationStatus {
    data object InProgress : OperationStatus
    data class Accepted(val detail: String) : OperationStatus
    data class Rejected(val detail: String) : OperationStatus
    data class UnknownOutcome(val reason: String) : OperationStatus
    data class ValidationBlocked(val reasons: List<String>) : OperationStatus
}

data class OperatorUiState(
    val isLoading: Boolean = false,
    val message: String = "Sin consulta"
)

data class RobotItemUiState(
    val robot: Robot,
    val isCritical: Boolean,
    val telemetryAgeSeconds: Long,
    val validationErrors: List<String>,
    val operationStatus: OperationStatus?
) {
    val canRequestOperation: Boolean get() = validationErrors.isEmpty()
}

data class RobotUiState(
    val fleetStatus: FleetStatus = FleetStatus.InitialLoading,
    val isRefreshing: Boolean = true,
    val filter: RobotFilter = RobotFilter.ALL,
    val searchQuery: String = "",
    val totalRobotsCount: Int = 0,
    val criticalRobotsCount: Int = 0,
    val visibleRobots: List<RobotItemUiState> = emptyList(),
    val lastOperationSummary: String = "Sin solicitudes",
    val operator: OperatorUiState = OperatorUiState()
)

private data class SyncState(
    val isRefreshing: Boolean = false,
    val hasConfirmedSync: Boolean = false,
    val errorMessage: String? = null
)

private data class ControlsState(
    val filter: RobotFilter,
    val searchQuery: String,
    val sync: SyncState,
    val operator: OperatorUiState
)

private data class OperationsSnapshot(
    val states: Map<String, OperationStatus>,
    val summary: String
)

class RobotViewModel(
    private val repository: RobotRepository,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) : ViewModel() {

    private val isRefreshInProgress = AtomicBoolean(false)
    private val isOperatorInProgress = AtomicBoolean(false)
    private val inFlightOperations = ConcurrentHashMap.newKeySet<String>()

    private val filterMode = MutableStateFlow(RobotFilter.ALL)
    private val searchQuery = MutableStateFlow("")
    private val syncState = MutableStateFlow(SyncState())
    private val operatorState = MutableStateFlow(OperatorUiState())
    private val operationStates = MutableStateFlow<Map<String, OperationStatus>>(emptyMap())
    private val lastOperationSummary = MutableStateFlow("Sin solicitudes")

    private val storedRobots: StateFlow<List<Robot>?> = repository.robots.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = null
    )

    private val clockFlow: Flow<Long> = flow {
        while (true) {
            emit(nowProvider())
            delay(1_000L)
        }
    }

    private val controlsFlow: Flow<ControlsState> = combine(
        filterMode,
        searchQuery,
        syncState,
        operatorState
    ) { filter, query, sync, operator ->
        ControlsState(filter = filter, searchQuery = query, sync = sync, operator = operator)
    }

    private val operationsFlow: Flow<OperationsSnapshot> = combine(
        operationStates,
        lastOperationSummary
    ) { states, summary ->
        OperationsSnapshot(states = states, summary = summary)
    }

    val uiState: StateFlow<RobotUiState> = combine(
        storedRobots,
        controlsFlow,
        operationsFlow,
        clockFlow
    ) { allRobots, controls, operations, nowMs ->
        val fleetStatus = when {
            allRobots == null -> FleetStatus.InitialLoading
            allRobots.isNotEmpty() -> {
                val error = controls.sync.errorMessage
                if (error != null) FleetStatus.ErrorWithCachedData(error) else FleetStatus.Loaded
            }
            controls.sync.errorMessage != null ->
                FleetStatus.ErrorWithoutData(controls.sync.errorMessage)
            controls.sync.hasConfirmedSync && !controls.sync.isRefreshing ->
                FleetStatus.ConfirmedEmpty
            else -> FleetStatus.InitialLoading
        }

        val robotsList = allRobots.orEmpty()
        val criticalCount = robotsList.count { RobotRules.isCritical(it) }
        val trimmedQuery = controls.searchQuery.trim()

        val visibleItems = robotsList
            .asSequence()
            .filter { robot ->
                when (controls.filter) {
                    RobotFilter.ALL -> true
                    RobotFilter.CRITICAL -> RobotRules.isCritical(robot)
                }
            }
            .filter { robot ->
                trimmedQuery.isEmpty() ||
                    robot.name.contains(trimmedQuery, ignoreCase = true) ||
                    robot.id.contains(trimmedQuery, ignoreCase = true)
            }
            .map { robot ->
                val opStatus = operations.states[robot.id]
                val hasInFlight = opStatus is OperationStatus.InProgress
                RobotItemUiState(
                    robot = robot,
                    isCritical = RobotRules.isCritical(robot),
                    telemetryAgeSeconds = RobotRules.telemetryAgeSecondsForDisplay(robot, nowMs),
                    validationErrors = RobotRules.validationErrors(robot, nowMs, hasInFlight),
                    operationStatus = opStatus
                )
            }
            .toList()

        RobotUiState(
            fleetStatus = fleetStatus,
            isRefreshing = controls.sync.isRefreshing,
            filter = controls.filter,
            searchQuery = controls.searchQuery,
            totalRobotsCount = robotsList.size,
            criticalRobotsCount = criticalCount,
            visibleRobots = visibleItems,
            lastOperationSummary = operations.summary,
            operator = controls.operator
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = RobotUiState()
    )

    init {
        refreshFleet()
    }

    fun onFilterSelected(filter: RobotFilter) {
        filterMode.value = filter
    }

    fun onSearchQueryChanged(query: String) {
        searchQuery.value = query
    }

    fun refreshFleet() {
        if (!isRefreshInProgress.compareAndSet(false, true)) return

        syncState.update { it.copy(isRefreshing = true) }
        viewModelScope.launch {
            try {
                when (val result = repository.refreshFleet()) {
                    FleetRefreshResult.Success -> {
                        syncState.value = SyncState(
                            isRefreshing = false,
                            hasConfirmedSync = true,
                            errorMessage = null
                        )
                    }
                    is FleetRefreshResult.Error -> {
                        syncState.update { current ->
                            current.copy(
                                isRefreshing = false,
                                errorMessage = result.message
                            )
                        }
                    }
                }
            } finally {
                isRefreshInProgress.set(false)
                syncState.update { it.copy(isRefreshing = false) }
            }
        }
    }

    fun requestOperation(robotId: String) {
        // Reserva atómica para impedir solicitudes simultáneas duplicadas.
        if (!inFlightOperations.add(robotId)) return

        viewModelScope.launch {
            try {
                val latestRobot = repository.getRobotById(robotId)
                if (latestRobot == null) {
                    val reasons = listOf("El robot $robotId ya no existe en la flota local.")
                    operationStates.update { it + (robotId to OperationStatus.ValidationBlocked(reasons)) }
                    lastOperationSummary.value = "$robotId: ${reasons.first()}"
                    return@launch
                }

                val reasons = RobotRules.validationErrors(
                    robot = latestRobot,
                    nowMs = nowProvider(),
                    hasInFlightRequest = false
                )
                if (reasons.isNotEmpty()) {
                    operationStates.update { it + (robotId to OperationStatus.ValidationBlocked(reasons)) }
                    lastOperationSummary.value = "$robotId bloqueado: ${reasons.joinToString("; ")}"
                    return@launch
                }

                operationStates.update { it + (robotId to OperationStatus.InProgress) }
                lastOperationSummary.value = "$robotId: solicitud en curso..."

                when (val result = repository.requestOperation(robotId)) {
                    is OperationResult.Accepted -> {
                        operationStates.update { it + (robotId to OperationStatus.Accepted(result.detail)) }
                        lastOperationSummary.value =
                            "$robotId: solicitud aceptada (${result.detail}). La aceptación no confirma ejecución física."
                    }
                    is OperationResult.Rejected -> {
                        operationStates.update { it + (robotId to OperationStatus.Rejected(result.detail)) }
                        lastOperationSummary.value =
                            "$robotId: solicitud rechazada explícitamente (${result.detail})."
                    }
                    is OperationResult.UnknownError -> {
                        operationStates.update { it + (robotId to OperationStatus.UnknownOutcome(result.reason)) }
                        lastOperationSummary.value =
                            "$robotId: resultado desconocido por falla de comunicación (${result.reason}). No se reenviará automáticamente."
                    }
                }
            } finally {
                inFlightOperations.remove(robotId)
            }
        }
    }

    fun fetchOperator() {
        if (!isOperatorInProgress.compareAndSet(false, true)) return

        operatorState.value = OperatorUiState(isLoading = true, message = "Consultando operador...")
        viewModelScope.launch {
            try {
                val message = when (val result = repository.fetchOperator()) {
                    is OperatorResult.Success ->
                        "${result.origin}: ${result.name} (${result.username})"
                    is OperatorResult.Error ->
                        result.message
                }
                operatorState.value = OperatorUiState(isLoading = false, message = message)
            } finally {
                isOperatorInProgress.set(false)
                operatorState.update { it.copy(isLoading = false) }
            }
        }
    }
}

class RobotViewModelFactory(
    private val repository: RobotRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(RobotViewModel::class.java)) {
            return RobotViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
