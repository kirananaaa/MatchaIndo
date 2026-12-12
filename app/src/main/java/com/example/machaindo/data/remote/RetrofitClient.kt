package com.example.machaindo.data.remote

import com.example.machaindo.data.local.TokenManager
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

object RetrofitClient {
    // Gunakan "http://10.0.2.2:8000/api/" untuk Android Emulator (10.0.2.2 = localhost PC)
    // Atau gunakan URL Ngrok (misal: "https://xxxx.ngrok-free.app/api/") jika menggunakan HP Asli di jaringan kampus (POLINEMA)
    private const val BASE_URL = "http://192.168.1.8:8000/api/"

    private val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .addHeader("Accept", "application/json")
                .apply {
                    TokenManager.token?.let { addHeader("Authorization", "Bearer $it") }
                }
                .build()
            chain.proceed(request)
        }
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                redactHeader("Authorization")
                level = HttpLoggingInterceptor.Level.BODY
            }
        )
        .build()

    val api: ApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }
}
