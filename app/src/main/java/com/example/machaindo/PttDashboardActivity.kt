package com.example.machaindo

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.machaindo.data.local.TokenManager
import com.example.machaindo.data.model.TopSellingMenu
import com.example.machaindo.data.remote.RetrofitClient
import com.example.machaindo.databinding.ActivityPttDashboardBinding
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.text.NumberFormat
import java.util.Locale

class PttDashboardActivity : ComponentActivity() {

    private lateinit var binding: ActivityPttDashboardBinding
    private val currencyFormat = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("id-ID")).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 0
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TokenManager.init(this)

        if (TokenManager.token.isNullOrEmpty()) {
            goToLogin()
            return
        }

        binding = ActivityPttDashboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val roleLabel = if (TokenManager.role.equals("pemilik", ignoreCase = true)) "Pemilik" else "Barista"
        binding.tvBaristaName.text = "${TokenManager.nama ?: roleLabel} • $roleLabel"
        binding.tvAvatar.text = TokenManager.nama
            ?.firstOrNull()
            ?.uppercaseChar()
            ?.toString()
            ?: "A"
        binding.tvBooth.text = if (TokenManager.idCabang != -1) {
            "Cabang #${TokenManager.idCabang}"
        } else {
            "Cabang belum dipilih"
        }

        binding.btnLogout.setOnClickListener { confirmLogout() }
        binding.btnRefreshDashboard.setOnClickListener { loadDashboard() }
        BottomNavigationCoordinator.bind(this, binding.bottomNavigation, R.id.nav_dashboard)
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized) loadDashboard()
    }

    private fun loadDashboard() {
        binding.progressDashboard.isVisible = true
        binding.tvDashboardMessage.isVisible = false
        binding.btnRefreshDashboard.isEnabled = false
        lifecycleScope.launch {
            try {
                val dashboard = RetrofitClient.api.getDashboard().data
                binding.tvTodayRevenue.text = currencyFormat.format(dashboard.pendapatanHariIni)
                binding.tvTodayTransactions.text =
                    "${dashboard.jumlahTransaksiHariIni} transaksi lunas hari ini"
                binding.salesChart.setData(dashboard.grafikPenjualan)
                renderTopMenus(dashboard.menuTerlaris)
            } catch (error: HttpException) {
                showDashboardError("Gagal memuat dashboard (${error.code()}).")
            } catch (error: Exception) {
                showDashboardError("Tidak dapat memuat dashboard. Periksa koneksi server.")
            } finally {
                binding.progressDashboard.isVisible = false
                binding.btnRefreshDashboard.isEnabled = true
            }
        }
    }

    private fun renderTopMenus(menus: List<TopSellingMenu>) {
        binding.llTopMenus.removeAllViews()
        binding.tvTopMenusEmpty.isVisible = menus.isEmpty()

        menus.forEachIndexed { index, menu ->
            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 8.dp(), 0, 8.dp())
            }
            val rank = TextView(this).apply {
                text = (index + 1).toString()
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_matcha_header)
                setTextColor(getColor(R.color.green_dark))
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(32.dp(), 32.dp())
            }
            val name = TextView(this).apply {
                text = menu.namaMenu
                textSize = 13f
                setTextColor(getColor(R.color.green_dark))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginStart = 10.dp() }
            }
            val quantity = TextView(this).apply {
                text = "${menu.totalTerjual} terjual"
                textSize = 11f
                setTextColor(getColor(R.color.text_secondary))
            }
            row.addView(rank)
            row.addView(name)
            row.addView(quantity)
            binding.llTopMenus.addView(row)

            if (index < menus.lastIndex) {
                binding.llTopMenus.addView(android.view.View(this).apply {
                    setBackgroundColor(getColor(R.color.matcha_border))
                }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    1.dp()
                ))
            }
        }
    }

    private fun showDashboardError(message: String) {
        binding.tvDashboardMessage.text = message
        binding.tvDashboardMessage.isVisible = true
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
                TokenManager.clear()
                goToLogin()
            } catch (error: Exception) {
                binding.btnLogout.isEnabled = true
                Toast.makeText(
                    this@PttDashboardActivity,
                    "Tidak dapat menghubungi server untuk logout.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun goToLogin() {
        val intent = Intent(this, LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()
}
