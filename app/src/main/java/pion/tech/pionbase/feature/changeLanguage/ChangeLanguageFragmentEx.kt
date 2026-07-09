package pion.tech.pionbase.feature.changeLanguage

import android.animation.Animator
import android.animation.ValueAnimator
import android.view.animation.LinearInterpolator
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import pion.tech.pionbase.R
import pion.tech.pionbase.base.launchMain
import pion.tech.pionbase.util.AppRemoteConfig
import pion.tech.pionbase.util.OnboardAds
import pion.tech.pionbase.util.OnboardFullAds
import timber.log.Timber
import kotlin.coroutines.resume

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
