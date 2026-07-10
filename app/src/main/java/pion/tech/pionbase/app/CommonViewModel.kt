package pion.tech.pionbase.app

import android.os.Parcelable
import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.parcelize.Parcelize
import pion.tech.pionbase.base.BaseMviViewModel
import pion.tech.pionbase.data.model.appCategory.AppCategoryUIModel
import pion.tech.pionbase.data.model.appCategory.toPresentation
import pion.tech.pionbase.data.model.template.TemplateUIModel
import pion.tech.pionbase.data.model.template.toPresentation
import pion.tech.pionbase.data.repository.apiRepository.ApiRepository
import pion.tech.pionbase.data.repository.dataStore.DataStoreRepository
import pion.tech.pionbase.util.Result
import javax.inject.Inject

@HiltViewModel
class CommonViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        initialState: CommonUiState,
        private val apiRepository: ApiRepository,
        private val dataStoreRepository: DataStoreRepository,
    ) : BaseMviViewModel<CommonUiState, CommonPartialState, CommonIntent>(
            savedStateHandle = savedStateHandle,
            initialState = initialState,
        ) {
        init {
            setIntent(CommonIntent.LoadPremium)
            setIntent(CommonIntent.LoadAppCategories)
        }

        fun getAppId() {
            setIntent(CommonIntent.LoadAppCategories)
        }

        fun getTemplate(categoryId: String) {
            setIntent(CommonIntent.LoadTemplates(categoryId))
        }

        fun loadTemplateFromTemplateCategoryName(name: String = "Template") {
            setIntent(CommonIntent.LoadTemplatesFromCategoryName(name))
        }

        fun setPremium(isPremium: Boolean) {
            setIntent(CommonIntent.SetPremium(isPremium))
        }

        override fun mapIntents(intent: CommonIntent): Flow<CommonPartialState> =
            when (intent) {
                CommonIntent.LoadAppCategories -> loadAppCategories()
                is CommonIntent.LoadTemplates -> loadTemplates(intent.categoryId)
                is CommonIntent.LoadTemplatesFromCategoryName -> {
                    val categoryId =
                        uiState.value.categoryState.categories
                            .firstOrNull { it.name == intent.name }
                            ?.id
                    if (categoryId == null) {
                        flow { emit(CommonPartialState.NoChange) }
                    } else {
                        loadTemplates(categoryId)
                    }
                }
                CommonIntent.LoadPremium -> loadPremium()
                is CommonIntent.SetPremium -> setPremiumValue(intent.isPremium)
            }

        override fun reduceUiState(
            previousState: CommonUiState,
            partialState: CommonPartialState,
        ): CommonUiState =
            when (partialState) {
                CommonPartialState.NoChange -> previousState
                CommonPartialState.CategoryLoading ->
                    previousState.copy(
                        categoryState = previousState.categoryState.copy(isLoading = true, error = null),
                    )
                is CommonPartialState.CategoryLoaded ->
                    previousState.copy(
                        categoryState =
                            previousState.categoryState.copy(
                                isLoading = false,
                                categories = partialState.categories,
                                error = null,
                            ),
                    )
                is CommonPartialState.CategoryFailed ->
                    previousState.copy(
                        categoryState =
                            previousState.categoryState.copy(
                                isLoading = false,
                                error = partialState.message,
                            ),
                    )
                CommonPartialState.TemplateLoading ->
                    previousState.copy(
                        templateState = previousState.templateState.copy(isLoading = true, error = null),
                    )
                is CommonPartialState.TemplateLoaded ->
                    previousState.copy(
                        templateState =
                            previousState.templateState.copy(
                                isLoading = false,
                                templates = partialState.templates,
                                error = null,
                            ),
                    )
                is CommonPartialState.TemplateFailed ->
                    previousState.copy(
                        templateState =
                            previousState.templateState.copy(
                                isLoading = false,
                                error = partialState.message,
                            ),
                    )
                is CommonPartialState.PremiumChanged ->
                    previousState.copy(isPremium = partialState.isPremium)
            }

        private fun loadAppCategories(): Flow<CommonPartialState> =
            flow {
                emit(CommonPartialState.CategoryLoading)
                apiRepository.getAppCategory().collect { result ->
                    when (result) {
                        is Result.Success ->
                            emit(
                                CommonPartialState.CategoryLoaded(
                                    result.data.map { it.toPresentation() },
                                ),
                            )
                        is Result.Error ->
                            emit(CommonPartialState.CategoryFailed(result.error.message.orEmpty()))
                    }
                }
            }

        private fun loadTemplates(categoryId: String): Flow<CommonPartialState> =
            flow {
                emit(CommonPartialState.TemplateLoading)
                apiRepository.getTemplateData(categoryId).collect { result ->
                    when (result) {
                        is Result.Success ->
                            emit(
                                CommonPartialState.TemplateLoaded(
                                    result.data.map { it.toPresentation() },
                                ),
                            )
                        is Result.Error ->
                            emit(CommonPartialState.TemplateFailed(result.error.message.orEmpty()))
                    }
                }
            }

        private fun loadPremium(): Flow<CommonPartialState> =
            flow {
                dataStoreRepository.getIsPremium().collect { result ->
                    when (result) {
                        is Result.Success -> emit(CommonPartialState.PremiumChanged(result.data))
                        is Result.Error -> emit(CommonPartialState.NoChange)
                    }
                }
            }

        private fun setPremiumValue(isPremium: Boolean): Flow<CommonPartialState> =
            flow {
                dataStoreRepository.setIsPremium(isPremium).collect { result ->
                    when (result) {
                        is Result.Success -> emit(CommonPartialState.PremiumChanged(isPremium))
                        is Result.Error -> emit(CommonPartialState.NoChange)
                    }
                }
            }
    }

sealed interface CommonIntent {
    data object LoadAppCategories : CommonIntent
    data class LoadTemplates(val categoryId: String) : CommonIntent
    data class LoadTemplatesFromCategoryName(val name: String) : CommonIntent
    data object LoadPremium : CommonIntent
    data class SetPremium(val isPremium: Boolean) : CommonIntent
}

sealed interface CommonPartialState {
    data object NoChange : CommonPartialState
    data object CategoryLoading : CommonPartialState
    data class CategoryLoaded(val categories: List<AppCategoryUIModel>) : CommonPartialState
    data class CategoryFailed(val message: String) : CommonPartialState
    data object TemplateLoading : CommonPartialState
    data class TemplateLoaded(val templates: List<TemplateUIModel>) : CommonPartialState
    data class TemplateFailed(val message: String) : CommonPartialState
    data class PremiumChanged(val isPremium: Boolean) : CommonPartialState
}

@Parcelize
data class CategoryUiState(
    val isLoading: Boolean = false,
    val categories: List<AppCategoryUIModel> = emptyList(),
    val error: String? = null,
) : Parcelable

@Parcelize
data class TemplateUiState(
    val isLoading: Boolean = false,
    val templates: List<TemplateUIModel> = emptyList(),
    val error: String? = null,
) : Parcelable

@Parcelize
data class CommonUiState(
    val categoryState: CategoryUiState = CategoryUiState(),
    val templateState: TemplateUiState = TemplateUiState(),
    val isPremium: Boolean = false,
) : Parcelable
