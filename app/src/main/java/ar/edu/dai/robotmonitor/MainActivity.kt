package ar.edu.dai.robotmonitor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ar.edu.dai.robotmonitor.data.RobotRepository
import ar.edu.dai.robotmonitor.local.RobotDatabase
import ar.edu.dai.robotmonitor.mock.MockSettings
import ar.edu.dai.robotmonitor.remote.ApiClient
import ar.edu.dai.robotmonitor.ui.RobotScreen
import ar.edu.dai.robotmonitor.ui.RobotViewModel
import ar.edu.dai.robotmonitor.ui.RobotViewModelFactory

class MainActivity : ComponentActivity() {
    private val viewModel: RobotViewModel by viewModels {
        val settings = MockSettings(applicationContext)
        val client = ApiClient(settings)
        val dao = RobotDatabase.get(applicationContext).robotDao()
        val repository = RobotRepository(robotDao = dao, apiClient = client)
        RobotViewModelFactory(repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF174C72))) {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                RobotScreen(
                    state = state,
                    onRefresh = viewModel::refreshFleet,
                    onFilterSelected = viewModel::onFilterSelected,
                    onSearchQueryChanged = viewModel::onSearchQueryChanged,
                    onRequestOperation = viewModel::requestOperation,
                    onFetchOperator = viewModel::fetchOperator
                )
            }
        }
    }
}
