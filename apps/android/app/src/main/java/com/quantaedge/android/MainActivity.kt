package com.quantaedge.android

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import com.quantaedge.android.data.ApiClient
import com.quantaedge.android.data.NotificationPushRegistration
import com.quantaedge.android.ui.QuantaEdgeApp
import com.quantaedge.android.ui.QuantaEdgeTheme
import com.razorpay.Checkout
import com.razorpay.PaymentData
import com.razorpay.PaymentResultWithDataListener
import org.json.JSONObject

class MainActivity : ComponentActivity(), PaymentResultWithDataListener, RazorpayCourseCheckoutHost {
    private val incomingLaunchIntent = mutableStateOf<Intent?>(null)
    private lateinit var themeController: com.quantaedge.android.ui.QuantaEdgeThemeController
    private var pendingCourseOrderId: String? = null
    private var pendingCourseResult: ((CourseCheckoutResult) -> Unit)? = null

    private fun checkoutPrefs() = applicationContext.getSharedPreferences("qe_pending_checkout", MODE_PRIVATE)

    override fun launchCourseCheckout(order: JSONObject, onResult: (CourseCheckoutResult) -> Unit) {
        val orderId = order.optString("orderId").trim()
        val localOrderId = order.optLong("localOrderId", 0L)
        val keyId = order.optString("keyId").trim()
        val amount = order.optLong("amount", 0L)
        val currency = order.optString("currency", "INR").trim().uppercase()
        if (!orderId.matches(Regex("order_[A-Za-z0-9]+")) || localOrderId <= 0L ||
            keyId.isBlank() || amount <= 0L || currency != "INR") {
            onResult(CourseCheckoutResult(userMessage = "Checkout could not be started. Please try again."))
            return
        }
        try {
            val checkout = Checkout().apply { setKeyID(keyId) }
            val identityPreferences = applicationContext.getSharedPreferences("qe_preferences", 0)
            val resolvedTenantName = identityPreferences.getString("institutionDisplayName", null)
                ?.takeIf {
                    !identityPreferences.getString("institutionCode", null).isNullOrBlank() &&
                    identityPreferences.getLong("institutionBrandingVersion", 0L) > 0L &&
                    it.isNotBlank()
                }
            val checkoutName = if (BuildConfig.IS_TENANT_BRANDED) {
                BuildConfig.INSTITUTION_DISPLAY_NAME
            } else {
                resolvedTenantName ?: "QuantaEdge"
            }
            val options = JSONObject().apply {
                put("key", keyId)
                put("order_id", orderId)
                put("currency", currency)
                put("amount", amount)
                put("name", checkoutName)
                put("description", order.optString("description", "Course access"))
                put("theme", JSONObject().put("color", themeController.checkoutAccentColor()))
            }
            pendingCourseOrderId = orderId
            pendingCourseResult = onResult
            checkoutPrefs().edit().putString("pendingOrderId", orderId).apply()
            Checkout.preload(applicationContext)
            checkout.open(this, options)
        } catch (_: Exception) {
            pendingCourseOrderId = null
            pendingCourseResult = null
            checkoutPrefs().edit().remove("pendingOrderId").apply()
            onResult(CourseCheckoutResult(userMessage = "The payment window could not be opened. Please retry."))
        }
    }

    override fun onPaymentSuccess(razorpayPaymentId: String?, paymentData: PaymentData?) {
        val expectedOrderId = pendingCourseOrderId ?: checkoutPrefs().getString("pendingOrderId", null)
        val callback = pendingCourseResult
        pendingCourseOrderId = null
        pendingCourseResult = null
        checkoutPrefs().edit().remove("pendingOrderId").apply()
        val returnedOrderId = paymentData?.orderId.orEmpty()
        val result = if (expectedOrderId.isNullOrBlank() || returnedOrderId != expectedOrderId) {
            CourseCheckoutResult(userMessage = "The payment confirmation did not match this course order. Please contact support if money was deducted.")
        } else {
            CourseCheckoutResult(
                paymentId = razorpayPaymentId,
                orderId = returnedOrderId,
                signature = paymentData?.signature
            )
        }
        if (callback != null) {
            callback(result)
        } else {
            // Activity was recreated during Razorpay UI; persist result for reconciliation.
            checkoutPrefs().edit()
                .putString("reconcileOrderId", result.orderId)
                .putString("reconcilePaymentId", result.paymentId)
                .putString("reconcileSignature", result.signature)
                .putString("reconcileMessage", result.userMessage)
                .apply()
        }
    }

    override fun onPaymentError(code: Int, description: String?, paymentData: PaymentData?) {
        val callback = pendingCourseResult
        pendingCourseOrderId = null
        pendingCourseResult = null
        checkoutPrefs().edit().remove("pendingOrderId").apply()
        callback?.invoke(CourseCheckoutResult(userMessage = "The payment window closed or payment failed. Checking the saved order before another payment."))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingCourseOrderId?.let { outState.putString("pendingCourseOrderId", it) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingLaunchIntent.value = intent
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingCourseOrderId = savedInstanceState?.getString("pendingCourseOrderId")
            ?: checkoutPrefs().getString("pendingOrderId", null)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        incomingLaunchIntent.value = intent
        ApiClient.initialize(applicationContext)
        NotificationPushRegistration.ensureNotificationChannel(applicationContext)
        themeController = com.quantaedge.android.ui.QuantaEdgeThemeController(applicationContext)
        setContent { QuantaEdgeTheme(themeController) { QuantaEdgeApp(incomingLaunchIntent.value) } }
    }
}
