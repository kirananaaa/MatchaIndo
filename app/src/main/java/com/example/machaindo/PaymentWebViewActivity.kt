package com.example.machaindo

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.example.machaindo.data.remote.RetrofitClient
import com.example.machaindo.databinding.ActivityPaymentWebViewBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class PaymentWebViewActivity : ComponentActivity() {

    private lateinit var binding: ActivityPaymentWebViewBinding
    private var pollingJob: Job? = null
    private var orderId: String? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPaymentWebViewBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val redirectUrl = intent.getStringExtra(EXTRA_REDIRECT_URL)
        orderId = intent.getStringExtra(EXTRA_ORDER_ID)

        binding.toolbar.setNavigationOnClickListener {
            finish()
        }

        if (redirectUrl.isNullOrEmpty() || orderId.isNullOrEmpty()) {
            Toast.makeText(this, "URL Pembayaran tidak valid", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setupWebView(redirectUrl)
        startPaymentStatusPolling(orderId!!)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView(url: String) {
        binding.webViewPayment.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            databaseEnabled = true
        }

        binding.webViewPayment.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                binding.progressLoading.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
            }
        }

        binding.webViewPayment.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return false
            }
        }

        binding.webViewPayment.loadUrl(url)
    }

    private fun startPaymentStatusPolling(orderId: String) {
        pollingJob = lifecycleScope.launch {
            while (isActive) {
                delay(3000)
                try {
                    val response = RetrofitClient.api.getPaymentStatus(orderId)
                    if (response.data.paymentStatus.equals("paid", ignoreCase = true)) {
                        Toast.makeText(this@PaymentWebViewActivity, "Pembayaran QRIS Berhasil!", Toast.LENGTH_LONG).show()
                        setResult(Activity.RESULT_OK)
                        finish()
                        break
                    }
                } catch (_: Exception) {
                    // Abaikan error jaringan sementara saat polling
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        pollingJob?.cancel()
    }

    companion object {
        const val EXTRA_REDIRECT_URL = "extra_redirect_url"
        const val EXTRA_ORDER_ID = "extra_order_id"
    }
}

