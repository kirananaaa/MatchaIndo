package com.example.machaindo.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.machaindo.MainActivity
import com.example.machaindo.R
import com.example.machaindo.CupStockActivity
import com.example.machaindo.ui.stok.StokActivity
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.google.firebase.messaging.FirebaseMessaging

class MyFirebaseMessagingService : FirebaseMessagingService() {

    companion object {
        const val CHANNEL_ID = "matcha_notif_channel"   // sama dengan FcmService.php

        // Panggil juga dari MainActivity.onCreate agar channel sudah ada sebelum notifikasi pertama
        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID, "Notifikasi Sistem", NotificationManager.IMPORTANCE_HIGH
                )
                context.getSystemService(NotificationManager::class.java)
                    .createNotificationChannel(channel)
            }
        }
    }

    // Dipanggil saat aplikasi di FOREGROUND. Saat di background, sistem menampilkan notifikasi sendiri.
    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        val title = remoteMessage.notification?.title
            ?: remoteMessage.data["title"] ?: "Pemberitahuan Baru"
        val body = remoteMessage.notification?.body
            ?: remoteMessage.data["body"] ?: ""
        sendNotification(title, body, remoteMessage.data)
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        FirebaseMessaging.getInstance().subscribeToTopic("menu_update")
        FirebaseMessaging.getInstance().subscribeToTopic("stok_update")
    }

    private fun sendNotification(title: String, messageBody: String, data: Map<String, String> = emptyMap()) {
        // Android 13+ : tanpa izin POST_NOTIFICATIONS notifikasi tidak akan tampil
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        ensureChannel(this)

        val destination = when (data["type"]) {
            "stok_cup" -> CupStockActivity::class.java
            "stok" -> StokActivity::class.java
            else -> MainActivity::class.java
        }
        val intent = Intent(this, destination).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(messageBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(messageBody))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        getSystemService(NotificationManager::class.java)
            .notify(System.currentTimeMillis().toInt(), notification)
    }
}