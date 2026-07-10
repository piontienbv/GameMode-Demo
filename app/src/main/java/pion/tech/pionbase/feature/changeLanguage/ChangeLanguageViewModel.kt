package pion.tech.pionbase.feature.changeLanguage

import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import pion.tech.pionbase.base.BaseMviViewModel
import pion.tech.pionbase.base.EmptyIntent
import pion.tech.pionbase.base.EmptyPartialState
import pion.tech.pionbase.base.EmptyUiState
import javax.inject.Inject

@HiltViewModel
class ChangeLanguageViewModel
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
