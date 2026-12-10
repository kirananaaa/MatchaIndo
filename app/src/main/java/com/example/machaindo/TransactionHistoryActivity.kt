package com.example.machaindo

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.machaindo.data.model.TransactionHistory
import com.example.machaindo.data.remote.RetrofitClient
import com.example.machaindo.databinding.ActivityTransactionHistoryBinding
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale

class TransactionHistoryActivity : ComponentActivity() {

    private lateinit var binding: ActivityTransactionHistoryBinding
    private val currencyFormat = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("id-ID")).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 0
    }
    private var transactions: List<TransactionHistory> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTransactionHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        BottomNavigationCoordinator.bind(this, binding.bottomNavigation, R.id.nav_history)
        binding.btnBack.setOnClickListener { finish() }
        binding.btnRefresh.setOnClickListener { loadHistory() }
        binding.chipGroupDate.setOnCheckedStateChangeListener { _, _ -> renderHistory() }
        binding.chipGroupMethod.setOnCheckedStateChangeListener { _, _ -> renderHistory() }
        binding.etSearch.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderHistory()
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        loadHistory()
    }

    private fun loadHistory() {
        binding.progress.isVisible = true
        binding.tvMessage.isVisible = false
        binding.btnRefresh.isEnabled = false
        lifecycleScope.launch {
            var loaded = false
            try {
                transactions = RetrofitClient.api.getTransactionHistory().data
                loaded = true
            } catch (error: HttpException) {
                showError("Gagal memuat riwayat transaksi (${error.code()}).")
            } catch (error: Exception) {
                showError("Tidak dapat memuat riwayat. Periksa koneksi server.")
            } finally {
                binding.progress.isVisible = false
                binding.btnRefresh.isEnabled = true
                if (loaded || transactions.isNotEmpty()) renderHistory()
            }
        }
    }

    private fun renderHistory() {
        val today = LocalDate.now().toString()
        val todayTransactions = transactions.filter { it.waktuTransaksi.startsWith(today) }
        binding.tvTodaySales.text = currencyFormat.format(todayTransactions.sumOf { it.totalBayar })
        binding.tvTodayCount.text = "${todayTransactions.size} transaksi hari ini"
        binding.tvTodayCash.text = "Tunai  ${currencyFormat.format(todayTransactions
            .filter { it.metodeBayar.equals("tunai", ignoreCase = true) }
            .sumOf { it.totalBayar })}"
        binding.tvTodayQris.text = "QRIS  ${currencyFormat.format(todayTransactions
            .filter { it.metodeBayar.equals("qris", ignoreCase = true) }
            .sumOf { it.totalBayar })}"

        val query = binding.etSearch.text.toString().trim().lowercase(Locale.ROOT)
        val filtered = transactions.filter { transaction ->
            val dateMatches = !binding.chipDateToday.isChecked ||
                transaction.waktuTransaksi.startsWith(today)
            val methodMatches = when {
                binding.chipMethodCash.isChecked -> transaction.metodeBayar.equals("tunai", ignoreCase = true)
                binding.chipMethodQris.isChecked -> transaction.metodeBayar.equals("qris", ignoreCase = true)
                else -> true
            }
            val searchableText = buildString {
                append(transaction.idTransaksi)
                append(' ')
                append(transaction.waktuTransaksi)
                append(' ')
                append(transaction.metodeBayar)
                transaction.items.forEach { item ->
                    append(' ')
                    append(item.namaMenu)
                    append(' ')
                    append(item.namaCup)
                }
            }.lowercase(Locale.ROOT)
            dateMatches && methodMatches && (query.isEmpty() || searchableText.contains(query))
        }

        binding.llTransactions.removeAllViews()
        filtered.forEach { binding.llTransactions.addView(createTransactionCard(it)) }
        binding.tvEmpty.text = when {
            transactions.isEmpty() -> "Belum ada transaksi di cabang ini."
            else -> "Tidak ada transaksi yang sesuai dengan pencarian atau filter."
        }
        binding.tvEmpty.isVisible = filtered.isEmpty() && !binding.progress.isVisible &&
            !binding.tvMessage.isVisible
    }

    private fun createTransactionCard(transaction: TransactionHistory): MaterialCardView {
        val card = MaterialCardView(this).apply {
            radius = 16.dp().toFloat()
            cardElevation = 0f
            strokeWidth = 1.dp()
            strokeColor = getColor(R.color.card_stroke)
            setCardBackgroundColor(getColor(R.color.matcha_surface))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, 10.dp())
            }
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16.dp(), 14.dp(), 16.dp(), 14.dp())
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }
        val title = TextView(this).apply {
            text = "Transaksi #${transaction.idTransaksi}"
            textSize = 14f
            setTextColor(getColor(R.color.green_dark))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val paymentMethod = TextView(this).apply {
            text = transaction.metodeBayar.uppercase(Locale.ROOT)
            textSize = 10f
            setTextColor(getColor(R.color.green_dark))
            setBackgroundResource(
                if (transaction.metodeBayar.equals("tunai", ignoreCase = true)) {
                    R.drawable.bg_matcha_change
                } else {
                    R.drawable.bg_matcha_header
                }
            )
            setPadding(9.dp(), 5.dp(), 9.dp(), 5.dp())
        }
        header.addView(title)
        header.addView(paymentMethod)
        content.addView(header)

        val date = TextView(this).apply {
            text = formatTransactionDate(transaction.waktuTransaksi)
            textSize = 11f
            setTextColor(getColor(R.color.text_secondary))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 4.dp()
            }
        }
        content.addView(date)

        transaction.items.forEach { item ->
            val itemRow = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = 10.dp()
                }
            }
            val description = TextView(this).apply {
                text = "${item.namaMenu} (${item.namaCup}) × ${item.jumlah}"
                textSize = 12f
                setTextColor(getColor(R.color.green_dark))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val amount = TextView(this).apply {
                text = currencyFormat.format(item.subtotal)
                textSize = 12f
                setTextColor(getColor(R.color.green_dark))
            }
            itemRow.addView(description)
            itemRow.addView(amount)
            content.addView(itemRow)
        }

        val divider = View(this).apply {
            setBackgroundColor(getColor(R.color.matcha_border))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                1.dp()
            ).apply {
                topMargin = 12.dp()
                bottomMargin = 9.dp()
            }
        }
        content.addView(divider)

        val totalRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }
        val totalLabel = TextView(this).apply {
            text = "Total"
            textSize = 13f
            setTextColor(getColor(R.color.green_dark))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val totalAmount = TextView(this).apply {
            text = currencyFormat.format(transaction.totalBayar)
            textSize = 14f
            setTextColor(getColor(R.color.green_dark))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        totalRow.addView(totalLabel)
        totalRow.addView(totalAmount)
        content.addView(totalRow)
        card.addView(content)
        return card
    }

    private fun formatTransactionDate(value: String): String =
        value.replace('T', ' ').substringBefore('.').removeSuffix("Z")

    private fun showError(message: String) {
        binding.tvMessage.text = message
        binding.tvMessage.isVisible = true
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()
}
