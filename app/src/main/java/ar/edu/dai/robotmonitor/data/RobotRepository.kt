package ar.edu.dai.robotmonitor.data

import ar.edu.dai.robotmonitor.local.RobotDao
import ar.edu.dai.robotmonitor.local.RobotEntity
import ar.edu.dai.robotmonitor.mock.OperatorSource
import ar.edu.dai.robotmonitor.remote.ApiClient
import ar.edu.dai.robotmonitor.remote.RobotDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException

class RobotRepository(
    private val robotDao: RobotDao,
    private val apiClient: ApiClient
) {
    val robots: Flow<List<Robot>> = robotDao.observarTodos().map { entities ->
        entities.map { it.toDomain() }
    }

    suspend fun getRobotById(id: String): Robot? =
        robotDao.obtenerPorId(id)?.toDomain()

    suspend fun refreshFleet(): FleetRefreshResult {
        return try {
            val remoteRobots = apiClient.api.obtenerRobots()
            val entities = remoteRobots.map { it.toEntity() }
            robotDao.reemplazarTodos(entities)
            FleetRefreshResult.Success
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            FleetRefreshResult.Error("Error HTTP ${e.code()} al consultar la flota.")
        } catch (e: SocketTimeoutException) {
            FleetRefreshResult.Error("Tiempo de espera agotado al consultar la flota.")
        } catch (e: IOException) {
            FleetRefreshResult.Error(e.message ?: "Error de comunicación al consultar la flota.")
        } catch (e: Exception) {
            FleetRefreshResult.Error(e.message ?: "Error inesperado al consultar la flota.")
        }
    }

    suspend fun requestOperation(robotId: String): OperationResult {
        return try {
            val reply = apiClient.api.solicitarOperacion(robotId)
            if (reply.accepted) {
                OperationResult.Accepted(reply.detail)
            } else {
                OperationResult.Rejected(reply.detail)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SocketTimeoutException) {
            OperationResult.UnknownError("Sin respuesta del servicio (timeout)")
        } catch (e: HttpException) {
            OperationResult.UnknownError("Error HTTP ${e.code()} durante la solicitud")
        } catch (e: IOException) {
            OperationResult.UnknownError(e.message ?: "Falla de comunicación durante la solicitud")
        } catch (e: Exception) {
            OperationResult.UnknownError(e.message ?: "Falla inesperada durante la solicitud")
        }
    }

    suspend fun fetchOperator(): OperatorResult {
        var originLabel = "operador"
        return try {
            val isPublic = apiClient.operatorSource() == OperatorSource.PUBLIC
            originLabel = if (isPublic) "HTTPS público" else "Mock local"
            val api = if (isPublic) apiClient.publicOperator else apiClient.mockOperator
            val dto = api.consultarOperador()
            OperatorResult.Success(origin = originLabel, name = dto.name, username = dto.username)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            OperatorResult.Error("No se pudo consultar el operador ($originLabel).")
        }
    }

    private fun RobotEntity.toDomain(): Robot = Robot(
        id = id,
        name = name,
        sector = sector,
        battery = battery,
        status = status,
        updatedAt = updatedAt
    )

    private fun RobotDto.toEntity(): RobotEntity = RobotEntity(
        id = id,
        name = name,
        sector = sector,
        battery = battery,
        status = status,
        updatedAt = updatedAt
    )
}
