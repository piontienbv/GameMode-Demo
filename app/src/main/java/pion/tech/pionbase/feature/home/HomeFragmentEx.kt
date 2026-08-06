package pion.tech.pionbase.feature.home

import pion.tech.pionbase.R
import pion.tech.pionbase.feature.home.dialog.DemoDialog
import pion.tech.pionbase.feature.home.dialog.ExitAppDialog
import pion.tech.pionbase.util.setPreventDoubleClick
import pion.tech.pionbase.util.setPreventDoubleClickScaleView

fun HomeFragment.initView() {
    adapter.setListener(this)
    binding.rvMain.adapter = adapter
}

fun HomeFragment.onBackEvent() {
    onSystemBack {
        backEvent()
    }
}

fun HomeFragment.backEvent() {
    val dialog = ExitAppDialog()
    dialog.show(childFragmentManager)
}

fun HomeFragment.settingEvent() {
    binding.btnSetting.setPreventDoubleClickScaleView {
        navigator.navigateTo(R.id.action_homeFragment_to_settingFragment)
    }
}

fun HomeFragment.gameBoosterEvent() {
    binding.btnGameBooster.setPreventDoubleClickScaleView {
        navigator.navigateTo(R.id.action_homeFragment_to_gameBoosterFragment)
    }
}

fun HomeFragment.gameVpnEvent() {
    binding.btnGameVpn.setPreventDoubleClickScaleView {
        navigator.navigateTo(R.id.action_homeFragment_to_gameVpnListFragment)
    }
}

fun HomeFragment.gfxToolEvent() {
    binding.btnGfxTool.setPreventDoubleClickScaleView {
        navigator.navigateTo(R.id.action_homeFragment_to_gfxDashboardFragment)
    }
}

fun HomeFragment.showDemoDialogEvent() {
    binding.btnShowDialog.setPreventDoubleClick {
        val dialog = DemoDialog.newInstance("Demo Dialog")
        dialog.setListener(this)
        dialog.show(childFragmentManager)
    }
}
