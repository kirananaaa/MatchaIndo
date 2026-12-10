package com.example.machaindo.data.model

import com.google.gson.annotations.SerializedName

data class TransaksiRequest(
    @SerializedName("id_cabang") val idCabang: Long,
    @SerializedName("id_user") val idUser: Long,
    @SerializedName("total_bayar") val totalBayar: Double,
    @SerializedName("metode_bayar") val metodeBayar: String,
    @SerializedName("uang_diterima") val uangDiterima: Double?,
    @SerializedName("waktu_transaksi") val waktuTransaksi: String? = null,
    val items: List<DetailTransaksiRequest>
)

data class DetailTransaksiRequest(
    @SerializedName("id_menu") val idMenu: Long,
    @SerializedName("id_cup") val idCup: Long,
    val jumlah: Int,
    @SerializedName("harga_satuan") val hargaSatuan: Double
)

data class TransaksiResponse(
    val success: Boolean = true,
    val message: String? = null,
    @SerializedName("data") val data: TransaksiDataResult? = null
)

data class TransaksiDataResult(
    @SerializedName("id_transaksi") val idTransaksi: Int? = null,
    @SerializedName("order_id") val orderId: String? = null,
    @SerializedName("redirect_url") val redirectUrl: String? = null,
    @SerializedName("total_bayar") val totalBayar: Double? = null,
    @SerializedName("metode_bayar") val metodeBayar: String? = null,
    val kembalian: Double? = null
)
