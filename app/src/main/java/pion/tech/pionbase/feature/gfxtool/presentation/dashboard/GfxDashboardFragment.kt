package pion.tech.pionbase.feature.gfxtool.presentation.dashboard

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pion.tech.pionbase.R
import pion.tech.pionbase.base.BaseFragment
import pion.tech.pionbase.databinding.FragmentGfxDashboardBinding
import pion.tech.pionbase.feature.gfxtool.data.storage.saf.SafIntentFactory
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import pion.tech.pionbase.feature.gfxtool.domain.model.StorageAccess
import rikka.shizuku.Shizuku
import javax.inject.Inject
import androidx.core.net.toUri

@AndroidEntryPoint
class GfxDashboardFragment :
    BaseFragment<FragmentGfxDashboardBinding, GfxDashboardViewModel>(
        FragmentGfxDashboardBinding::inflate,
        GfxDashboardViewModel::class,
    ) {
    @Inject
    lateinit var safIntentFactory: SafIntentFactory

    private var rendering = false

    private val safLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            val uri = data?.data
            if (result.resultCode == android.app.Activity.RESULT_OK && uri != null) {
                viewModel.onIntent(
                    GfxDashboardIntent.SafResult(
                        uri = uri.toString(),
                        flags = data.flags,
                    ),
                )
            } else {
                viewModel.onIntent(GfxDashboardIntent.SafCancelled)
            }
        }

    private val shizukuPermissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == SHIZUKU_PERMISSION_REQUEST) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    viewModel.onIntent(GfxDashboardIntent.ShizukuPermissionResult)
                } else {
                    Snackbar.make(binding.root, R.string.gfx_shizuku_permission_denied, Snackbar.LENGTH_LONG).show()
                }
            }
        }

    override fun init(view: View) {
        binding.toolbar.setNavigationOnClickListener { navigator.navigateUp() }
        binding.gameSpinner.adapter =
            ArrayAdapter(
                requireContext(),
                android.R.layout.simple_spinner_dropdown_item,
                GameId.entries.map(GameId::displayName),
            )
        binding.gameSpinner.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    selected: View?,
                    position: Int,
                    id: Long,
                ) {
                    if (!rendering) {
                        viewModel.onIntent(GfxDashboardIntent.SelectGame(GameId.entries[position]))
                    }
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        binding.fpsGroup.setOnCheckedChangeListener { _, checkedId ->
            if (!rendering) {
                val fps =
                    when (checkedId) {
                        R.id.fps_90 -> 90
                        R.id.fps_120 -> 120
                        else -> 60
                    }
                viewModel.onIntent(GfxDashboardIntent.ChangeFps(fps))
            }
        }
        binding.shadowsSwitch.setOnCheckedChangeListener { _, checked ->
            if (!rendering) viewModel.onIntent(GfxDashboardIntent.ToggleShadows(checked))
        }
        binding.applyButton.setOnClickListener {
            viewModel.onIntent(GfxDashboardIntent.ApplySettings)
        }
        binding.restoreButton.setOnClickListener {
            viewModel.onIntent(GfxDashboardIntent.RestoreBackup)
        }
    }

    override fun subscribeObserver(view: View) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.state.collect(::render) }
                launch { viewModel.effects.collect(::handleEffect) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        viewModel.onIntent(GfxDashboardIntent.RefreshStorageAccess)
    }

    override fun onStop() {
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        super.onStop()
    }

    private fun render(state: GfxDashboardState) {
        rendering = true
        binding.gameSpinner.setSelection(GameId.entries.indexOf(state.selectedGame))
        binding.fpsGroup.check(
            when (state.fps) {
                90 -> R.id.fps_90
                120 -> R.id.fps_120
                else -> R.id.fps_60
            },
        )
        binding.shadowsSwitch.isChecked = state.shadowsEnabled
        binding.storageStatus.text =
            getString(
                when (state.storageAccess) {
                    is StorageAccess.Granted -> R.string.gfx_storage_granted
                    StorageAccess.FolderMissing -> R.string.gfx_folder_missing
                    StorageAccess.SafSelectionRequired -> R.string.gfx_storage_saf_required
                    StorageAccess.SafProviderRestricted -> R.string.gfx_storage_saf_restricted
                    StorageAccess.ShizukuNotInstalled -> R.string.gfx_shizuku_not_installed
                    StorageAccess.ShizukuServiceStopped -> R.string.gfx_shizuku_service_stopped
                    StorageAccess.ShizukuPermissionRequired -> R.string.gfx_shizuku_permission_required
                    StorageAccess.ShizukuPermissionDenied -> R.string.gfx_shizuku_permission_denied
                    StorageAccess.ShizukuFileAccessDenied ->
                        R.string.gfx_shizuku_file_access_denied
                    StorageAccess.Unavailable -> R.string.gfx_storage_unavailable
                },
            )
        binding.warningText.visibility =
            if (state.activeWarningMessageRes != null) View.VISIBLE else View.GONE
        state.activeWarningMessageRes?.let { binding.warningText.setText(it) }
        binding.progress.visibility = if (state.isLoading) View.VISIBLE else View.GONE
        binding.gameSpinner.isEnabled = !state.isLoading
        binding.fps60.isEnabled = !state.isLoading
        binding.fps90.isEnabled = !state.isLoading
        binding.fps120.isEnabled =
            !state.isLoading && state.selectedGame != GameId.PUBG_MOBILE
        binding.shadowsSwitch.isEnabled = !state.isLoading
        binding.applyButton.isEnabled = !state.isLoading
        binding.restoreButton.isEnabled = !state.isLoading
        rendering = false
    }

    private fun handleEffect(effect: GfxDashboardEffect) {
        when (effect) {
            is GfxDashboardEffect.ShowMessage ->
                Snackbar.make(binding.root, effect.messageRes, Snackbar.LENGTH_LONG).show()
            is GfxDashboardEffect.NavigateToSafPicker ->
                safLauncher.launch(safIntentFactory.create(effect.gameId))
            is GfxDashboardEffect.ShowAntiCheatRiskDialog ->
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.gfx_risk_title)
                    .setMessage(getString(R.string.gfx_risk_message, effect.gameName))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.gfx_risk_accept) { _, _ ->
                        viewModel.onIntent(GfxDashboardIntent.AcknowledgeRiskWarning)
                    }.show()
            is GfxDashboardEffect.ShowStorageFallbackDialog ->
                showStorageFallbackDialog(effect)
            is GfxDashboardEffect.PromptShizukuSetup -> showShizukuSetup(effect.access)
        }
    }

    private fun showStorageFallbackDialog(
        effect: GfxDashboardEffect.ShowStorageFallbackDialog,
    ) {
        val message =
            when (effect.reason) {
                SafFailureReason.CANCELLED_OR_RESTRICTED ->
                    R.string.gfx_saf_cancelled_or_restricted
                SafFailureReason.INVALID_GRANT -> R.string.gfx_saf_invalid_grant
                SafFailureReason.PROVIDER_RESTRICTED -> R.string.gfx_saf_provider_restricted
            }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.gfx_saf_fallback_title)
            .setMessage(getString(message, effect.gameName))
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                viewModel.onIntent(GfxDashboardIntent.DismissStorageFallback)
            }.setNeutralButton(R.string.gfx_retry_saf) { _, _ ->
                viewModel.onIntent(GfxDashboardIntent.RetrySaf)
            }.setPositiveButton(R.string.gfx_use_shizuku) { _, _ ->
                viewModel.onIntent(GfxDashboardIntent.UseShizuku)
            }.setOnCancelListener {
                viewModel.onIntent(GfxDashboardIntent.DismissStorageFallback)
            }.show()
    }

    private fun showShizukuSetup(access: StorageAccess) {
        if (access == StorageAccess.ShizukuPermissionRequired && Shizuku.pingBinder()) {
            Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST)
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.gfx_shizuku_title)
            .setMessage(
                when (access) {
                    StorageAccess.ShizukuNotInstalled -> R.string.gfx_shizuku_install_help
                    StorageAccess.ShizukuServiceStopped ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            R.string.gfx_shizuku_start_help
                        } else {
                            R.string.gfx_shizuku_start_help_legacy
                        }
                    StorageAccess.ShizukuPermissionDenied ->
                        R.string.gfx_shizuku_permission_denied_help
                    StorageAccess.ShizukuFileAccessDenied ->
                        R.string.gfx_shizuku_file_access_denied_help
                    else -> R.string.gfx_shizuku_unavailable
                },
            ).setNegativeButton(android.R.string.cancel) { _, _ ->
                viewModel.onIntent(GfxDashboardIntent.DismissStorageFallback)
            }
            .setPositiveButton(R.string.gfx_open_shizuku) { _, _ -> openShizuku() }
            .show()
    }

    private fun openShizuku() {
        val launchIntent =
            requireContext().packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
                ?: Intent(
                    Intent.ACTION_VIEW,
                    "https://shizuku.rikka.app/download/".toUri(),
                )
        try {
            startActivity(launchIntent)
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private companion object {
        const val SHIZUKU_PERMISSION_REQUEST = 9182
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    }
}
