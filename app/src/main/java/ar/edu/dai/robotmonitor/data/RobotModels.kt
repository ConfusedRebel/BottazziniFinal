package ar.edu.dai.robotmonitor.data

data class Robot(
    val id: String,
    val name: String,
    val sector: String,
    val battery: Int,
    val status: String,
    val updatedAt: Long // Epoch milliseconds
)

enum class RobotFilter {
    ALL,
    CRITICAL
}

sealed interface FleetRefreshResult {
    data object Success : FleetRefreshResult
    data class Error(val message: String) : FleetRefreshResult
}

sealed interface OperationResult {
    data class Accepted(val detail: String) : OperationResult
    data class Rejected(val detail: String) : OperationResult
    data class UnknownError(val reason: String) : OperationResult
}

sealed interface OperatorResult {
    data class Success(val origin: String, val name: String, val username: String) : OperatorResult
    data class Error(val message: String) : OperatorResult
}

object RobotRules {
    const val MIN_BATTERY_PERCENT = 20
    const val MAX_TELEMETRY_AGE_MS = 30_000L
    const val STATUS_IDLE = "IDLE"
    const val STATUS_ERROR = "ERROR"

    fun isCritical(robot: Robot): Boolean =
        robot.status == STATUS_ERROR || robot.battery < MIN_BATTERY_PERCENT

    fun telemetryAgeMs(robot: Robot, nowMs: Long): Long =
        (nowMs - robot.updatedAt).coerceAtLeast(0L)

    fun telemetryAgeSecondsForDisplay(robot: Robot, nowMs: Long): Long {
        val ageMs = telemetryAgeMs(robot, nowMs)
        return if (ageMs > MAX_TELEMETRY_AGE_MS) {
            (ageMs + 999L) / 1000L
        } else {
            ageMs / 1000L
        }
    }

    fun validationErrors(
        robot: Robot,
        nowMs: Long,
        hasInFlightRequest: Boolean
    ): List<String> = buildList {
        if (robot.status != STATUS_IDLE) {
            add("Estado ${robot.status} (requiere $STATUS_IDLE)")
        }
        if (robot.battery < MIN_BATTERY_PERCENT) {
            add("Batería ${robot.battery}% (requiere ≥ ${MIN_BATTERY_PERCENT}%)")
        }
        val ageMs = telemetryAgeMs(robot, nowMs)
        if (ageMs > MAX_TELEMETRY_AGE_MS) {
            val ageSeconds = telemetryAgeSecondsForDisplay(robot, nowMs)
            add("Telemetría desactualizada (${ageSeconds}s > 30s)")
        }
        if (hasInFlightRequest) {
            add("Ya existe una solicitud en curso para este robot")
        }
    }
}
