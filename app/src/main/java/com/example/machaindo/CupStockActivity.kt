package com.example.machaindo

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.machaindo.data.model.BranchStock
import com.example.machaindo.data.model.UpdateStockRequest
import com.example.machaindo.data.remote.RetrofitClient
import com.example.machaindo.databinding.ActivityCupStockBinding
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.text.NumberFormat
import java.util.Locale

class CupStockActivity : ComponentActivity() {

    private lateinit var binding: ActivityCupStockBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCupStockBinding.inflate(layoutInflater)
        setContentView(binding.root)
        BottomNavigationCoordinator.bind(this, binding.bottomNavigation, R.id.nav_stock)
        binding.btnBack.setOnClickListener { finish() }
        binding.btnRefresh.setOnClickListener { loadStocks() }
        loadStocks()
    }

    private fun loadStocks() {
        binding.progress.isVisible = true
        binding.tvMessage.isVisible = false
        binding.btnRefresh.isEnabled = false
        lifecycleScope.launch {
            try {
                val branchStocks = RetrofitClient.api.getBranchStocks().data
                val cupStocks = RetrofitClient.api.getCupStocks().data
                binding.llStocks.removeAllViews()
                if (branchStocks.isNotEmpty()) {
                    addSectionTitle("Bahan Baku Cabang")
                    branchStocks.forEach(::addBranchStock)
                }
                if (cupStocks.isNotEmpty()) {
                    addSectionTitle("Stok Cup")
                    cupStocks.forEach(::addCupStock)
                }
                val isEmpty = branchStocks.isEmpty() && cupStocks.isEmpty()
                binding.tvMessage.text = if (isEmpty) "Belum ada data stok di cabang ini." else ""
                binding.tvMessage.isVisible = isEmpty
            } catch (error: HttpException) {
                showError("Gagal memuat stok (${error.code()}).")
            } catch (error: Exception) {
                showError("Tidak dapat memuat stok. Periksa koneksi server.")
            } finally {
                binding.progress.isVisible = false
                binding.btnRefresh.isEnabled = true
            }
        }
    }

    private fun addBranchStock(stock: BranchStock) {
        val isCritical = stock.jumlahStok <= stock.stokMinimum
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_matcha_card)
            setPadding(16.dp(), 14.dp(), 16.dp(), 14.dp())
        }
        val details = TextView(this).apply {
            text = "${stock.namaBahan}\nSisa: ${formatStock(stock.jumlahStok)} ${stock.satuan} · " +
                "Minimum: ${formatStock(stock.stokMinimum)} ${stock.satuan}" +
                if (isCritical) "\nSTOK KRITIS" else "\nAman"
            textSize = 14f
            setTextColor(getColor(if (isCritical) R.color.matcha_error else R.color.green_dark))
        }
        val reportButton = MaterialButton(this).apply {
            text = "Edit / Laporkan Stok"
            isAllCaps = false
            setOnClickListener { showStockEditor(stock) }
        }
        card.addView(details)
        card.addView(reportButton)
        addStockCard(card)
    }

    private fun addCupStock(stock: com.example.machaindo.data.model.CupStock) {
        val isCritical = stock.jumlahStok <= stock.stokMinimum
        val row = TextView(this).apply {
            text = "${stock.namaCup} (${stock.volumeMl} ml)\n" +
                "Sisa: ${stock.jumlahStok} cup · Minimum: ${stock.stokMinimum}" +
                if (isCritical) "\nSTOK KRITIS" else "\nAman"
            textSize = 14f
            setTextColor(getColor(if (isCritical) R.color.matcha_error else R.color.green_dark))
            setBackgroundResource(R.drawable.bg_matcha_card)
            setPadding(16.dp(), 14.dp(), 16.dp(), 14.dp())
        }
        addStockCard(row)
    }

    private fun addSectionTitle(title: String) {
        val heading = TextView(this).apply {
            text = title
            textSize = 18f
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(getColor(R.color.green_dark))
            setPadding(0, 12.dp(), 0, 4.dp())
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        binding.llStocks.addView(heading)
    }

    private fun addStockCard(view: android.view.View) {
        val params = ViewGroup.MarginLayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(0, 6.dp(), 0, 6.dp())
        }
        binding.llStocks.addView(view, params)
    }

    private fun showStockEditor(stock: BranchStock) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(formatStock(stock.jumlahStok))
            setSelection(text.length)
            hint = "Jumlah stok ${stock.satuan}"
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Laporkan ${stock.namaBahan}")
            .setMessage("Masukkan jumlah stok aktual untuk dilaporkan ke pemilik.")
            .setView(input)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Kirim", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val quantity = input.text.toString().trim().replace(',', '.').toDoubleOrNull()
                if (quantity == null || quantity < 0) {
                    input.error = "Masukkan jumlah stok yang valid."
                    return@setOnClickListener
                }

                val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                button.isEnabled = false
                lifecycleScope.launch {
                    try {
                        val response = RetrofitClient.api.updateBranchStock(
                            stock.idBahan,
                            UpdateStockRequest(quantity)
                        )
                        Toast.makeText(this@CupStockActivity, response.message, Toast.LENGTH_LONG).show()
                        dialog.dismiss()
                        loadStocks()
                    } catch (error: HttpException) {
                        button.isEnabled = true
                        Toast.makeText(
                            this@CupStockActivity,
                            "Gagal mengirim laporan stok (${error.code()}).",
                            Toast.LENGTH_LONG
                        ).show()
                    } catch (error: Exception) {
                        button.isEnabled = true
                        Toast.makeText(
                            this@CupStockActivity,
                            "Tidak dapat mengirim laporan. Periksa koneksi server.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
        dialog.show()
    }

    private fun formatStock(value: Double): String =
        NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID")).apply {
            maximumFractionDigits = 2
            minimumFractionDigits = 0
        }.format(value)

    private fun showError(message: String) {
        binding.tvMessage.text = message
        binding.tvMessage.isVisible = true
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()
}
