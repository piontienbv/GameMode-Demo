package pion.tech.pionbase.feature.gamevpn.presentation

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pion.tech.pionbase.R
import pion.tech.pionbase.databinding.FragmentGameVpnBoostDetailBinding
import pion.tech.pionbase.databinding.FragmentGameVpnConnectionDetailsBinding
import pion.tech.pionbase.databinding.FragmentGameVpnDiagnosticsBinding
import pion.tech.pionbase.databinding.FragmentGameVpnListBinding
import pion.tech.pionbase.databinding.FragmentGameVpnServerSelectionBinding
import pion.tech.pionbase.feature.gamevpn.adapter.EdgeNodeAdapter
import pion.tech.pionbase.feature.gamevpn.adapter.GameAppAdapter
import pion.tech.pionbase.feature.gamevpn.model.BoostState
import pion.tech.pionbase.feature.gamevpn.model.NetworkMetrics
import pion.tech.pionbase.feature.gamevpn.vpn.VpnPermissionIntentFactory

@AndroidEntryPoint
class GameVpnListFragment : Fragment() {
    private var _binding: FragmentGameVpnListBinding? = null
    private val binding get() = checkNotNull(_binding)
    private val viewModel by activityViewModels<GameVpnViewModel>()
    private val adapter = GameAppAdapter { viewModel.onAction(GameVpnAction.SelectGame(it)) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?) =
        FragmentGameVpnListBinding.inflate(inflater, container, false).also { _binding = it }.root

    override fun onViewCreated(view: View, state: Bundle?) {
        binding.rvGames.adapter = adapter
        binding.etSearch.addTextChangedListener(SimpleTextWatcher { viewModel.onAction(GameVpnAction.Search(it)) })
        binding.btnAddApp.setOnClickListener { Toast.makeText(requireContext(), "Launcher apps are included below", Toast.LENGTH_SHORT).show() }
        collectState { ui -> adapter.submitList(ui.filteredGames); binding.tvDemoBadge.isVisible = ui.demoData }
        collectEvents { event ->
            when (event) {
                GameVpnEvent.NavigateBoostDetail -> findNavController().navigate(R.id.action_gameVpnListFragment_to_gameVpnBoostDetailFragment)
                is GameVpnEvent.ShowMessage -> toast(event.message)
                else -> Unit
            }
        }
    }
    override fun onDestroyView() { _binding = null; super.onDestroyView() }
}

@AndroidEntryPoint
class GameVpnBoostDetailFragment : Fragment() {
    private var _binding: FragmentGameVpnBoostDetailBinding? = null
    private val binding get() = checkNotNull(_binding)
    private val viewModel by activityViewModels<GameVpnViewModel>()
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?) =
        FragmentGameVpnBoostDetailBinding.inflate(inflater, container, false).also { _binding = it }.root
    override fun onViewCreated(view: View, state: Bundle?) {
        binding.btnMeasure.setOnClickListener { viewModel.onAction(GameVpnAction.MeasureRoutes) }
        collectState { ui ->
            binding.tvTitle.text = "Boost ${ui.selectedGame?.displayName.orEmpty()}"
            binding.tvDemoBadge.isVisible = ui.demoData
            binding.progress.isVisible = ui.boostState is BoostState.MeasuringDirect
            binding.btnMeasure.isEnabled = ui.boostState !is BoostState.MeasuringDirect
        }
        collectEvents { event ->
            when (event) {
                GameVpnEvent.NavigateServerSelection -> findNavController().navigate(R.id.action_gameVpnBoostDetailFragment_to_gameVpnServerSelectionFragment)
                is GameVpnEvent.ShowMessage -> toast(event.message)
                else -> Unit
            }
        }
    }
    override fun onDestroyView() { _binding = null; super.onDestroyView() }
}

@AndroidEntryPoint
class GameVpnServerSelectionFragment : Fragment() {
    private var _binding: FragmentGameVpnServerSelectionBinding? = null
    private val binding get() = checkNotNull(_binding)
    private val viewModel by activityViewModels<GameVpnViewModel>()
    private val adapter = EdgeNodeAdapter { measurement -> viewModel.onAction(GameVpnAction.SelectNode(measurement.node)) }
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.onAction(GameVpnAction.PermissionResult(it.resultCode == Activity.RESULT_OK))
    }
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?) =
        FragmentGameVpnServerSelectionBinding.inflate(inflater, container, false).also { _binding = it }.root
    override fun onViewCreated(view: View, state: Bundle?) {
        binding.rvNodes.adapter = adapter
        binding.btnConnect.setOnClickListener { viewModel.onAction(GameVpnAction.Connect) }
        collectState { ui ->
            adapter.submitList(ui.recommendation?.measurements.orEmpty())
            adapter.selectedNodeId = ui.selectedNode?.id
            binding.tvDemoBadge.isVisible = ui.demoData
            binding.btnConnect.isEnabled = ui.selectedNode != null && ui.boostState !is BoostState.Connecting && ui.boostState !is BoostState.CreatingSession
        }
        collectEvents { event ->
            when (event) {
                GameVpnEvent.RequestVpnPermission -> {
                    val intent = VpnPermissionIntentFactory.create(requireContext())
                    if (intent == null) viewModel.onAction(GameVpnAction.PermissionResult(true)) else permissionLauncher.launch(intent)
                }
                GameVpnEvent.NavigateConnectionDetails -> findNavController().navigate(R.id.action_gameVpnServerSelectionFragment_to_gameVpnConnectionDetailsFragment)
                is GameVpnEvent.ShowMessage -> toast(event.message)
                else -> Unit
            }
        }
    }
    override fun onDestroyView() { _binding = null; super.onDestroyView() }
}

@AndroidEntryPoint
class GameVpnConnectionDetailsFragment : Fragment() {
    private var _binding: FragmentGameVpnConnectionDetailsBinding? = null
    private val binding get() = checkNotNull(_binding)
    private val viewModel by activityViewModels<GameVpnViewModel>()
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?) =
        FragmentGameVpnConnectionDetailsBinding.inflate(inflater, container, false).also { _binding = it }.root
    override fun onViewCreated(view: View, state: Bundle?) {
        binding.btnStartGame.setOnClickListener { viewModel.onAction(GameVpnAction.StartGame) }
        binding.btnDiagnostics.setOnClickListener { viewModel.onAction(GameVpnAction.OpenDiagnostics) }
        binding.btnDisconnect.setOnClickListener {
            AlertDialog.Builder(requireContext()).setMessage("Disconnect Game VPN?")
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Disconnect") { _, _ -> viewModel.onAction(GameVpnAction.Disconnect) }.show()
        }
        collectState(::render)
        collectEvents { event ->
            when (event) {
                GameVpnEvent.NavigateDiagnostics -> findNavController().navigate(R.id.action_gameVpnConnectionDetailsFragment_to_gameVpnDiagnosticsFragment)
                is GameVpnEvent.LaunchGame -> launchGame(event.packageName)
                is GameVpnEvent.ShowMessage -> toast(event.message)
                else -> Unit
            }
        }
    }
    private fun render(ui: GameVpnUiState) {
        val connected = ui.boostState as? BoostState.Connected
        binding.tvDemoBadge.isVisible = ui.demoData
        binding.tvStatus.text = when (ui.boostState) {
            is BoostState.Connected -> "Connected"
            BoostState.Reconnecting -> "Reconnecting"
            BoostState.Disconnecting -> "Disconnecting"
            is BoostState.Failed -> "Connection failed: ${ui.boostState.reason}"
            else -> "Connecting"
        }
        binding.tvServer.text = "Server: ${ui.selectedNode?.displayName.orEmpty()}"
        binding.tvBefore.text = metricsText("Latency to accelerator", connected?.session?.before)
        binding.tvAfter.text = metricsText("Tunnel latency", connected?.session?.after)
        binding.tvVerdict.text = "Result: ${connected?.comparison?.verdict ?: "Measuring"}"
        binding.btnStartGame.isEnabled = connected != null
    }
    private fun launchGame(packageName: String) {
        val intent = requireContext().packageManager.getLaunchIntentForPackage(packageName)
        if (intent == null) toast("Game is not installed") else startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    override fun onDestroyView() { _binding = null; super.onDestroyView() }
}

@AndroidEntryPoint
class GameVpnDiagnosticsFragment : Fragment() {
    private var _binding: FragmentGameVpnDiagnosticsBinding? = null
    private val binding get() = checkNotNull(_binding)
    private val viewModel by activityViewModels<GameVpnViewModel>()
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?) =
        FragmentGameVpnDiagnosticsBinding.inflate(inflater, container, false).also { _binding = it }.root
    override fun onViewCreated(view: View, state: Bundle?) {
        collectState { ui -> binding.tvDemoBadge.isVisible = ui.demoData }
    }
    override fun onDestroyView() { _binding = null; super.onDestroyView() }
}

private fun Fragment.collectState(block: (GameVpnUiState) -> Unit) {
    val viewModel by activityViewModels<GameVpnViewModel>()
    viewLifecycleOwner.lifecycleScope.launch {
        viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.state.collect(block) }
    }
}

private fun Fragment.collectEvents(block: suspend (GameVpnEvent) -> Unit) {
    val viewModel by activityViewModels<GameVpnViewModel>()
    viewLifecycleOwner.lifecycleScope.launch {
        viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.events.collect(block) }
    }
}

private fun Fragment.toast(message: String) = Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()

private fun metricsText(label: String, metrics: NetworkMetrics?): String =
    "$label: ${metrics?.medianRttMs?.toInt() ?: "—"} ms · Jitter ${metrics?.jitterMs?.toInt() ?: "—"} ms · Loss ${metrics?.let { (it.lossRatio * 100).toInt() } ?: "—"}%"

private class SimpleTextWatcher(private val after: (String) -> Unit) : TextWatcher {
    override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
    override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit
    override fun afterTextChanged(text: Editable?) = after(text?.toString().orEmpty())
}
