package pion.tech.pionbase.util

import android.content.Intent
import androidx.activity.result.ActivityResultLauncher
import androidx.fragment.app.Fragment
import com.pion.libads.adhelper.blockNextAppResume
import pion.tech.pionbase.R
import pion.tech.pionbase.base.doActionWhenStop

fun Fragment.requestPermissionInSetting(
    launcher: ActivityResultLauncher<Intent>,
    intent: Intent,
) {
    doActionWhenStop {
        blockNextAppResume()
    }
    runCatching {
        launcher.launch(intent)
    }.onFailure {
        displayToast(R.string.something_error)
    }
}
