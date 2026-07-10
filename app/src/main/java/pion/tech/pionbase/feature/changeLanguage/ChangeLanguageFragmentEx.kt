package pion.tech.pionbase.feature.changeLanguage

import android.animation.Animator
import android.animation.ValueAnimator
import android.view.animation.LinearInterpolator
import pion.tech.pionbase.R
import pion.tech.pionbase.util.AppRemoteConfig
fun ChangeLanguageFragment.initView() {
    onSystemBack {
    }
    startProgressAnimation()
}

fun ChangeLanguageFragment.startProgressAnimation() {
    progressAnimator =
        ValueAnimator.ofInt(0, 100).apply {
            duration = AppRemoteConfig.maxTimeShowChangeLanguageScreen
            interpolator = LinearInterpolator()
            addUpdateListener { animator ->
                runCatching {
                    val progress = animator.animatedValue as Int
                    binding.progressBar.progress = progress
                }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    goToNextScreen()
                }
            })

            start()
        }
}



fun ChangeLanguageFragment.goToNextScreen() {
    navigator.navigateTo(R.id.action_changeLanguageFragment_to_onboardFragment)
}

fun ChangeLanguageFragment.releaseAnimation() {
    progressAnimator?.cancel()
    progressAnimator = null
}
