package pion.tech.pionbase.feature.gamebooster

import android.app.role.RoleManager
import android.content.Intent
import android.provider.Settings
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.fragment.app.viewModels
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pion.tech.pionbase.R
import pion.tech.pionbase.base.BaseFragment
import pion.tech.pionbase.databinding.FragmentGameBoosterBinding

@AndroidEntryPoint
class GameBoosterFragment :
    BaseFragment<FragmentGameBoosterBinding, GameBoosterViewModel>(
        FragmentGameBoosterBinding::inflate,
        GameBoosterViewModel::class,
    ) {
    private var isRenderingState = false
    private val ramBoostViewModel: RamBoostViewModel by viewModels()

    private val dndAccessLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            viewModel.onDndAccessResult()
        }

    private val callScreeningRoleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            viewModel.onCallScreeningRoleResult()
        }

    override fun init(view: View) {
        binding.toolbar.setNavigationOnClickListener { navigator.navigateUp() }
        binding.switchGameMode.setOnCheckedChangeListener { _, enabled ->
            if (!isRenderingState) viewModel.onIntent(GameBoosterIntent.SetGameMode(enabled))
        }
        binding.switchDnd.setOnCheckedChangeListener { _, enabled ->
            if (!isRenderingState) viewModel.onIntent(GameBoosterIntent.SetDnd(enabled))
        }
        binding.switchCallBlocking.setOnCheckedChangeListener { _, enabled ->
            if (!isRenderingState) {
                viewModel.onIntent(GameBoosterIntent.SetCallBlocking(enabled))
            }
        }
        binding.buttonBoostNow.setOnClickListener {
            ramBoostViewModel.onIntent(
                BoostIntent.StartBoost(whitelist = DEFAULT_RAM_WHITELIST),
            )
        }
    }

    override fun subscribeObserver(view: View) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                launch { viewModel.state.collect(::render) }
                launch { viewModel.events.collect(::handleEvent) }
                launch { ramBoostViewModel.state.collect(::renderRamBoostState) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onIntent(GameBoosterIntent.RefreshPermissions)
    }

    private fun render(state: GameBoosterState) {
        isRenderingState = true
        binding.switchGameMode.isChecked = state.isGameModeActive
        binding.switchDnd.isChecked = state.isDndEnabled
        binding.switchCallBlocking.isChecked = state.isCallBlockingEnabled
        binding.switchGameMode.isEnabled = !state.isLoading
        binding.switchDnd.isEnabled = !state.isLoading
        binding.switchCallBlocking.isEnabled = !state.isLoading
        binding.textDndPermission.text =
            getString(
                if (state.isDndAccessGranted) R.string.game_booster_permission_granted
                else R.string.game_booster_permission_required,
            )
        binding.textCallPermission.text =
            getString(
                if (state.isCallScreeningRoleHeld) R.string.game_booster_permission_granted
                else R.string.game_booster_permission_required,
            )
        isRenderingState = false
    }

    private fun handleEvent(event: GameBoosterEvent) {
        when (event) {
            GameBoosterEvent.RequestDndAccess -> {
                // Android grants DND access from a dedicated system settings screen.
                dndAccessLauncher.launch(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            }
            GameBoosterEvent.RequestCallScreeningRole -> {
                // Call screening is granted as a system role, not as a runtime permission.
                val roleManager = requireContext().getSystemService(RoleManager::class.java)
                if (roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                    callScreeningRoleLauncher.launch(
                        roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING),
                    )
                } else {
                    Snackbar.make(
                        binding.root,
                        R.string.game_booster_call_role_unavailable,
                        Snackbar.LENGTH_LONG,
                    ).show()
                }
            }
            is GameBoosterEvent.ShowMessage -> {
                Snackbar.make(binding.root, event.messageRes, Snackbar.LENGTH_LONG).show()
            }
        }
    }

    private fun renderRamBoostState(state: BoostState) {
        val isBoosting = state == BoostState.Boosting
        binding.buttonBoostNow.isEnabled = !isBoosting
        binding.ramBoostProgress.visibility = if (isBoosting) View.VISIBLE else View.GONE
        binding.textRamBoostResult.visibility =
            if (state is BoostState.Success) View.VISIBLE else View.GONE

        if (state is BoostState.Success) {
            binding.textRamBoostResult.text =
                getString(R.string.game_booster_ram_success, state.freedRamMb)
        }
    }

    private companion object {
        val DEFAULT_RAM_WHITELIST = listOf("com.discord", "com.spotify.music")
    }
}
