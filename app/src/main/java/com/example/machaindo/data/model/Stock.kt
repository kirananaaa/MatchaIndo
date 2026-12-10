package com.example.machaindo.data.model

import com.google.gson.annotations.SerializedName

data class StockResponse(
    val data: List<BranchStock>
)

data class BranchStock(
    @SerializedName("id_bahan") val idBahan: Int,
    @SerializedName("nama_bahan") val namaBahan: String,
    val satuan: String,
    @SerializedName("jumlah_stok") val jumlahStok: Double,
    @SerializedName("stok_minimum") val stokMinimum: Double,
    val status: String
)

data class UpdateStockRequest(
    @SerializedName("jumlah_stok") val jumlahStok: Double
)

data class UpdateStockResponse(
    val message: String
)
