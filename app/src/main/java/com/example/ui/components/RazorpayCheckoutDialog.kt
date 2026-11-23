package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.AppTimeAndCurrency
import com.example.data.repository.CreatedSubscriptionOrder
import com.example.ui.theme.BrandCobalt
import com.example.ui.theme.SignalEmerald
import org.json.JSONObject

private class RazorpayJsBridge(
  private val onSuccess: (paymentId: String, orderId: String, signature: String) -> Unit,
  private val onError: (String) -> Unit,
  private val onDismissed: () -> Unit
) {
  private val mainHandler = Handler(Looper.getMainLooper())

  @JavascriptInterface
  fun onPaymentSuccess(razorpayPaymentId: String?, razorpayOrderId: String?, razorpaySignature: String?) {
    mainHandler.post {
      val payId = razorpayPaymentId.orEmpty().trim()
      val ordId = razorpayOrderId.orEmpty().trim()
      val sig = razorpaySignature.orEmpty().trim()
      if (payId.isNotEmpty() && ordId.isNotEmpty() && sig.isNotEmpty()) {
        onSuccess(payId, ordId, sig)
      } else {
        onError("Incomplete Razorpay payment response received.")
      }
    }
  }

  @JavascriptInterface
  fun onPaymentError(code: String?, description: String?) {
    mainHandler.post {
      val msg = description?.takeIf { it.isNotBlank() }
        ?: code?.takeIf { it.isNotBlank() }
        ?: "Razorpay payment failed."
      onError(msg)
    }
  }

  @JavascriptInterface
  fun onPaymentDismissed() {
    mainHandler.post {
      onDismissed()
    }
  }
}

/**
 * Hosts Razorpay Standard Checkout (`https://checkout.razorpay.com/v1/checkout.js`) inside a
 * Material 3 full-screen dialog, handling UPI app handoffs (`upi://`, `tez://`, `phonepe://`,
 * `paytmmp://`) and returning the cryptographically signed callback directly to Firebase Cloud
 * Functions (`verifySubscriptionPayment`).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun RazorpayCheckoutDialog(
  order: CreatedSubscriptionOrder,
  driverNameFallback: String,
  driverPhoneFallback: String,
  onPaymentAuthorized: (razorpayPaymentId: String, razorpayOrderId: String, razorpaySignature: String) -> Unit,
  onPaymentFailed: (String) -> Unit,
  onDismiss: () -> Unit
) {
  val latestSuccess by rememberUpdatedState(onPaymentAuthorized)
  val latestFailed by rememberUpdatedState(onPaymentFailed)
  val latestDismiss by rememberUpdatedState(onDismiss)

  val hasValidKey = remember(order.razorpayKeyId) {
    order.razorpayKeyId.isNotBlank() && !order.razorpayKeyId.contains("YOUR_", ignoreCase = true)
  }

  var isLoadingPage by remember { mutableStateOf(true) }
  var loadError by remember { mutableStateOf<String?>(null) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }

  val checkoutHtml = remember(order, driverNameFallback, driverPhoneFallback) {
    buildRazorpayCheckoutHtml(
      order = order,
      driverName = order.driverName.ifBlank { driverNameFallback },
      driverPhone = order.driverPhone.ifBlank { driverPhoneFallback }
    )
  }

  DisposableEffect(Unit) {
    onDispose {
      webViewRef?.apply {
        removeJavascriptInterface("AndroidRazorpayBridge")
        stopLoading()
        destroy()
      }
      webViewRef = null
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(
      usePlatformDefaultWidth = false,
      dismissOnBackPress = true,
      dismissOnClickOutside = false
    )
  ) {
    Surface(
      modifier = Modifier.fillMaxSize().testTag("razorpay_checkout_dialog"),
      color = MaterialTheme.colorScheme.background
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Default.Lock,
              contentDescription = "Secured by Razorpay",
              tint = SignalEmerald,
              modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
              Text(
                text = "Razorpay Checkout",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
              )
              Text(
                text = "${AppTimeAndCurrency.formatInr(order.amountInr)} • Order ${order.gatewayOrderId}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.testTag("close_razorpay_checkout_button")
          ) {
            Icon(Icons.Default.Close, contentDescription = "Close Razorpay Checkout")
          }
        }
        HorizontalDivider()

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          if (!hasValidKey) {
            Column(
              modifier = Modifier.fillMaxSize().padding(24.dp),
              verticalArrangement = Arrangement.Center,
              horizontalAlignment = Alignment.CenterHorizontally
            ) {
              Text(
                text = "Razorpay Key ID Not Configured",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error
              )
              Text(
                text = "Add RAZORPAY_KEY_ID in AI Studio Secrets (and RAZORPAY_KEY_ID / RAZORPAY_KEY_SECRET on Firebase Cloud Functions) to launch Razorpay Checkout.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
              )
              Button(onClick = onDismiss) {
                Text("Close")
              }
            }
          } else {
            AndroidView(
              modifier = Modifier.fillMaxSize(),
              factory = { context ->
                WebView(context).apply {
                  layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                  )
                  settings.javaScriptEnabled = true
                  settings.domStorageEnabled = true
                  settings.javaScriptCanOpenWindowsAutomatically = true
                  settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                  settings.useWideViewPort = true
                  settings.loadWithOverviewMode = true

                  addJavascriptInterface(
                    RazorpayJsBridge(
                      onSuccess = { payId, ordId, sig -> latestSuccess(payId, ordId, sig) },
                      onError = { err -> latestFailed(err) },
                      onDismissed = { latestDismiss() }
                    ),
                    "AndroidRazorpayBridge"
                  )

                  webChromeClient = WebChromeClient()
                  webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                      isLoadingPage = false
                    }

                    override fun onReceivedError(
                      view: WebView?,
                      request: WebResourceRequest?,
                      error: WebResourceError?
                    ) {
                      if (request?.isForMainFrame == true) {
                        isLoadingPage = false
                        loadError = error?.description?.toString()
                          ?: "Unable to load Razorpay Checkout. Check your internet connection."
                      }
                    }

                    override fun shouldOverrideUrlLoading(
                      view: WebView?,
                      request: WebResourceRequest?
                    ): Boolean {
                      val uri = request?.url ?: return false
                      val scheme = uri.scheme?.lowercase().orEmpty()
                      if (scheme == "http" || scheme == "https") {
                        return false
                      }
                      return launchExternalPaymentIntent(context, uri)
                    }
                  }

                  webViewRef = this
                  loadDataWithBaseURL(
                    "https://checkout.razorpay.com",
                    checkoutHtml,
                    "text/html",
                    "UTF-8",
                    null
                  )
                }
              }
            )

            if (isLoadingPage) {
              Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
              ) {
                CircularProgressIndicator(color = BrandCobalt)
                Text(
                  text = "Opening Razorpay secure payment...",
                  style = MaterialTheme.typography.bodyMedium
                )
              }
            }

            loadError?.let { err ->
              Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
              ) {
                Column(
                  modifier = Modifier.fillMaxSize().padding(24.dp),
                  verticalArrangement = Arrangement.Center,
                  horizontalAlignment = Alignment.CenterHorizontally
                ) {
                  Text(
                    text = "Checkout Failed to Load",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                  )
                  Text(
                    text = err,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
                  )
                  Button(onClick = onDismiss) {
                    Text("Close")
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

private fun launchExternalPaymentIntent(context: android.content.Context, uri: Uri): Boolean {
  return try {
    val intent = if (uri.scheme.equals("intent", ignoreCase = true)) {
      Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
    } else {
      Intent(Intent.ACTION_VIEW, uri)
    }
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
    true
  } catch (_: Exception) {
    // No matching UPI app installed; stay in checkout so user can pick another payment method
    true
  }
}

private fun buildRazorpayCheckoutHtml(
  order: CreatedSubscriptionOrder,
  driverName: String,
  driverPhone: String
): String {
  val prefill = JSONObject().apply {
    if (driverName.isNotBlank()) put("name", driverName)
    if (driverPhone.isNotBlank()) put("contact", driverPhone)
  }
  val theme = JSONObject().apply {
    put("color", "#006994")
  }
  val retry = JSONObject().apply {
    put("enabled", true)
    put("max_count", 2)
  }
  val optionsJson = JSONObject().apply {
    put("key", order.razorpayKeyId)
    put("amount", order.amountPaise)
    put("currency", order.currency.ifBlank { "INR" })
    put("name", "B RIDES")
    put("description", order.planDescription.ifBlank { "B RIDES Driver Subscription" })
    put("order_id", order.gatewayOrderId)
    put("prefill", prefill)
    put("theme", theme)
    put("retry", retry)
  }.toString()

  return """
    <!DOCTYPE html>
    <html lang="en">
    <head>
      <meta charset="utf-8" />
      <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
      <title>B RIDES Razorpay Checkout</title>
      <style>
        body {
          margin: 0;
          padding: 24px;
          font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
          background: #F3FAFD;
          color: #072230;
          display: flex;
          flex-direction: column;
          align-items: center;
          justify-content: center;
          min-height: 100vh;
          box-sizing: border-box;
          text-align: center;
        }
        .card {
          background: #FFFFFF;
          border-radius: 16px;
          padding: 24px;
          max-width: 360px;
          width: 100%;
          box-shadow: 0 4px 20px rgba(0, 105, 148, 0.12);
        }
        .btn {
          margin-top: 16px;
          width: 100%;
          padding: 14px 16px;
          border: none;
          border-radius: 10px;
          background: #006994;
          color: #FFFFFF;
          font-size: 16px;
          font-weight: 600;
          cursor: pointer;
        }
        p { color: #426678; font-size: 14px; }
      </style>
    </head>
    <body>
      <div class="card">
        <h3>B RIDES Subscription</h3>
        <p id="status">Launching Razorpay secure checkout...</p>
        <button class="btn" id="retryBtn" style="display:none;" onclick="openCheckout()">Pay with Razorpay</button>
      </div>
      <script src="https://checkout.razorpay.com/v1/checkout.js"></script>
      <script>
        var baseOptions = $optionsJson;
        function openCheckout() {
          if (typeof Razorpay === "undefined") {
            document.getElementById("status").innerText = "Unable to load Razorpay Checkout script. Check your internet connection.";
            document.getElementById("retryBtn").style.display = "block";
            return;
          }
          var options = Object.assign({}, baseOptions, {
            handler: function(response) {
              document.getElementById("status").innerText = "Payment authorized! Verifying with B RIDES server...";
              AndroidRazorpayBridge.onPaymentSuccess(
                response.razorpay_payment_id || "",
                response.razorpay_order_id || "",
                response.razorpay_signature || ""
              );
            },
            modal: {
              ondismiss: function() {
                AndroidRazorpayBridge.onPaymentDismissed();
              }
            }
          });
          var rzp = new Razorpay(options);
          rzp.on("payment.failed", function(response) {
            var err = (response && response.error) || {};
            AndroidRazorpayBridge.onPaymentError(err.code || "PAYMENT_FAILED", err.description || "Payment failed");
          });
          rzp.open();
        }
        window.addEventListener("load", function() {
          setTimeout(openCheckout, 150);
        });
      </script>
    </body>
    </html>
  """.trimIndent()
}
