package pion.tech.pionbase.feature.home

import android.os.Parcelable
import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.parcelize.Parcelize
import pion.tech.pionbase.base.BaseMviViewModel
import pion.tech.pionbase.data.model.installedApp.InstalledAppUIModel
import pion.tech.pionbase.data.model.installedApp.toPresentation
import pion.tech.pionbase.data.repository.installedAppRepository.InstalledAppsRepository
import pion.tech.pionbase.util.Result
import javax.inject.Inject

@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        initialState: HomeUiState,
        private val installedAppsRepository: InstalledAppsRepository,
    ) : BaseMviViewModel<HomeUiState, HomePartialState, HomeIntent>(
            savedStateHandle = savedStateHandle,
            initialState = initialState,
        ) {
        init {
            getInstalledApps()
        }

        fun getInstalledApps() {
            setIntent(HomeIntent.LoadInstalledApps)
        }

        override fun mapIntents(intent: HomeIntent): Flow<HomePartialState> =
            when (intent) {
                HomeIntent.LoadInstalledApps -> loadInstalledApps()
            }

        override fun reduceUiState(
            previousState: HomeUiState,
            partialState: HomePartialState,
        ): HomeUiState =
            when (partialState) {
                HomePartialState.Loading -> previousState.copy(isLoading = true, error = null)
                is HomePartialState.Loaded ->
                    previousState.copy(
                        isLoading = false,
                        installedApps = partialState.installedApps,
                        error = null,
                    )
                is HomePartialState.Failed ->
                    previousState.copy(
                        isLoading = false,
                        error = partialState.message,
                    )
            }

        private fun loadInstalledApps(): Flow<HomePartialState> =
            flow {
                emit(HomePartialState.Loading)
                installedAppsRepository.getInstalledApps().collect { result ->
                    when (result) {
                        is Result.Success ->
                            emit(HomePartialState.Loaded(result.data.map { it.toPresentation() }))
                        is Result.Error ->
                            emit(HomePartialState.Failed(result.error.message.orEmpty()))
                    }
                }
            }
    }

sealed interface HomeIntent {
    data object LoadInstalledApps : HomeIntent
}

sealed interface HomePartialState {
    data object Loading : HomePartialState
    data class Loaded(val installedApps: List<InstalledAppUIModel>) : HomePartialState
    data class Failed(val message: String) : HomePartialState
}

@Parcelize
data class HomeUiState(
    val isLoading: Boolean = false,
    val installedApps: List<InstalledAppUIModel> = emptyList(),
    val error: String? = null,
) : Parcelable
