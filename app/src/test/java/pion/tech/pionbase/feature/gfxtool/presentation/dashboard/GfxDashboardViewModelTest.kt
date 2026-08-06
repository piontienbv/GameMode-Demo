package pion.tech.pionbase.feature.gfxtool.presentation.dashboard

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import pion.tech.pionbase.feature.gfxtool.domain.model.EmptyGfxResult
import pion.tech.pionbase.feature.gfxtool.domain.model.GameConfig
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import pion.tech.pionbase.feature.gfxtool.domain.model.GfxResult
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageAccess
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageError
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageRoute
import pion.tech.pionbase.feature.gfxtool.domain.repository.GfxOptimizerRepository
import pion.tech.pionbase.feature.gfxtool.domain.usecase.GfxRiskPolicy

@OptIn(ExperimentalCoroutinesApi::class)
class GfxDashboardViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `high risk apply emits warning before repository write`() =
        runTest(dispatcher) {
            val repository = FakeGfxRepository()
            val viewModel = GfxDashboardViewModel(repository, GfxRiskPolicy())
            viewModel.onIntent(GfxDashboardIntent.SelectGame(GameId.FREE_FIRE))
            viewModel.onIntent(GfxDashboardIntent.ChangeFps(120))
            val effect = async { viewModel.effects.first() }

            viewModel.onIntent(GfxDashboardIntent.ApplySettings)

            assertEquals(
                GfxDashboardEffect.ShowAntiCheatRiskDialog(GameId.FREE_FIRE.displayName),
                effect.await(),
            )
            assertEquals(0, repository.applyCount)
        }

    @Test
    fun `acknowledging risk continues pending apply`() =
        runTest(dispatcher) {
            val repository = FakeGfxRepository()
            val viewModel = GfxDashboardViewModel(repository, GfxRiskPolicy())
            viewModel.onIntent(GfxDashboardIntent.SelectGame(GameId.FREE_FIRE))
            viewModel.onIntent(GfxDashboardIntent.ChangeFps(120))
            viewModel.onIntent(GfxDashboardIntent.AcknowledgeRiskWarning)

            assertEquals(1, repository.applyCount)
        }

    @Test
    fun `pubg ignores unverified 120 fps selection`() =
        runTest(dispatcher) {
            val viewModel = GfxDashboardViewModel(FakeGfxRepository(), GfxRiskPolicy())

            viewModel.onIntent(GfxDashboardIntent.ChangeFps(120))

            assertEquals(60, viewModel.state.value.fps)
        }

    @Test
    fun `cancelled saf shows fallback without probing shizuku`() =
        runTest(dispatcher) {
            val repository =
                FakeGfxRepository().apply {
                    safAccess = StorageAccess.SafSelectionRequired
                }
            val viewModel = GfxDashboardViewModel(repository, GfxRiskPolicy())
            val effect = async { viewModel.effects.first() }

            viewModel.onIntent(GfxDashboardIntent.SafCancelled)

            assertEquals(
                GfxDashboardEffect.ShowStorageFallbackDialog(
                    SafFailureReason.CANCELLED_OR_RESTRICTED,
                    GameId.PUBG_MOBILE.displayName,
                ),
                effect.await(),
            )
            assertEquals(0, repository.shizukuProbeCount)
        }

    @Test
    fun `retry saf reopens picker`() =
        runTest(dispatcher) {
            val viewModel = GfxDashboardViewModel(FakeGfxRepository(), GfxRiskPolicy())
            val effect = async { viewModel.effects.first() }

            viewModel.onIntent(GfxDashboardIntent.RetrySaf)

            assertEquals(
                GfxDashboardEffect.NavigateToSafPicker(GameId.PUBG_MOBILE),
                effect.await(),
            )
        }

    @Test
    fun `choosing shizuku continues pending apply`() =
        runTest(dispatcher) {
            val repository =
                FakeGfxRepository().apply {
                    safAccess = StorageAccess.SafSelectionRequired
                    shizukuAccess = StorageAccess.Granted(StorageRoute.Shizuku(uid = 2000))
                }
            val viewModel = GfxDashboardViewModel(repository, GfxRiskPolicy())
            val pickerEffect = async { viewModel.effects.first() }
            viewModel.onIntent(GfxDashboardIntent.ApplySettings)
            assertEquals(
                GfxDashboardEffect.NavigateToSafPicker(GameId.PUBG_MOBILE),
                pickerEffect.await(),
            )

            viewModel.onIntent(GfxDashboardIntent.UseShizuku)

            assertEquals(1, repository.shizukuProbeCount)
            assertEquals(1, repository.applyCount)
        }

    @Test
    fun `returning from shizuku setup resumes pending apply`() =
        runTest(dispatcher) {
            val repository =
                FakeGfxRepository().apply {
                    safAccess = StorageAccess.SafSelectionRequired
                    shizukuAccess = StorageAccess.ShizukuServiceStopped
                }
            val viewModel = GfxDashboardViewModel(repository, GfxRiskPolicy())

            val pickerEffect = async { viewModel.effects.first() }
            viewModel.onIntent(GfxDashboardIntent.ApplySettings)
            pickerEffect.await()

            val setupEffect = async { viewModel.effects.first() }
            viewModel.onIntent(GfxDashboardIntent.UseShizuku)
            assertEquals(
                GfxDashboardEffect.PromptShizukuSetup(StorageAccess.ShizukuServiceStopped),
                setupEffect.await(),
            )

            repository.shizukuAccess =
                StorageAccess.Granted(StorageRoute.Shizuku(uid = 2000))
            viewModel.onIntent(GfxDashboardIntent.RefreshStorageAccess)

            assertEquals(2, repository.shizukuProbeCount)
            assertEquals(1, repository.applyCount)
        }

    @Test
    fun `missing game folder stops apply without opening picker`() =
        runTest(dispatcher) {
            val repository =
                FakeGfxRepository().apply {
                    safAccess = StorageAccess.FolderMissing
                }
            val viewModel = GfxDashboardViewModel(repository, GfxRiskPolicy())
            val effect = async { viewModel.effects.first() }

            viewModel.onIntent(GfxDashboardIntent.ApplySettings)

            assertEquals(
                GfxDashboardEffect.ShowMessage(pion.tech.pionbase.R.string.gfx_folder_missing),
                effect.await(),
            )
            assertEquals(0, repository.applyCount)
            assertEquals(0, repository.shizukuProbeCount)
        }

    @Test
    fun `invalid saf result shows invalid grant fallback`() =
        runTest(dispatcher) {
            val repository =
                FakeGfxRepository().apply {
                    acceptResult = GfxResult.Failure(StorageError.INVALID_GRANT)
                }
            val viewModel = GfxDashboardViewModel(repository, GfxRiskPolicy())
            val effect = async { viewModel.effects.first() }

            viewModel.onIntent(
                GfxDashboardIntent.SafResult(
                    uri = "content://invalid",
                    flags = 0,
                ),
            )

            assertEquals(
                GfxDashboardEffect.ShowStorageFallbackDialog(
                    SafFailureReason.INVALID_GRANT,
                    GameId.PUBG_MOBILE.displayName,
                ),
                effect.await(),
            )
            assertEquals(0, repository.shizukuProbeCount)
        }

    @Test
    fun `double apply while storage probe is loading writes once`() =
        runTest(dispatcher) {
            val repository = FakeGfxRepository()
            val viewModel = GfxDashboardViewModel(repository, GfxRiskPolicy())
            repository.probeGate = CompletableDeferred()

            viewModel.onIntent(GfxDashboardIntent.ApplySettings)
            viewModel.onIntent(GfxDashboardIntent.ApplySettings)
            repository.probeGate?.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, repository.applyCount)
        }

    private class FakeGfxRepository : GfxOptimizerRepository {
        var applyCount = 0
        var shizukuProbeCount = 0
        var probeGate: CompletableDeferred<Unit>? = null
        var safAccess: StorageAccess = StorageAccess.Granted(StorageRoute.Saf)
        var shizukuAccess: StorageAccess = StorageAccess.Unavailable
        var acceptResult: EmptyGfxResult = GfxResult.Success(Unit)

        override suspend fun probeAccess(gameId: GameId): StorageAccess {
            probeGate?.await()
            return safAccess
        }

        override suspend fun probeShizukuFallback(gameId: GameId): StorageAccess {
            shizukuProbeCount++
            return shizukuAccess
        }

        override suspend fun acceptSafGrant(
            gameId: GameId,
            uri: String,
            flags: Int,
        ): EmptyGfxResult = acceptResult

        override suspend fun applyConfig(config: GameConfig): EmptyGfxResult {
            applyCount++
            return GfxResult.Success(Unit)
        }

        override suspend fun restoreBackup(gameId: GameId): EmptyGfxResult =
            GfxResult.Success(Unit)
    }
}
