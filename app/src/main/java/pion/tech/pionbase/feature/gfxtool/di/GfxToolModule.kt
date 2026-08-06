package pion.tech.pionbase.feature.gfxtool.di

import android.content.ContentResolver
import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import pion.tech.pionbase.feature.gfxtool.data.GfxOptimizerRepositoryImpl
import pion.tech.pionbase.feature.gfxtool.data.config.codm.CodmConfigTransformer
import pion.tech.pionbase.feature.gfxtool.data.config.freefire.FreeFireConfigTransformer
import pion.tech.pionbase.feature.gfxtool.data.config.pubg.PubgConfigTransformer
import pion.tech.pionbase.feature.gfxtool.data.config.roblox.RobloxConfigTransformer
import pion.tech.pionbase.feature.gfxtool.data.storage.shizuku.AndroidShizukuGateway
import pion.tech.pionbase.feature.gfxtool.data.storage.shizuku.ShizukuGateway
import pion.tech.pionbase.feature.gfxtool.domain.parser.GameConfigManager
import pion.tech.pionbase.feature.gfxtool.domain.parser.GameConfigTransformer
import pion.tech.pionbase.feature.gfxtool.domain.repository.GfxOptimizerRepository
import pion.tech.pionbase.feature.gfxtool.domain.usecase.GfxRiskPolicy
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GfxIoDispatcher

@Module
@InstallIn(SingletonComponent::class)
object GfxToolProvidesModule {
    @Provides
    @Singleton
    @GfxIoDispatcher
    fun provideGfxIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    fun provideContentResolver(
        @ApplicationContext context: Context,
    ): ContentResolver = context.contentResolver

    @Provides
    @Singleton
    fun provideGameConfigManager(
        transformers: Set<@JvmSuppressWildcards GameConfigTransformer>,
    ): GameConfigManager = GameConfigManager(transformers)

    @Provides
    fun provideGfxRiskPolicy(): GfxRiskPolicy = GfxRiskPolicy()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class GfxToolBindsModule {
    @Binds
    @Singleton
    abstract fun bindGfxOptimizerRepository(
        implementation: GfxOptimizerRepositoryImpl,
    ): GfxOptimizerRepository

    @Binds
    @Singleton
    abstract fun bindShizukuGateway(
        implementation: AndroidShizukuGateway,
    ): ShizukuGateway

    @Binds
    @IntoSet
    abstract fun bindPubgTransformer(
        implementation: PubgConfigTransformer,
    ): GameConfigTransformer

    @Binds
    @IntoSet
    abstract fun bindFreeFireTransformer(
        implementation: FreeFireConfigTransformer,
    ): GameConfigTransformer

    @Binds
    @IntoSet
    abstract fun bindCodmTransformer(
        implementation: CodmConfigTransformer,
    ): GameConfigTransformer

    @Binds
    @IntoSet
    abstract fun bindRobloxTransformer(
        implementation: RobloxConfigTransformer,
    ): GameConfigTransformer
}
