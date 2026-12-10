package com.example.machaindo

import android.content.Intent
import androidx.activity.ComponentActivity
import com.google.android.material.bottomnavigation.BottomNavigationView

object BottomNavigationCoordinator {
    fun bind(activity: ComponentActivity, navigation: BottomNavigationView, selectedItemId: Int) {
        navigation.selectedItemId = selectedItemId
        navigation.setOnItemSelectedListener { item ->
            val destination = when (item.itemId) {
                R.id.nav_dashboard -> PttDashboardActivity::class.java
                R.id.nav_transaction -> TransactionActivity::class.java
                R.id.nav_history -> TransactionHistoryActivity::class.java
                R.id.nav_stock -> CupStockActivity::class.java
                else -> return@setOnItemSelectedListener false
            }
            if (destination != activity::class.java) {
                activity.startActivity(
                    Intent(activity, destination).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                )
            }
            true
        }
        navigation.setOnItemReselectedListener { }
    }
}
