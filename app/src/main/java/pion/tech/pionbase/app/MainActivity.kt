package pion.tech.pionbase.app

import android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
import android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
import android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
import android.content.Context.INPUT_METHOD_SERVICE
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import pion.tech.pionbase.R
import pion.tech.pionbase.base.firebaseAnalytics.FirebaseAnalyticsLogger
import pion.tech.pionbase.base.firebaseAnalytics.FirebaseEventNameSanitizer
import pion.tech.pionbase.base.lifecycleCallback.FragmentLifecycleCallbacksImpl
import pion.tech.pionbase.util.AppRemoteConfig
import pion.tech.pionbase.util.collectFlowOnView
import timber.log.Timber
import javax.inject.Inject
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat.getSystemService
import androidx.core.content.ContextCompat.startActivity
import com.bumptech.glide.Glide
import com.pion.libads.adhelper.initAds
import com.pion.libads.adhelper.initNativeAfterInterWithoutLoad
import com.pion.libads.adhelper.initPreloadInterstitial
import com.pion.libads.adhelper.isAdsReadyFlow
import com.pion.libads.adhelper.setAdPremium
import com.pion.libads.iap.SubscribeInterface
import com.pion.libads.iap.model.ProductModel
import com.pion.libads.iaphelper.getListAllProduct
import com.pion.libads.iaphelper.hasAnyPurchasedProduct
import com.pion.libads.iaphelper.resetIapInfo
import com.pion.libads.iaphelper.setIAPListener
import com.pion.libads.iaphelper.setMapIdAndBasePlan
import pion.tech.pionbase.util.Constant

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    private val commonViewModel: CommonViewModel by viewModels()

    @Inject
    lateinit var logger: FirebaseAnalyticsLogger


    companion object {
        private const val RESTART_DELAY_MS = 500L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        runCatching {
            enableEdgeToEdge()
        }
        supportFragmentManager.registerFragmentLifecycleCallbacks(
            FragmentLifecycleCallbacksImpl(),
            true
        )

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
        initPurchaseIap()
        setupNavigationLogging()
        subscribeObserver()
    }

    private fun subscribeObserver() {
    }

    private fun setupNavigationLogging() {
        val navHostFragment =
            supportFragmentManager
                .findFragmentById(R.id.fragmentContainerMain) as? NavHostFragment
                ?: return
        navHostFragment.navController.addOnDestinationChangedListener { _, destination, _ ->
            val screenName = destination.label?.toString() ?: return@addOnDestinationChangedListener
            val sanitizedName =
                FirebaseEventNameSanitizer.sanitize(screenName)
                    ?: return@addOnDestinationChangedListener
            logger.logEvent("${sanitizedName}_show")
            logger.logScreen("${sanitizedName}_view")
        }
    }

    private fun initPurchaseIap() {
        setIAPListener(
            object : SubscribeInterface {
                override fun subscribeSuccess(productModel: ProductModel) {
                    // set lai cac bien check
                    commonViewModel.setPremium(true)
                    resetIapInfo(
                        application = application,
                        onDone = {
                            Handler(Looper.getMainLooper()).postDelayed({
                                val intent =
                                    baseContext.packageManager.getLaunchIntentForPackage(
                                        baseContext.packageName,
                                    )
                                intent!!.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                startActivity(intent)
                            }, RESTART_DELAY_MS)
                        }
                    )
                }

                override fun subscribeError(errorCode: Int, error: String) {
                    Timber.e("Subscribe error: $error")
                }
            },
        )
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (ev?.action == MotionEvent.ACTION_DOWN) {
            hideKeyboardOnTouchOutsideEditText(ev)
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun hideKeyboardOnTouchOutsideEditText(ev: MotionEvent) {
        val view = currentFocus as? EditText ?: return
        val outRect = Rect()
        view.getGlobalVisibleRect(outRect)
        if (outRect.contains(ev.rawX.toInt(), ev.rawY.toInt())) return
        runCatching {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(currentFocus!!.windowToken, 0)
        }
        view.clearFocus()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)

        // 1. Luôn forward level cho Glide tự phân loại và tối ưu memory
        Glide.get(this).onTrimMemory(level)

        // 2. Chỉ xử lý logic nghiệp vụ riêng của app theo từng level nguy cấp
        when (level) {
            TRIM_MEMORY_UI_HIDDEN -> {
                // App vào background, không cần làm gì thêm với business data lúc này
            }

            TRIM_MEMORY_RUNNING_CRITICAL,
            TRIM_MEMORY_COMPLETE -> {
                // Hệ thống cạn RAM nặng, báo ViewModel giải phóng các data/cache không cần thiết
            }
        }
    }
}
