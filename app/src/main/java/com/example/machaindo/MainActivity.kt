package com.example.machaindo

import android.Manifest
import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import com.example.machaindo.data.local.PendingTransaction
import com.example.machaindo.data.local.TokenManager
import com.example.machaindo.data.local.TransactionDatabase
import com.example.machaindo.data.local.TransactionRecord
import com.example.machaindo.data.local.TransactionRepository
import com.example.machaindo.data.local.TransactionSyncRepository
import com.example.machaindo.data.local.TransactionSyncResult
import com.example.machaindo.data.model.DetailTransaksiRequest
import com.example.machaindo.data.model.CheckoutItem
import com.example.machaindo.data.model.CheckoutRequest
import com.example.machaindo.data.model.Menu
import com.example.machaindo.data.model.TransaksiRequest
import com.example.machaindo.util.TransactionEncryption
import com.example.machaindo.data.remote.RetrofitClient
import com.example.machaindo.databinding.ActivityMainBinding
import com.example.machaindo.ui.absensi.AbsensiActivity
import com.example.machaindo.ui.absensi.LokasiCabangActivity
import com.example.machaindo.ui.menu.MenuAdapter
import com.example.machaindo.ui.menu.MenuUiState
import com.example.machaindo.ui.menu.MenuViewModel
import com.example.machaindo.service.MyFirebaseMessagingService
import com.example.machaindo.ui.riwayat.RiwayatActivity
import com.example.machaindo.ui.stok.StokActivity
import com.google.android.material.chip.Chip
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private data class CheckoutCartItem(
    val menu: Menu,
    val cupId: Int,
    val cupName: String,
    val volumeMl: Int?,
    val unitPrice: Double,
    var quantity: Int = 1
)

private data class SyncProgressDialog(
    val dialog: AlertDialog,
    val progressBar: ProgressBar,
    val progressText: TextView
)

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: MenuViewModel by viewModels()
    private lateinit var adapter: MenuAdapter

    private var renderedCategories: List<String>? = null
    private val cartItems = mutableListOf<CheckoutCartItem>()

    private val notifPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            Log.d(TAG, "Izin notifikasi diberikan: $granted")
        }

    private val paymentLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                cartItems.clear()
                binding.layoutCart.isVisible = false
                updateCartUI()
                AlertDialog.Builder(this)
                    .setTitle("Pembayaran Berhasil!")
                    .setMessage("Pembayaran QRIS berhasil dan pesanan selesai.")
                    .setPositiveButton("Selesai", null)
                    .show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        TokenManager.init(this)
        TransactionSyncRepository.init(this)

        if (TokenManager.token.isNullOrEmpty() || TokenManager.idUser <= 0) {
            goToLogin()
            return
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        WindowCompat.getInsetsController(window, window.decorView)
            .isAppearanceLightStatusBars = true

        bindHeader()
        setupNotifications()

        adapter = MenuAdapter { menu ->
            addToCart(menu)
        }

        binding.rvMenu.layoutManager = GridLayoutManager(this, menuSpanCount())
        binding.rvMenu.adapter = adapter
        binding.btnLogout.setOnClickListener { confirmLogout() }
        binding.btnMapOsmHeader.setOnClickListener {
            startActivity(Intent(this, LokasiCabangActivity::class.java))
        }
        binding.btnPttDashboard.setOnClickListener {
            startActivity(Intent(this, PttDashboardActivity::class.java))
        }
        binding.btnPttTransaction.setOnClickListener {
            startActivity(Intent(this, TransactionActivity::class.java))
        }
        binding.btnPttStock.setOnClickListener {
            startActivity(Intent(this, CupStockActivity::class.java))
        }
        binding.btnPttHistory.setOnClickListener {
            startActivity(Intent(this, TransactionHistoryActivity::class.java))
        }

        BottomNavigationCoordinator.bind(this, binding.bottomNavigation, R.id.nav_kasir)
        binding.btnCheckout.setOnClickListener {
            showPaymentDialog()
        }
        binding.layoutCart.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateMenuScrollPadding()
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }

        binding.root.post { promptPendingTransactionRetries() }
    }

    override fun onResume() {
        super.onResume()
        viewModel.loadMenus()
    }

    private fun menuSpanCount(): Int {
        val widthDp = resources.configuration.screenWidthDp
        return when {
            widthDp >= 720 -> 4
            widthDp >= 600 -> 3
            else -> 2
        }
    }

    private fun setupNotifications() {
        MyFirebaseMessagingService.ensureChannel(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Notifikasi Sistem",
                NotificationManager.IMPORTANCE_HIGH
            )
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        TOPICS.forEach { topic ->
            FirebaseMessaging.getInstance().subscribeToTopic(topic)
        }
    }

    private fun unsubscribeNotifications() {
        TOPICS.forEach { topic ->
            FirebaseMessaging.getInstance().unsubscribeFromTopic(topic)
        }
    }

    private fun addToCart(menu: Menu) {
        val variants = menu.hargaMenus.orEmpty()
        if (variants.isEmpty()) {
            Toast.makeText(this, "Harga menu belum tersedia.", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = variants.map {
            "${it.namaCup ?: "Cup"} (${it.volumeMl ?: 0} ml) - Rp ${String.format("%,.0f", it.harga).replace(',', '.')}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(menu.namaMenu)
            .setItems(labels) { _, index ->
                variants.getOrNull(index)?.let { selectedCup ->
                    val existingItem = cartItems.firstOrNull {
                        it.menu.idMenu == menu.idMenu && it.cupId == selectedCup.idCup
                    }
                    if (existingItem != null) {
                        existingItem.quantity++
                    } else {
                        cartItems.add(
                            CheckoutCartItem(
                                menu,
                                selectedCup.idCup,
                                selectedCup.namaCup ?: "Cup",
                                selectedCup.volumeMl,
                                selectedCup.harga
                            )
                        )
                    }
                    updateCartUI()
                    binding.layoutCart.isVisible = true
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun updateCartUI() {
        val subtotal = cartItems.sumOf { it.unitPrice * it.quantity }
        val total = subtotal
        val totalQuantity = cartItems.sumOf { it.quantity }

        binding.llCartItems.removeAllViews()
        binding.tvCartCount.text = "$totalQuantity Item"

        cartItems.forEachIndexed { index, item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(8), 0, dp(8))
            }

            val titleRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val name = TextView(this).apply {
                text = item.menu.namaMenu
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                textSize = 14f
                setTextColor(getColor(R.color.white))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            val price = TextView(this).apply {
                text = "Rp ${String.format("%,.0f", item.unitPrice * item.quantity).replace(',', '.')}"
                textSize = 14f
                setTextColor(getColor(R.color.white))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            titleRow.addView(name)
            titleRow.addView(price)
            row.addView(titleRow)

            val detailsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, 0)
            }
            val cupName = TextView(this).apply {
                text = "${item.cupName} · ${item.volumeMl ?: 0} ml"
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                textSize = 12f
                setTextColor(0xFFD6E2D3.toInt())
            }
            val minus = createCartButton("−") {
                if (item.quantity > 1) {
                    item.quantity--
                } else {
                    cartItems.remove(item)
                    if (cartItems.isEmpty()) binding.layoutCart.isVisible = false
                }
                updateCartUI()
            }
            val quantity = TextView(this).apply {
                text = item.quantity.toString()
                gravity = Gravity.CENTER
                minimumWidth = dp(32)
                textSize = 13f
                setTextColor(getColor(R.color.white))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            val plus = createCartButton("+") {
                item.quantity++
                updateCartUI()
            }
            val remove = TextView(this).apply {
                text = "Hapus"
                setPadding(dp(8), dp(8), 0, dp(8))
                textSize = 11f
                setTextColor(getColor(R.color.white))
                setOnClickListener {
                    cartItems.remove(item)
                    if (cartItems.isEmpty()) binding.layoutCart.isVisible = false else updateCartUI()
                }
            }
            detailsRow.addView(cupName)
            detailsRow.addView(minus)
            detailsRow.addView(quantity)
            detailsRow.addView(plus)
            detailsRow.addView(remove)
            row.addView(detailsRow)
            binding.llCartItems.addView(row)

            if (index < cartItems.lastIndex) {
                binding.llCartItems.addView(android.view.View(this).apply {
                    setBackgroundColor(0xFF66806A.toInt())
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
            }
        }

        binding.scrollCartItems.layoutParams =
            binding.scrollCartItems.layoutParams.apply {
                height = minOf(cartItems.size * dp(76), dp(160)).coerceAtLeast(dp(76))
            }
        binding.tvTotal.text = "Rp ${String.format("%,.0f", total).replace(',', '.')}"
        binding.layoutCart.isVisible = cartItems.isNotEmpty()
        binding.layoutCart.post { updateMenuScrollPadding() }
    }

    private fun updateMenuScrollPadding() {
        val basePadding = dp(10)
        val bottomPadding = if (binding.layoutCart.isVisible) {
            binding.layoutCart.height + dp(12)
        } else {
            basePadding
        }
        binding.rvMenu.setPadding(basePadding, basePadding, basePadding, bottomPadding)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun createCartButton(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                setMargins(dp(4), 0, dp(4), 0)
            }
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_cart_stepper)
            setTextColor(getColor(R.color.white))
            textSize = 18f
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun showPaymentDialog() {
        if (cartItems.isEmpty()) {
            showCheckoutValidationError("Keranjang masih kosong.")
            return
        }

        val dialogView = layoutInflater.inflate(R.layout.dialog_cash_payment, null)
        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))

        val totalAmount = cartItems.sumOf { it.unitPrice * it.quantity }
        val totalLabel = dialogView.findViewById<TextView>(R.id.tvCashTotal)
        val cashDetails = dialogView.findViewById<LinearLayout>(R.id.cashPaymentDetails)
        val cashInput = dialogView.findViewById<EditText>(R.id.etCashReceived)
        val changeAmount = dialogView.findViewById<TextView>(R.id.tvChangeAmount)
        val errorMessage = dialogView.findViewById<TextView>(R.id.tvPaymentError)
        val cashRadio = dialogView.findViewById<android.widget.RadioButton>(R.id.rbCash)
        val qrisRadio = dialogView.findViewById<android.widget.RadioButton>(R.id.rbQris)
        val confirmButton = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnConfirmPayment)
        val formatRupiah: (Double) -> String = { value ->
            "Rp ${String.format("%,.0f", value).replace(',', '.')}"
        }

        totalLabel.text = formatRupiah(totalAmount)

        fun parseCash(): Double? =
            cashInput.text.toString().filter { it.isDigit() }.toDoubleOrNull()

        fun updateCashSummary() {
            val received = parseCash()
            val change = (received ?: 0.0) - totalAmount
            changeAmount.text = if (change >= 0) formatRupiah(change) else "Kurang ${formatRupiah(-change)}"
            changeAmount.setTextColor(
                getColor(if (change >= 0) R.color.online_text else R.color.matcha_error)
            )
        }

        cashInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                errorMessage.isVisible = false
                updateCashSummary()
            }
        })

        dialogView.findViewById<TextView>(R.id.btnClosePayment).setOnClickListener { dialog.dismiss() }
        dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnCashExact)
            .setOnClickListener {
                cashInput.setText(totalAmount.toInt().toString())
                cashInput.setSelection(cashInput.text.length)
            }
        dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnCash50000)
            .setOnClickListener {
                cashInput.setText("50000")
                cashInput.setSelection(cashInput.text.length)
            }
        dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnCash100000)
            .setOnClickListener {
                cashInput.setText("100000")
                cashInput.setSelection(cashInput.text.length)
            }

        cashRadio.setOnCheckedChangeListener { _, checked ->
            cashDetails.isVisible = checked
            confirmButton.text =
                if (checked) "Selesaikan Transaksi" else "Lanjut ke Pembayaran QRIS"
        }
        qrisRadio.setOnCheckedChangeListener { _, checked ->
            cashDetails.isVisible = !checked
            confirmButton.text =
                if (checked) "Lanjut ke Pembayaran QRIS" else "Selesaikan Transaksi"
        }

        confirmButton.setOnClickListener {
            val isTunai = cashRadio.isChecked
            val received = if (isTunai) parseCash() else null
            if (isTunai && (received == null || received < totalAmount)) {
                errorMessage.text = "Uang yang diterima belum mencukupi."
                errorMessage.isVisible = true
                return@setOnClickListener
            }

            if (!isTunai) {
                confirmButton.isEnabled = false
                lifecycleScope.launch {
                    try {
                        val checkoutRequest = CheckoutRequest(
                                items = cartItems.map {
                                    CheckoutItem(it.menu.idMenu, it.cupId, it.quantity)
                                },
                                metodeBayar = "qris"
                            )
                        val response = RetrofitClient.api.checkout(
                            TransactionEncryption.encryptJson(checkoutRequest)
                        ).data
                        val redirectUrl = response.redirectUrl
                        val orderId = response.orderId
                        if (!redirectUrl.isNullOrEmpty() && !orderId.isNullOrEmpty()) {
                            dialog.dismiss()
                            val intent = Intent(
                                this@MainActivity,
                                PaymentWebViewActivity::class.java
                            ).apply {
                                putExtra(PaymentWebViewActivity.EXTRA_REDIRECT_URL, redirectUrl)
                                putExtra(PaymentWebViewActivity.EXTRA_ORDER_ID, orderId)
                            }
                            paymentLauncher.launch(intent)
                        } else {
                            confirmButton.isEnabled = true
                            errorMessage.text = "Gagal mendapatkan halaman pembayaran QRIS."
                            errorMessage.isVisible = true
                        }
                    } catch (exception: Exception) {
                        Log.e(TAG, "Gagal membuat pembayaran QRIS", exception)
                        confirmButton.isEnabled = true
                        errorMessage.text = "Tidak dapat memuat gateway QRIS."
                        errorMessage.isVisible = true
                    }
                }
                return@setOnClickListener
            }

            val idCabang = TokenManager.idCabang
            val idUser = TokenManager.idUser
            if (idCabang <= 0) {
                showCheckoutValidationError("Akun barista belum ditautkan ke cabang.")
                return@setOnClickListener
            }
            if (idUser <= 0) {
                showCheckoutValidationError("ID akun tidak valid. Silakan login ulang.")
                return@setOnClickListener
            }

            val method = if (isTunai) "tunai" else "qris"
            val paymentLabel = if (isTunai) "Tunai (Cash)" else "QRIS Scan"
            val trxId = "#KK-${(1000000..9999999).random()}"
            val waktuRequest = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
            val timeNow = android.text.format.DateFormat.format(
                "dd MMM yyyy, HH:mm",
                java.util.Date()
            ).toString()
            val detailTrx = cartItems.joinToString(", ") { "${it.quantity}x ${it.menu.namaMenu}" }
            val request = TransaksiRequest(
                idCabang = idCabang.toLong(),
                idUser = idUser.toLong(),
                totalBayar = totalAmount,
                metodeBayar = method,
                uangDiterima = if (isTunai) received else null,
                waktuTransaksi = waktuRequest,
                items = cartItems.map { item ->
                    DetailTransaksiRequest(
                        idMenu = item.menu.idMenu.toLong(),
                        idCup = item.cupId.toLong(),
                        jumlah = item.quantity,
                        hargaSatuan = item.unitPrice
                    )
                }
            )
            val pendingTransaction = PendingTransaction(
                trxId = trxId,
                request = request,
                failedDatabases = TransactionDatabase.values().toList()
            )

            confirmButton.isEnabled = false
            dialog.setCancelable(false)
            dialog.setCanceledOnTouchOutside(false)
            lifecycleScope.launch {
                try {
                    val result = TransactionSyncRepository.synchronize(pendingTransaction) {}
                    TransactionRepository.addTransaction(
                        TransactionRecord(trxId, detailTrx, totalAmount, paymentLabel, timeNow)
                    )
                    dialog.dismiss()
                    cartItems.clear()
                    binding.layoutCart.isVisible = false
                    updateCartUI()
                    showTransactionSyncResult(result, paymentLabel, formatRupiah(totalAmount))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (exception: Exception) {
                    Log.e(TAG, "Gagal menyimpan transaksi", exception)
                    dialog.dismiss()
                    showSyncError("Transaksi belum berhasil disimpan. Silakan coba lagi.")
                }
            }
        }

        dialog.show()
    }

    private fun showTransactionSyncResult(
        result: TransactionSyncResult,
        paymentMethod: String,
        total: String
    ) {
        if (result.failedDatabases.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Pembayaran Berhasil! 🎉")
                .setMessage(
                    "Transaksi ${result.trxId} via $paymentMethod senilai $total berhasil disimpan ke MySQL dan Firebase."
                )
                .setPositiveButton("Cetak Struk", null)
                .setNegativeButton("Transaksi Baru", null)
                .show()
            return
        }

        val failedNames = result.failedDatabases.joinToString { it.displayName }
        val succeededNames = TransactionDatabase.values()
            .filterNot { it in result.failedDatabases }
            .joinToString { it.displayName }
        val title = if (result.failedDatabases.size == TransactionDatabase.values().size) {
            "Transaksi gagal"
        } else {
            "Sebagian gagal"
        }
        val status = if (succeededNames.isEmpty()) {
            "Gagal menyimpan ke $failedNames."
        } else {
            "Berhasil disimpan ke $succeededNames, tetapi gagal ke $failedNames."
        }

        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(
                "Transaksi ${result.trxId}. $status\nTransaksi dicatat untuk dicoba lagi."
            )
            .setPositiveButton("Coba lagi") { _, _ ->
                val pending = TransactionSyncRepository.pendingTransactions()
                    .firstOrNull { it.trxId == result.trxId }
                if (pending != null) retryTransaction(pending, paymentMethod, total)
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun retryTransaction(
        pending: PendingTransaction,
        paymentMethod: String,
        total: String
    ) {
        val progressDialog = createSyncProgressDialog(
            "Mencoba ulang transaksi",
            pending.trxId
        )

        lifecycleScope.launch {
            try {
                val result = TransactionSyncRepository.synchronize(pending) { progress ->
                    updateSyncProgress(progressDialog, progress)
                }
                progressDialog.dialog.dismiss()
                showTransactionSyncResult(result, paymentMethod, total)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                Log.e(TAG, "Gagal mencoba ulang transaksi ${pending.trxId}", exception)
                progressDialog.dialog.dismiss()
                showSyncError("Transaksi belum berhasil disimpan. Silakan coba lagi.")
            }
        }
    }

    private fun promptPendingTransactionRetries() {
        val pending = TransactionSyncRepository.pendingTransactions()
        if (pending.isEmpty()) return

        val databases = pending.flatMap { it.failedDatabases }.distinct()
            .joinToString { it.displayName }
        AlertDialog.Builder(this)
            .setTitle("Sinkronisasi tertunda")
            .setMessage(
                "${pending.size} transaksi belum tersimpan ke $databases. Transaksi ini sudah dicatat untuk dicoba ulang."
            )
            .setPositiveButton("Coba lagi") { _, _ -> retryPendingTransactions(pending) }
            .setNegativeButton("Nanti", null)
            .show()
    }

    private fun retryPendingTransactions(pending: List<PendingTransaction>) {
        val progressDialog = createSyncProgressDialog(
            "Mencoba ulang transaksi",
            "Mengirim ${pending.size} transaksi..."
        )

        lifecycleScope.launch {
            try {
                val results = mutableListOf<TransactionSyncResult>()
                pending.forEachIndexed { index, transaction ->
                    results += TransactionSyncRepository.synchronize(transaction) { progress ->
                        val overallProgress = (index * 100 + progress) / pending.size
                        updateSyncProgress(progressDialog, overallProgress)
                    }
                }
                progressDialog.dialog.dismiss()
                val remaining = results.mapNotNull { result ->
                    TransactionSyncRepository.pendingTransactions()
                        .firstOrNull { it.trxId == result.trxId }
                }
                val summary = results.joinToString("\n") { result ->
                    if (result.failedDatabases.isEmpty()) {
                        "${result.trxId}: tersimpan ke MySQL dan Firebase."
                    } else {
                        "${result.trxId}: gagal ke ${
                            result.failedDatabases.joinToString { it.displayName }
                        }."
                    }
                }
                AlertDialog.Builder(this@MainActivity)
                    .setTitle(if (remaining.isEmpty()) "Sinkronisasi selesai" else "Sebagian masih gagal")
                    .setMessage(summary)
                    .setPositiveButton(if (remaining.isEmpty()) "Tutup" else "Coba lagi") { _, _ ->
                        if (remaining.isNotEmpty()) retryPendingTransactions(remaining)
                    }
                    .setNegativeButton(if (remaining.isEmpty()) "OK" else "Nanti", null)
                    .show()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                Log.e(TAG, "Gagal mencoba ulang transaksi tertunda", exception)
                progressDialog.dialog.dismiss()
                showSyncError("Transaksi belum berhasil disimpan. Silakan coba lagi.")
            }
        }
    }

    private fun createSyncProgressDialog(title: String, message: String): SyncProgressDialog {
        val progressText = TextView(this).apply {
            text = "$message\n0%"
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.matcha_text))
        }
        val progressBar = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0
            progressTintList = ContextCompat.getColorStateList(
                this@MainActivity,
                R.color.green_dark
            )
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (24 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding / 2)
            addView(
                progressText,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
            addView(
                progressBar,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (12 * resources.displayMetrics.density).toInt()
                ).apply {
                    topMargin = (12 * resources.displayMetrics.density).toInt()
                }
            )
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(container)
            .setCancelable(false)
            .create()
            .also { it.show() }

        return SyncProgressDialog(dialog, progressBar, progressText)
    }

    private fun updateSyncProgress(progressDialog: SyncProgressDialog, progress: Int) {
        progressDialog.progressBar.progress = progress
        progressDialog.progressText.text = "Sinkronisasi database: $progress%"
    }

    private fun showSyncError(message: String) {
        AlertDialog.Builder(this)
            .setTitle("Transaksi belum tersinkron")
            .setMessage("$message\nPeriksa kembali lalu coba lagi.")
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showCheckoutValidationError(message: String) {
        AlertDialog.Builder(this)
            .setTitle("Data transaksi belum lengkap")
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun bindHeader() {
        val nama = TokenManager.nama ?: "Barista"
        val role = TokenManager.role?.replaceFirstChar { it.uppercase() } ?: "Barista"

        binding.tvAvatar.text = nama.firstOrNull()?.uppercase() ?: "?"
        binding.tvBaristaName.text = "$nama • $role"
        binding.tvBooth.text = TokenManager.namaCabang ?: "KK - Booth Senopati"
    }

    private fun confirmLogout() {
        AlertDialog.Builder(this)
            .setTitle("Keluar")
            .setMessage("Yakin ingin keluar dari akun?")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Keluar") { _, _ -> doLogout() }
            .show()
    }

    private fun doLogout() {
        binding.btnLogout.isEnabled = false
        lifecycleScope.launch {
            try {
                RetrofitClient.api.logout()
            } catch (_: Exception) {}
            unsubscribeNotifications()
            TokenManager.clear()
            goToLogin()
        }
    }

    private fun goToLogin() {
        val intent = Intent(this, LoginActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }

    private fun render(state: MenuUiState) {
        val hasError = state.error != null
        val list = state.filteredMenus

        binding.progress.isVisible = state.isLoading
        binding.rvMenu.isVisible = !hasError
        binding.tvEmpty.isVisible = !state.isLoading && !hasError && list.isEmpty()

        adapter.submitList(list)
        renderChips(state)
    }

    private fun renderChips(state: MenuUiState) {
        val group = binding.chipGroup

        if (renderedCategories != state.categories) {
            renderedCategories = state.categories
            group.removeAllViews()
            (listOf<String?>(null) + state.categories).forEach { kategori ->
                val chip = layoutInflater.inflate(R.layout.item_chip_kategori, group, false) as Chip
                chip.text = kategori ?: "Semua"
                chip.tag = kategori
                chip.setOnClickListener { viewModel.selectCategory(kategori) }
                group.addView(chip)
            }
        }

        for (i in 0 until group.childCount) {
            val chip = group.getChildAt(i) as Chip
            chip.isChecked = (chip.tag as String?) == state.selectedCategory
        }
    }

    companion object {
        private const val TAG = "FCM"
        private const val CHANNEL_ID = "matcha_notif_channel"
        private val TOPICS = listOf("menu_update", "stok_update")
    }
}
