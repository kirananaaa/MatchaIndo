package com.example.machaindo

import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.example.machaindo.data.model.CheckoutItem
import com.example.machaindo.data.model.CheckoutRequest
import com.example.machaindo.data.model.Menu
import com.example.machaindo.data.model.HargaCup
import com.example.machaindo.ui.menu.MenuAdapter
import com.example.machaindo.databinding.ActivityTransactionBinding
import com.example.machaindo.data.remote.RetrofitClient
import com.example.machaindo.util.RupiahInputFormatter
import com.example.machaindo.util.TransactionEncryption
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong

class TransactionActivity : ComponentActivity() {

    private lateinit var binding: ActivityTransactionBinding
    private val menus = mutableListOf<Menu>()
    private val cart = mutableListOf<CartLine>()
    private val menuAdapter = MenuAdapter(::showVariantDialog)
    private val currencyFormat = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("id-ID")).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 0
    }
    private var submitting = false
    private var cartAnimationToken = 0

    private val paymentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            cart.clear()
            renderCart()
            Toast.makeText(this, "Pembayaran QRIS berhasil dan pesanan selesai!", Toast.LENGTH_LONG).show()
        }
    }

    private data class CartLine(val menu: Menu, val cup: HargaCup, var quantity: Int) {
        val subtotal: Double get() = cup.harga * quantity
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTransactionBinding.inflate(layoutInflater)
        setContentView(binding.root)
        BottomNavigationCoordinator.bind(this, binding.bottomNavigation, R.id.nav_kasir)
        val widthDp = resources.configuration.screenWidthDp
        val spanCount = when {
            widthDp >= 720 -> 4
            widthDp >= 600 -> 3
            else -> 2
        }
        binding.rvMenus.layoutManager = GridLayoutManager(this, spanCount)
        binding.rvMenus.adapter = menuAdapter
        binding.btnBack.setOnClickListener { finish() }
        binding.btnCheckout.setOnClickListener { beginCheckout() }
        renderCart()
        loadMenus()
    }

    private fun loadMenus() {
        binding.tvMenuMessage.isVisible = false
        binding.progress.isVisible = true
        lifecycleScope.launch {
            try {
                menus.clear()
                menus.addAll(RetrofitClient.api.getMenus().data.filter {
                    it.isAktif && !it.hargaMenus.isNullOrEmpty()
                })
                menuAdapter.submitList(menus.toList())
                binding.tvMenuMessage.text = if (menus.isEmpty()) {
                    "Belum ada menu aktif yang bisa dipesan."
                } else {
                    ""
                }
                binding.tvMenuMessage.isVisible = menus.isEmpty()

                val selectedMenuId = intent.getIntExtra(EXTRA_MENU_ID, -1)
                menus.firstOrNull { it.idMenu == selectedMenuId }?.let { selectedMenu ->
                    binding.rvMenus.post { showVariantDialog(selectedMenu) }
                }
            } catch (error: HttpException) {
                showMenuError("Gagal memuat menu (${error.code()}).")
            } catch (error: Exception) {
                showMenuError("Tidak dapat memuat menu. Periksa koneksi server.")
            } finally {
                binding.progress.isVisible = false
            }
        }
    }

    private fun showMenuError(message: String) {
        binding.tvMenuMessage.text = "$message\nKetuk untuk mencoba lagi."
        binding.tvMenuMessage.isVisible = true
        binding.tvMenuMessage.setOnClickListener { loadMenus() }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun showVariantDialog(menu: Menu) {
        val variantsData = menu.hargaMenus.orEmpty()
        if (variantsData.isEmpty()) {
            Toast.makeText(this, "Varian menu belum tersedia.", Toast.LENGTH_LONG).show()
            return
        }

        val variants = variantsData.map {
            "${it.namaCup ?: "Cup"} (${it.volumeMl ?: 0} ml) · ${currencyFormat.format(it.harga)}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(menu.namaMenu)
            .setItems(variants) { _, selectedIndex ->
                variantsData.getOrNull(selectedIndex)?.let { cup -> addToCart(menu, cup) }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun addToCart(menu: Menu, cup: HargaCup) {
        val existing = cart.firstOrNull { it.menu.idMenu == menu.idMenu && it.cup.idCup == cup.idCup }
        if (existing != null && existing.quantity >= 9999) {
            Toast.makeText(this, "Jumlah maksimum varian ini sudah tercapai.", Toast.LENGTH_LONG).show()
            return
        }
        if (existing == null && cart.size >= 100) {
            Toast.makeText(this, "Keranjang sudah mencapai batas 100 varian.", Toast.LENGTH_LONG).show()
            return
        }
        if (existing == null) cart.add(CartLine(menu, cup, 1)) else existing.quantity++
        renderCart()
    }

    private fun renderCart() {
        binding.llCartItems.removeAllViews()
        val totalQuantity = cart.sumOf { it.quantity }
        val subtotal = cart.sumOf { it.subtotal }

        binding.tvCartCount.text = "$totalQuantity item"
        val maxCartItemsHeight = minOf(
            160.dp(),
            maxOf(76.dp(), (binding.rvMenus.height * 0.28f).toInt())
        )
        binding.scrollCartItems.layoutParams = binding.scrollCartItems.layoutParams.apply {
            height = minOf(cart.size * 76.dp(), maxCartItemsHeight)
        }

        cart.forEachIndexed { index, line ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 8.dp(), 0, 8.dp())
            }

            val titleRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            val name = TextView(this).apply {
                text = line.menu.namaMenu
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                textSize = 14f
                setTextColor(getColor(R.color.white))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            val itemSubtotal = TextView(this).apply {
                text = currencyFormat.format(line.subtotal)
                textSize = 14f
                setTextColor(getColor(R.color.white))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            titleRow.addView(name)
            titleRow.addView(itemSubtotal)
            item.addView(titleRow)

            val detailsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 6.dp(), 0, 0)
            }
            val cupDetails = TextView(this).apply {
                text = "${line.cup.namaCup ?: "Cup"} · ${line.cup.volumeMl ?: 0} ml"
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                textSize = 12f
                setTextColor(android.graphics.Color.parseColor("#D6E2D3"))
            }
            val decrease = createCartStepperButton("−", "Kurangi ${line.menu.namaMenu}") {
                if (line.quantity > 1) {
                    line.quantity--
                    renderCart()
                }
            }.apply {
                isEnabled = line.quantity > 1
                alpha = if (isEnabled) 1f else 0.55f
            }
            val quantity = TextView(this).apply {
                text = line.quantity.toString()
                gravity = android.view.Gravity.CENTER
                minWidth = 32.dp()
                textSize = 13f
                setTextColor(getColor(R.color.white))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            val increase = createCartStepperButton("+", "Tambah ${line.menu.namaMenu}") {
                if (line.quantity >= 9999) {
                    Toast.makeText(this, "Jumlah maksimum varian ini sudah tercapai.", Toast.LENGTH_LONG).show()
                } else {
                    line.quantity++
                    renderCart()
                }
            }
            val remove = TextView(this).apply {
                text = "Hapus"
                setPadding(8.dp(), 8.dp(), 0, 8.dp())
                textSize = 11f
                setTextColor(getColor(R.color.white))
                contentDescription = "Hapus ${line.menu.namaMenu} dari keranjang"
                setOnClickListener {
                    cart.removeAt(index)
                    renderCart()
                }
            }
            detailsRow.addView(cupDetails)
            detailsRow.addView(decrease)
            detailsRow.addView(quantity)
            detailsRow.addView(increase)
            detailsRow.addView(remove)
            item.addView(detailsRow)
            binding.llCartItems.addView(
                item,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )

            if (index < cart.lastIndex) {
                binding.llCartItems.addView(android.view.View(this).apply {
                    setBackgroundColor(android.graphics.Color.parseColor("#66806A"))
                }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    1.dp()
                ))
            }
        }

        binding.tvTotal.text = currencyFormat.format(subtotal)
        binding.btnCheckout.isEnabled = cart.isNotEmpty() && !submitting
        animateCartVisibility(cart.isNotEmpty())
    }

    private fun animateCartVisibility(visible: Boolean) {
        val cartView = binding.layoutCart
        val animationToken = ++cartAnimationToken
        cartView.animate().cancel()

        if (visible) {
            val wasHidden = !cartView.isVisible
            cartView.isVisible = true
            if (wasHidden) {
                cartView.alpha = 0f
                cartView.translationY = maxOf(cartView.height, 180.dp()).toFloat()
            }
            cartView.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(220)
                .start()
        } else if (cartView.isVisible) {
            cartView.animate()
                .alpha(0f)
                .translationY(maxOf(cartView.height, 48.dp()).toFloat())
                .setDuration(180)
                .withEndAction {
                    if (animationToken == cartAnimationToken && cart.isEmpty()) {
                        cartView.isVisible = false
                        cartView.translationY = 0f
                        cartView.alpha = 1f
                    }
                }
                .start()
        }
    }

    private fun createCartStepperButton(
        label: String,
        description: String,
        onClick: () -> Unit
    ): TextView = TextView(this).apply {
        text = label
        layoutParams = LinearLayout.LayoutParams(36.dp(), 36.dp()).apply {
            setMargins(4.dp(), 0, 4.dp(), 0)
        }
        gravity = android.view.Gravity.CENTER
        setBackgroundResource(R.drawable.bg_cart_stepper)
        setTextColor(getColor(R.color.white))
        textSize = 18f
        contentDescription = description
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun beginCheckout() {
        if (submitting || cart.isEmpty()) return
        showPaymentDialog()
    }

    private fun showPaymentDialog() {
        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_cash_payment)
        dialog.setCanceledOnTouchOutside(true)
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                resources.displayMetrics.widthPixels - 32.dp(),
                WindowManager.LayoutParams.WRAP_CONTENT
            )
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }

        val total = cart.sumOf { it.subtotal }
        val totalLabel = dialog.findViewById<TextView>(R.id.tvCashTotal)
        val cashDetails = dialog.findViewById<LinearLayout>(R.id.cashPaymentDetails)
        val cashInput = dialog.findViewById<EditText>(R.id.etCashReceived)
        val changeAmount = dialog.findViewById<TextView>(R.id.tvChangeAmount)
        val errorMessage = dialog.findViewById<TextView>(R.id.tvPaymentError)
        val cashRadio = dialog.findViewById<android.widget.RadioButton>(R.id.rbCash)
        val qrisRadio = dialog.findViewById<android.widget.RadioButton>(R.id.rbQris)
        val confirmButton = dialog.findViewById<com.google.android.material.button.MaterialButton>(
            R.id.btnConfirmPayment
        )
        totalLabel.text = currencyFormat.format(total)

        fun updateCashSummary() {
            val received = RupiahInputFormatter.parse(cashInput.text.toString())
            when {
                received == null -> {
                    changeAmount.text = currencyFormat.format(0)
                    changeAmount.setTextColor(getColor(R.color.online_text))
                }
                received.toDouble() >= total -> {
                    val change = (received - total).roundToLong().coerceAtLeast(0)
                    changeAmount.text = currencyFormat.format(change)
                    changeAmount.setTextColor(getColor(R.color.online_text))
                    errorMessage.isVisible = false
                }
                else -> {
                    val shortage = (total - received).roundToLong()
                    changeAmount.text = "Kurang ${currencyFormat.format(shortage)}"
                    changeAmount.setTextColor(getColor(R.color.matcha_error))
                }
            }
        }

        cashInput.addTextChangedListener(object : TextWatcher {
            private var formatting = false

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

            override fun afterTextChanged(editable: Editable?) {
                if (formatting) return
                val entered = editable?.toString().orEmpty()
                val digits = entered.filter { it in '0'..'9' }
                if (digits.isEmpty()) {
                    if (entered.isNotEmpty()) {
                        formatting = true
                        cashInput.setText("")
                        formatting = false
                    }
                    updateCashSummary()
                    return
                }

                val amount = digits.toLongOrNull()
                if (amount == null) {
                    errorMessage.text = "Nominal terlalu besar."
                    errorMessage.isVisible = true
                    return
                }
                val formatted = RupiahInputFormatter.format(amount)
                if (formatted != entered) {
                    formatting = true
                    cashInput.setText(formatted)
                    cashInput.setSelection(formatted.length)
                    formatting = false
                }
                errorMessage.isVisible = false
                updateCashSummary()
            }
        })

        fun setCashAmount(amount: Long) {
            cashInput.setText(RupiahInputFormatter.format(amount))
            cashInput.setSelection(cashInput.text.length)
        }

        dialog.findViewById<TextView>(R.id.btnClosePayment).setOnClickListener { dialog.dismiss() }
        dialog.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnCashExact)
            .setOnClickListener { setCashAmount(total.roundToLong()) }
        dialog.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnCash50000)
            .setOnClickListener { setCashAmount(50_000) }
        dialog.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnCash100000)
            .setOnClickListener { setCashAmount(100_000) }

        cashRadio.setOnCheckedChangeListener { _, checked ->
            if (checked) qrisRadio.isChecked = false
            cashDetails.isVisible = checked
            errorMessage.isVisible = false
            confirmButton.text = if (checked) "Selesaikan Transaksi" else "Lanjut ke Pembayaran QRIS"
        }
        qrisRadio.setOnCheckedChangeListener { _, checked ->
            if (checked) cashRadio.isChecked = false
            cashDetails.isVisible = !checked
            errorMessage.isVisible = false
            confirmButton.text = if (checked) "Lanjut ke Pembayaran QRIS" else "Selesaikan Transaksi"
        }
        confirmButton.setOnClickListener {
            if (qrisRadio.isChecked) {
                dialog.dismiss()
                submitCheckout("qris", null)
                return@setOnClickListener
            }

            val received = RupiahInputFormatter.parse(cashInput.text.toString())
            if (received == null) {
                errorMessage.text = "Masukkan jumlah uang yang diterima."
                errorMessage.isVisible = true
            } else if (received.toDouble() < total) {
                errorMessage.text = "Uang yang diterima belum mencukupi."
                errorMessage.isVisible = true
            } else {
                dialog.dismiss()
                submitCheckout("tunai", received.toDouble())
            }
        }
    }

    private fun submitCheckout(method: String, amountReceived: Double?) {
        if (submitting || cart.isEmpty()) return
        submitting = true
        binding.progress.isVisible = true
        binding.btnCheckout.isEnabled = false
        val request = CheckoutRequest(
            items = cart.map { CheckoutItem(it.menu.idMenu, it.cup.idCup, it.quantity) },
            metodeBayar = method,
            uangDiterima = amountReceived
        )
        lifecycleScope.launch {
            try {
                val result = RetrofitClient.api.checkout(
                    TransactionEncryption.encryptJson(request)
                ).data

                if (method == "qris") {
                    val redirectUrl = result.redirectUrl
                    val orderId = result.orderId

                    if (!redirectUrl.isNullOrEmpty() && !orderId.isNullOrEmpty()) {
                        val intent = Intent(this@TransactionActivity, PaymentWebViewActivity::class.java).apply {
                            putExtra(PaymentWebViewActivity.EXTRA_REDIRECT_URL, redirectUrl)
                            putExtra(PaymentWebViewActivity.EXTRA_ORDER_ID, orderId)
                        }
                        paymentLauncher.launch(intent)
                    } else {
                        Toast.makeText(this@TransactionActivity, "Gagal mendapatkan barcode QRIS", Toast.LENGTH_LONG).show()
                    }
                } else {
                    cart.clear()
                    renderCart()
                    val receipt = buildString {
                        appendLine("Transaksi #${result.idTransaksi}")
                        appendLine("Total: ${currencyFormat.format(result.totalBayar)}")
                        appendLine("Tunai diterima: ${currencyFormat.format(amountReceived ?: 0.0)}")
                        append("Kembalian: ${currencyFormat.format(result.kembalian ?: 0.0)}")
                    }
                    AlertDialog.Builder(this@TransactionActivity)
                        .setTitle("Pembayaran Berhasil!")
                        .setMessage(receipt)
                        .setPositiveButton("Selesai", null)
                        .show()
                }
            } catch (error: HttpException) {
                Log.e("TransactionActivity", "Checkout HTTP error ${error.code()}")
                Toast.makeText(
                    this@TransactionActivity,
                    "Transaksi belum berhasil disimpan. Silakan coba lagi.",
                    Toast.LENGTH_LONG
                ).show()
            } catch (error: Exception) {
                Toast.makeText(this@TransactionActivity, "Tidak dapat menyimpan transaksi. Periksa koneksi server.", Toast.LENGTH_LONG).show()
            } finally {
                submitting = false
                binding.progress.isVisible = false
                binding.btnCheckout.isEnabled = cart.isNotEmpty()
            }
        }
    }

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_MENU_ID = "selected_menu_id"
    }
}
