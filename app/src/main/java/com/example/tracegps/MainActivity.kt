package com.example.tracegps

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.tracegps.data.AppDatabase
import com.example.tracegps.data.GpsPoint
import com.example.tracegps.data.TrackDao
import com.example.tracegps.data.TrackEntity
import com.example.tracegps.data.TrackPointEntity
import com.example.tracegps.databinding.ActivityMainBinding
import com.example.tracegps.export.GpxExporter
import com.example.tracegps.export.KmlExporter
import com.example.tracegps.export.ShareUtils
import com.example.tracegps.service.TrackSession
import com.example.tracegps.service.TrackingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var polyline: Polyline? = null
    private var marker: Marker? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) {
            startTracking()
        } else {
            Toast.makeText(this, R.string.permission_denied, Toast.LENGTH_LONG).show()
        }
    }

    private val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = packageName
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)

        setupMap()
        setupButtons()
        observeSession()
        val trackId = intent.getLongExtra(EXTRA_TRACK_ID, -1L)
        if (trackId != -1L) {
            displaySavedTrack(trackId)
        }
    }

    private fun setupMap() {
        binding.map.setTileSource(TileSourceFactory.MAPNIK)
        binding.map.setMultiTouchControls(true)
        binding.map.controller.setZoom(17.0)
    }

    private fun setupButtons() {
        binding.buttonToggle.setOnClickListener {
            if (TrackSession.state.value.tracking) {
                stopTracking()
            } else {
                checkPermissionsAndStart()
            }
        }
        binding.buttonSave.setOnClickListener { saveTrack() }
        binding.buttonCenter.setOnClickListener { centerOnLastPoint() }
    }

    private fun observeSession() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                TrackSession.state.collect { state ->
                    updateUi(state)
                }
            }
        }
    }

    private fun updateUi(state: TrackSession.State) {
        binding.buttonToggle.setText(
            if (state.tracking) R.string.arreter else R.string.demarrer
        )
        binding.buttonSave.isEnabled = state.points.size >= 2 && !state.tracking
        binding.textDistance.text = getString(
            R.string.distance_format, state.distanceMeters / 1000.0
        )
        binding.textSpeed.text = getString(
            R.string.speed_format, state.speedKmh
        )
        binding.textAvgSpeed.text = getString(
            R.string.speed_avg_format, state.avgSpeedKmh, state.maxSpeedKmh
        )
        binding.textElevation.text = getString(
            R.string.elevation_format, state.elevationGainMeters
        )
        binding.textPointCount.text = getString(R.string.points_format, state.points.size)

        state.lastPoint?.let { point ->
            drawPoint(point)
        }
        redrawPolyline(state.points.map { GeoPoint(it.latitude, it.longitude) })
    }

    private fun drawPoint(point: GpsPoint) {
        val geo = GeoPoint(point.latitude, point.longitude)
        if (marker == null) {
            marker = Marker(binding.map).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                binding.map.overlays.add(this)
            }
        }
        marker?.position = geo
        if (TrackSession.state.value.tracking) {
            binding.map.controller.animateTo(geo)
        }
        binding.map.invalidate()
    }

    private fun redrawPolyline(points: List<GeoPoint>) {
        if (points.size < 2) return
        if (polyline == null) {
            polyline = Polyline().apply {
                outlinePaint.strokeWidth = 8f
                outlinePaint.strokeColor = ContextCompat.getColor(
                    this@MainActivity, R.color.trace_red
                )
                binding.map.overlays.add(this)
            }
        }
        polyline?.setPoints(points)
        binding.map.invalidate()
    }

    private fun centerOnLastPoint() {
        val last = TrackSession.state.value.lastPoint ?: return
        binding.map.controller.animateTo(GeoPoint(last.latitude, last.longitude))
    }

    private fun checkPermissionsAndStart() {
        val needed = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            startTracking()
        } else {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun startTracking() {
        TrackSession.clear()
        polyline?.let { binding.map.overlays.remove(it) }
        polyline = null
        marker?.let { binding.map.overlays.remove(it) }
        marker = null
        val intent = Intent(this, TrackingService::class.java)
            .setAction(TrackingService.ACTION_START)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopTracking() {
        val intent = Intent(this, TrackingService::class.java)
            .setAction(TrackingService.ACTION_STOP)
        startService(intent)
    }

    private fun saveTrack() {
        val state = TrackSession.state.value
        if (state.points.size < 2) return
        val points = state.points

        lifecycleScope.launch(Dispatchers.IO) {
            val track = TrackEntity(
                name = getString(
                    R.string.default_track_name,
                    dateFormat.format(Date(points.first().time))
                ),
                startTime = points.first().time,
                endTime = points.last().time,
                distanceMeters = state.distanceMeters,
                elevationGainMeters = state.elevationGainMeters,
                avgSpeedKmh = state.avgSpeedKmh,
                maxSpeedKmh = state.maxSpeedKmh,
                durationMs = state.durationMs,
                gpxPath = null
            )
            val dao = AppDatabase.get(this@MainActivity).trackDao()
            val trackId = dao.insertTrack(track)
            val savedTrack = track.copy(id = trackId)
            dao.insertPoints(
                points.map {
                    TrackPointEntity(
                        trackId = trackId,
                        latitude = it.latitude,
                        longitude = it.longitude,
                        altitude = it.altitude,
                        time = it.time
                    )
                }
            )
            val storedPoints = dao.getPoints(trackId)
            GpxExporter.export(this@MainActivity, savedTrack, storedPoints)
            KmlExporter.export(this@MainActivity, savedTrack, storedPoints)
            runOnUiThread {
                showShareDialogAfterSave(savedTrack, dao)
            }
        }
    }

    private fun showShareDialogAfterSave(track: TrackEntity, dao: TrackDao) {
        AlertDialog.Builder(this)
            .setTitle(R.string.trace_enregistree)
            .setMessage(R.string.partager_question)
            .setPositiveButton(R.string.partager_gpx) { _, _ ->
                shareTrack(track, dao, ShareUtils.FORMAT_GPX)
            }
            .setNeutralButton(R.string.partager_kml) { _, _ ->
                shareTrack(track, dao, ShareUtils.FORMAT_KML)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        TrackSession.clear()
    }

    private fun shareTrack(track: TrackEntity, dao: TrackDao, format: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val points = dao.getPoints(track.id)
            val file = ShareUtils.toShareableFile(this@MainActivity, format, track, points)
            runOnUiThread {
                ShareUtils.share(
                    this@MainActivity,
                    getString(R.string.partager_titre, track.name),
                    file
                )
            }
        }
    }

    private fun displaySavedTrack(trackId: Long) {
        lifecycleScope.launch(Dispatchers.IO) {
            val dao = AppDatabase.get(this@MainActivity).trackDao()
            val track = dao.getTrack(trackId) ?: return@launch
            val points = dao.getPoints(trackId)
            runOnUiThread {
                if (points.isEmpty()) return@runOnUiThread
                polyline?.let { binding.map.overlays.remove(it) }
                polyline = Polyline().apply {
                    outlinePaint.strokeWidth = 8f
                    outlinePaint.strokeColor =
                        ContextCompat.getColor(this@MainActivity, R.color.trace_red)
                    setPoints(points.map { GeoPoint(it.latitude, it.longitude) })
                    binding.map.overlays.add(this)
                }
                val last = points.last()
                binding.map.controller.setZoom(15.0)
                binding.map.controller.animateTo(GeoPoint(last.latitude, last.longitude))
                binding.textDistance.text = getString(
                    R.string.distance_format, track.distanceMeters / 1000.0
                )
                binding.textSpeed.text = getString(R.string.speed_format, 0.0)
                binding.textAvgSpeed.text = getString(
                    R.string.speed_avg_format, track.avgSpeedKmh, track.maxSpeedKmh
                )
                binding.textElevation.text = getString(
                    R.string.elevation_format, track.elevationGainMeters
                )
                binding.textPointCount.text = getString(R.string.points_format, points.size)
                binding.buttonSave.isEnabled = false
                binding.map.invalidate()
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_traces -> {
                startActivity(Intent(this, TrackListActivity::class.java))
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    override fun onBackPressed() {
        if (TrackSession.state.value.tracking) {
            AlertDialog.Builder(this)
                .setTitle(R.string.quitter_titre)
                .setMessage(R.string.quitter_message)
                .setPositiveButton(R.string.quitter_ok) { _, _ ->
                    stopTracking()
                    TrackSession.clear()
                    finish()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        } else {
            super.onBackPressed()
        }
    }

    override fun onResume() {
        super.onResume()
        binding.map.onResume()
    }

    override fun onPause() {
        binding.map.onPause()
        super.onPause()
    }

    companion object {
        const val EXTRA_TRACK_ID = "track_id"
    }
}
