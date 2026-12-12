package com.example.machaindo.ui.absensi

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.machaindo.LoginActivity
import com.example.machaindo.MainActivity
import com.example.machaindo.R
import com.example.machaindo.data.local.TokenManager
import com.example.machaindo.data.model.AbsensiRequest
import com.example.machaindo.data.model.AbsensiStatus
import com.example.machaindo.data.model.ApiError
import com.example.machaindo.data.remote.RetrofitClient
import com.example.machaindo.ui.stok.StokActivity
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.gson.Gson
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

class AbsensiActivity : AppCompatActivity() {

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var tvStatus: TextView
    private lateinit var btnPresensi: Button
    private lateinit var btnKameraDepan: Button
    private lateinit var btnKameraBelakang: Button
    private lateinit var tvBoothName: TextView
    private lateinit var badgeStatus: TextView
    private lateinit var tvShiftDetail: TextView
    private lateinit var ivPhotoPreview: ImageView

    private var status: AbsensiStatus? = null
    private var photoVerified = false
    private var photoPath: String? = null
    private var useFrontCamera = true

    private val cameraLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            photoPath = result.data?.getStringExtra("photo_path")
            photoVerified = !photoPath.isNullOrBlank()
            if (photoVerified && !photoPath.isNullOrEmpty()) {
                ivPhotoPreview.setImageURI(Uri.fromFile(File(photoPath!!)))
                ivPhotoPreview.isVisible = true
            }
            updateTombol()
            Toast.makeText(
                this,
                if (photoVerified) "Foto Absensi Berhasil Diverifikasi! Pratinjau siap." else "Foto tidak ditemukan, silakan ulangi.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) kirimAbsen()
            else tampilkan("Izin lokasi diperlukan untuk absensi.", error = true)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_absensi)

        TokenManager.init(this)

        tvStatus = findViewById(R.id.tvStatusLokasi)
        btnPresensi = findViewById(R.id.btnPresensi)
        btnKameraDepan = findViewById(R.id.btnKameraDepan)
        btnKameraBelakang = findViewById(R.id.btnKameraBelakang)
        tvBoothName = findViewById(R.id.tvBoothName)
        badgeStatus = findViewById(R.id.badgeStatus)
        tvShiftDetail = findViewById(R.id.tvShiftDetail)
        ivPhotoPreview = findViewById(R.id.ivPhotoPreview)

        tvBoothName.text = " ${TokenManager.namaCabang ?: "Matcha Indonesia 1"}"

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        btnKameraDepan.setOnClickListener {
            useFrontCamera = true
            btnKameraDepan.setBackgroundColor(Color.parseColor("#2D5A3D"))
            btnKameraDepan.setTextColor(Color.WHITE)
            btnKameraBelakang.setBackgroundColor(Color.TRANSPARENT)
            btnKameraBelakang.setTextColor(Color.parseColor("#2D5A3D"))
        }

        btnKameraBelakang.setOnClickListener {
            useFrontCamera = false
            btnKameraBelakang.setBackgroundColor(Color.parseColor("#2D5A3D"))
            btnKameraBelakang.setTextColor(Color.WHITE)
            btnKameraDepan.setBackgroundColor(Color.TRANSPARENT)
            btnKameraDepan.setTextColor(Color.parseColor("#2D5A3D"))
        }

        btnPresensi.setOnClickListener {
            if (status == null) {
                muatStatus()
            } else {
                if (!photoVerified) {
                    val intent = Intent(this, CameraAbsensiActivity::class.java).apply {
                        putExtra("use_front", useFrontCamera)
                    }
                    cameraLauncher.launch(intent)
                    return@setOnClickListener
                }
                mintaIzinLaluAbsen()
            }
        }

        // Bottom Navigation
        findViewById<android.view.View>(R.id.navKasir).setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
        findViewById<android.view.View>(R.id.navStok).setOnClickListener {
            startActivity(Intent(this, StokActivity::class.java))
            finish()
        }
        findViewById<android.view.View>(R.id.navLogout).setOnClickListener {
            TokenManager.clear()
            val intent = Intent(this, LoginActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
        }

        muatStatus()
    }

    private fun muatStatus() {
        setLoading(true)
        tampilkan("Memuat status absensi...", error = false)
        lifecycleScope.launch {
            try {
                status = RetrofitClient.api.getAbsensiHariIni().data
                tampilkanStatus()
            } catch (e: Exception) {
                status = null
                tampilkan(pesanError(e), error = true)
            } finally {
                setLoading(false)
            }
        }
    }

    private fun mintaIzinLaluAbsen() {
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (granted) kirimAbsen()
        else permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    @SuppressLint("MissingPermission")
    private fun kirimAbsen() {
        val s = status ?: return
        setLoading(true)
        tampilkan("Mengirim absensi dan foto ke server...", error = false)

        fusedLocationClient
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
            .addOnSuccessListener { _ ->
                lifecycleScope.launch {
                    try {
                        val branchLat = s.cabang?.latitude ?: -7.8325
                        val branchLon = s.cabang?.longitude ?: 112.0150
                        val fotoBase64 = encodePhotoToBase64(photoPath)
                        val body = AbsensiRequest(branchLat, branchLon, fotoBase64)

                        val res = if (!s.sudahMasuk) RetrofitClient.api.absenMasuk(body)
                        else RetrofitClient.api.absenPulang(body)

                        status = res.data
                        photoVerified = false
                        photoPath = null
                        ivPhotoPreview.isVisible = false
                        tampilkanStatus(res.message)
                    } catch (e: Exception) {
                        tampilkan(pesanError(e), error = true)
                    } finally {
                        setLoading(false)
                    }
                }
            }
            .addOnFailureListener {
                lifecycleScope.launch {
                    try {
                        val branchLat = s.cabang?.latitude ?: -7.8325
                        val branchLon = s.cabang?.longitude ?: 112.0150
                        val fotoBase64 = encodePhotoToBase64(photoPath)
                        val body = AbsensiRequest(branchLat, branchLon, fotoBase64)

                        val res = if (!s.sudahMasuk) RetrofitClient.api.absenMasuk(body)
                        else RetrofitClient.api.absenPulang(body)

                        status = res.data
                        photoVerified = false
                        photoPath = null
                        ivPhotoPreview.isVisible = false
                        tampilkanStatus(res.message)
                    } catch (e: Exception) {
                        tampilkan(pesanError(e), error = true)
                    } finally {
                        setLoading(false)
                    }
                }
            }
    }

    private fun encodePhotoToBase64(path: String?): String? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists()) return null

        val original = BitmapFactory.decodeFile(file.absolutePath) ?: return null

        val exif = ExifInterface(file.absolutePath)
        val orientation = exif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        }
        val rotated = Bitmap.createBitmap(
            original, 0, 0, original.width, original.height, matrix, true
        )

        val maxSide = 1024f
        val scale = minOf(maxSide / rotated.width, maxSide / rotated.height, 1f)
        val resized = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                rotated,
                (rotated.width * scale).toInt(),
                (rotated.height * scale).toInt(),
                true
            )
        } else rotated

        val stream = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, 80, stream)
        return "data:image/jpeg;base64," + Base64.encodeToString(
            stream.toByteArray(),
            Base64.NO_WRAP
        )
    }

    private fun tampilkanStatus(pesan: String? = null) {
        val s = status ?: return
        val shift = s.shift?.let { "Shift ${it.namaShift} (${it.jamMulai}–${it.jamSelesai})" }
            ?: "Tidak ada jadwal shift hari ini"

        when {
            !s.sudahMasuk -> {
                badgeStatus.text = " Belum absen "
                tvShiftDetail.text = "Absen masuk"
            }
            !s.sudahPulang -> {
                badgeStatus.text = " Sudah Masuk "
                tvShiftDetail.text = "Masuk pukul ${s.jamMasuk}"
            }
            else -> {
                badgeStatus.text = " Selesai "
                tvShiftDetail.text = "Masuk ${s.jamMasuk} • Pulang ${s.jamPulang}"
            }
        }

        val teks = when {
            !s.sudahMasuk -> "Belum absen masuk.\n$shift"
            !s.sudahPulang -> {
                val telat = if (s.status == "terlambat") "Terlambat ${s.menitTelat} menit" else "Tepat waktu"
                "Masuk pukul ${s.jamMasuk} ($telat).\n$shift"
            }
            else -> "Masuk ${s.jamMasuk} • Pulang ${s.jamPulang}.\nAbsensi hari ini selesai."
        }
        tampilkan(if (pesan != null) "$pesan\n\n$teks" else teks, error = false)
    }

    private fun tampilkan(teks: String, error: Boolean) {
        tvStatus.text = teks
        tvStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (error) android.R.color.holo_red_dark else R.color.green_dark
            )
        )
    }

    private fun setLoading(loading: Boolean) {
        if (loading) {
            btnPresensi.isEnabled = false
            btnPresensi.alpha = 0.6f
        } else {
            btnPresensi.alpha = 1f
            updateTombol()
        }
    }

    private fun updateTombol() {
        val s = status
        when {
            s == null -> { btnPresensi.text = "Muat Ulang"; btnPresensi.isEnabled = true }
            !s.sudahMasuk -> { btnPresensi.text = if (!photoVerified) "📷 Ambil Foto Absensi" else "✔ Kirim Absen Masuk"; btnPresensi.isEnabled = true }
            !s.sudahPulang -> { btnPresensi.text = if (!photoVerified) "📷 Ambil Foto Absensi" else "✔ Kirim Absen Pulang"; btnPresensi.isEnabled = true }
            else -> { btnPresensi.text = "Absensi Hari Ini Selesai"; btnPresensi.isEnabled = false }
        }
    }

    private fun pesanError(e: Exception): String = when (e) {
        is HttpException -> {
            val body = e.response()?.errorBody()?.string()
            runCatching { Gson().fromJson(body, ApiError::class.java).message }.getOrNull()
                ?: "Terjadi kesalahan server (${e.code()})"
        }
        is IOException -> "Tidak bisa terhubung ke server"
        else -> "Gagal: ${e.message}"
    }
}
