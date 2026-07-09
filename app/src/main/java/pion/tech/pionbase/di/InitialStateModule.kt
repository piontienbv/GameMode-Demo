package pion.tech.pionbase.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import pion.tech.pionbase.app.CommonUiState
import pion.tech.pionbase.base.EmptyUiState
import pion.tech.pionbase.feature.home.HomeUiState
import pion.tech.pionbase.feature.language.LanguageUiState

@Module
@InstallIn(ViewModelComponent::class)
object InitialStateModule {
    @Provides
    fun provideCommonUiState(): CommonUiState = CommonUiState()

    @Provides
    fun provideHomeUiState(): HomeUiState = HomeUiState()

    @Provides
    fun provideLanguageUiState(): LanguageUiState = LanguageUiState()

    @Provides
    fun provideEmptyUiState(): EmptyUiState = EmptyUiState()
}
