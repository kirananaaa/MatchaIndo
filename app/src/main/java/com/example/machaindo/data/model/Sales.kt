package com.example.machaindo.data.model

import com.google.gson.annotations.SerializedName

data class CupStockResponse(
    val data: List<CupStock>
)

data class CupStock(
    @SerializedName("id_cup") val idCup: Int,
    @SerializedName("nama_cup") val namaCup: String,
    @SerializedName("volume_ml") val volumeMl: Int,
    @SerializedName("jumlah_stok") val jumlahStok: Int,
    @SerializedName("stok_minimum") val stokMinimum: Int,
    val status: String
)

data class CheckoutRequest(
    val items: List<CheckoutItem>,
    @SerializedName("metode_bayar") val metodeBayar: String,
    @SerializedName("uang_diterima") val uangDiterima: Double? = null
)

data class CheckoutItem(
    @SerializedName("id_menu") val idMenu: Int,
    @SerializedName("id_cup") val idCup: Int,
    val jumlah: Int
)

data class CheckoutResponse(
    val success: Boolean = true,
    val message: String? = null,
    val data: CheckoutResult
)

data class CheckoutResult(
    @SerializedName("id_transaksi") val idTransaksi: Int,
    @SerializedName("order_id") val orderId: String? = null,
    @SerializedName("waktu_transaksi") val waktuTransaksi: String,
    @SerializedName("total_bayar") val totalBayar: Double,
    @SerializedName("metode_bayar") val metodeBayar: String,
    @SerializedName("payment_status") val paymentStatus: String? = null,
    @SerializedName("snap_token") val snapToken: String? = null,
    @SerializedName("redirect_url") val redirectUrl: String? = null,
    val kembalian: Double?
)

data class PaymentStatusResponse(
    val data: PaymentStatusData
)

data class PaymentStatusData(
    @SerializedName("order_id") val orderId: String,
    @SerializedName("payment_status") val paymentStatus: String,
    @SerializedName("payment_type") val paymentType: String?,
    @SerializedName("total_bayar") val totalBayar: Double,
    @SerializedName("paid_at") val paidAt: String?
)

data class TransactionHistoryResponse(
    val data: List<TransactionHistory>
)

data class TransactionHistory(
    @SerializedName("id_transaksi") val idTransaksi: Int,
    @SerializedName("urutan_pelanggan") val urutanPelanggan: Int,
    @SerializedName("waktu_transaksi") val waktuTransaksi: String,
    @SerializedName("total_bayar") val totalBayar: Double,
    @SerializedName("metode_bayar") val metodeBayar: String,
    val items: List<TransactionHistoryItem>
)

data class TransactionHistoryItem(
    @SerializedName("nama_menu") val namaMenu: String,
    @SerializedName("nama_cup") val namaCup: String,
    val jumlah: Int,
    val subtotal: Double
)

data class MobileDashboardResponse(
    val data: MobileDashboardData
)

data class MobileDashboardData(
    @SerializedName("pendapatan_hari_ini") val pendapatanHariIni: Double,
    @SerializedName("jumlah_transaksi_hari_ini") val jumlahTransaksiHariIni: Int,
    @SerializedName("grafik_penjualan") val grafikPenjualan: List<DailySales>,
    @SerializedName("menu_terlaris") val menuTerlaris: List<TopSellingMenu>
)

data class DailySales(
    val tanggal: String,
    @SerializedName("total_pendapatan") val totalPendapatan: Double
)

data class TopSellingMenu(
    @SerializedName("nama_menu") val namaMenu: String,
    @SerializedName("total_terjual") val totalTerjual: Int
)
