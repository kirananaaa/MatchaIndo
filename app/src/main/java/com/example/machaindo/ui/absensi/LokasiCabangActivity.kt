package com.example.machaindo.ui.absensi

import android.graphics.Color
import android.os.Bundle
import android.preference.PreferenceManager
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import com.example.machaindo.R
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon

class LokasiCabangActivity : AppCompatActivity() {

    private lateinit var mapView: MapView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        Configuration.getInstance().load(applicationContext, PreferenceManager.getDefaultSharedPreferences(applicationContext))
        Configuration.getInstance().userAgentValue = packageName
        
        setContentView(R.layout.activity_lokasi_cabang)

        mapView = findViewById(R.id.mapView)
        mapView.setTileSource(TileSourceFactory.OpenTopo)
        mapView.setMultiTouchControls(true)

        val mapController = mapView.controller
        mapController.setZoom(14.0)

        // 4 Cabang Matcha Indonesia sesuai gambar referensi
        val cabangList = listOf(
            Triple("Matcha Indonesia 1", "UIN Syekh Wasil, Ngronggo\nRadius: 50 m", GeoPoint(-7.8325, 112.0150)),
            Triple("Matcha Indonesia 2", "GOR Jayabaya, BanjarmLati\nRadius: 50 m", GeoPoint(-7.8050, 111.9800)),
            Triple("Matcha Indonesia 3", "Jl. Letjend Suprapto, Burengan\nRadius: 50 m", GeoPoint(-7.8250, 112.0100)),
            Triple("Matcha Indonesia 4", "SMAN 3 Kediri, Pesantren\nRadius: 50 m", GeoPoint(-7.8400, 112.0250))
        )

        mapController.setCenter(cabangList[0].third)

        cabangList.forEach { (title, snippet, point) ->
            // Marker
            val marker = Marker(mapView)
            marker.position = point
            marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            marker.title = title
            marker.snippet = snippet
            mapView.overlays.add(marker)

            // Polygon / Area 50m radius
            val circlePoints = ArrayList<GeoPoint>()
            val radiusInDegrees = 50.0 / 111320.0
            for (i in 0..360 step 10) {
                val radians = Math.toRadians(i.toDouble())
                val lat = point.latitude + radiusInDegrees * Math.cos(radians)
                val lon = point.longitude + radiusInDegrees * Math.sin(radians) / Math.cos(Math.toRadians(point.latitude))
                circlePoints.add(GeoPoint(lat, lon))
            }

            val polygon = Polygon().apply {
                points = circlePoints
                setFillColor(Color.argb(70, 78, 121, 67))
                setStrokeColor(Color.rgb(78, 121, 67))
                setStrokeWidth(4f)
            }
            mapView.overlays.add(polygon)
        }

        findViewById<Button>(R.id.btnBackMap).setOnClickListener {
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
    }

    override fun onPause() {
        super.onPause()
        mapView.onPause()
    }
}
