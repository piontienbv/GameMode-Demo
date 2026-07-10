package pion.tech.pionbase.feature.splash

import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import pion.tech.pionbase.base.BaseMviViewModel
import pion.tech.pionbase.base.EmptyIntent
import pion.tech.pionbase.base.EmptyPartialState
import pion.tech.pionbase.base.EmptyUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import javax.inject.Inject

@HiltViewModel
class SplashViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        initialState: EmptyUiState,
    ) : BaseMviViewModel<EmptyUiState, EmptyPartialState, EmptyIntent>(
            savedStateHandle = savedStateHandle,
            initialState = initialState,
        ) {
        override fun mapIntents(intent: EmptyIntent): Flow<EmptyPartialState> = emptyFlow()

        override fun reduceUiState(
            previousState: EmptyUiState,
            partialState: EmptyPartialState,
        ): EmptyUiState = previousState
    }
