package pion.tech.pionbase.feature.home.bottomSheet

import android.os.Bundle
import dagger.hilt.android.AndroidEntryPoint
import pion.tech.pionbase.base.BaseBottomSheetDialogFragment
import pion.tech.pionbase.databinding.BottomSheetDemoBinding

@AndroidEntryPoint
class DemoBottomSheet : BaseBottomSheetDialogFragment<BottomSheetDemoBinding>(BottomSheetDemoBinding::inflate) {
    override fun initView(savedInstanceState: Bundle?) {
        super.initView(savedInstanceState)
    }

    override fun initData(savedInstanceState: Bundle?) {
        super.initData(savedInstanceState)
    }
}
