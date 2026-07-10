package pion.tech.pionbase.feature.language

import android.os.Parcelable
import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.parcelize.Parcelize
import pion.tech.pionbase.base.BaseMviViewModel
import pion.tech.pionbase.data.model.language.LanguageUIModel
import pion.tech.pionbase.data.model.language.toPresentation
import pion.tech.pionbase.data.repository.languageRepository.LanguageRepository
import pion.tech.pionbase.util.Result
import javax.inject.Inject

@HiltViewModel
class LanguageViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        initialState: LanguageUiState,
        private val repository: LanguageRepository,
    ) : BaseMviViewModel<LanguageUiState, LanguagePartialState, LanguageIntent>(
            savedStateHandle = savedStateHandle,
            initialState = initialState,
        ) {
        init {
            setIntent(LanguageIntent.LoadLanguages)
        }

        fun selectLanguage(item: LanguageUIModel) {
            setIntent(LanguageIntent.SelectLanguage(item.localeCode))
        }

        fun getSelectedLanguage(): LanguageUIModel? = uiState.value.selectedLanguage

        override fun mapIntents(intent: LanguageIntent): Flow<LanguagePartialState> =
            when (intent) {
                LanguageIntent.LoadLanguages -> loadLanguages()
                is LanguageIntent.SelectLanguage ->
                    flow { emit(LanguagePartialState.LanguageSelected(intent.localeCode)) }
            }

        override fun reduceUiState(
            previousState: LanguageUiState,
            partialState: LanguagePartialState,
        ): LanguageUiState =
            when (partialState) {
                LanguagePartialState.Loading -> previousState.copy(isLoading = true, error = null)
                is LanguagePartialState.Loaded ->
                    previousState.copy(
                        isLoading = false,
                        languages = partialState.languages,
                        selectedLanguage = partialState.languages.firstOrNull { it.isSelected },
                        error = null,
                    )
                is LanguagePartialState.Failed ->
                    previousState.copy(
                        isLoading = false,
                        error = partialState.message,
                    )
                is LanguagePartialState.LanguageSelected -> {
                    val updatedLanguages =
                        previousState.languages.map { language ->
                            language.copy(isSelected = language.localeCode == partialState.localeCode)
                        }
                    previousState.copy(
                        languages = updatedLanguages,
                        selectedLanguage = updatedLanguages.firstOrNull { it.isSelected },
                    )
                }
            }

        private fun loadLanguages(): Flow<LanguagePartialState> =
            flow {
                emit(LanguagePartialState.Loading)
                repository.getLanguage().collect { result ->
                    when (result) {
                        is Result.Success ->
                            emit(LanguagePartialState.Loaded(result.data.map { it.toPresentation() }))
                        is Result.Error ->
                            emit(LanguagePartialState.Failed(result.error.message.orEmpty()))
                    }
                }
            }
    }

sealed interface LanguageIntent {
    data object LoadLanguages : LanguageIntent
    data class SelectLanguage(val localeCode: String) : LanguageIntent
}

sealed interface LanguagePartialState {
    data object Loading : LanguagePartialState
    data class Loaded(val languages: List<LanguageUIModel>) : LanguagePartialState
    data class Failed(val message: String) : LanguagePartialState
    data class LanguageSelected(val localeCode: String) : LanguagePartialState
}

@Parcelize
data class LanguageUiState(
    val isLoading: Boolean = false,
    val languages: List<LanguageUIModel> = emptyList(),
    val selectedLanguage: LanguageUIModel? = null,
    val error: String? = null,
) : Parcelable
