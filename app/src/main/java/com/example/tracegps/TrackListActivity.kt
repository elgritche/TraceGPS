package com.example.tracegps

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.tracegps.data.AppDatabase
import com.example.tracegps.data.PoiEntity
import com.example.tracegps.data.TrackEntity
import com.example.tracegps.databinding.ActivityTrackListBinding
import com.example.tracegps.export.GpxExporter
import com.example.tracegps.export.KmlExporter
import com.example.tracegps.export.ShareUtils
import com.example.tracegps.importer.GpxImporter
import com.example.tracegps.service.TrackSession
import com.example.tracegps.importer.KmlImporter
import com.example.tracegps.ui.TrackDisplayDialogs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TrackListActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTrackListBinding
    private lateinit var adapter: TrackAdapter
    private val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            importTrack(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTrackListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)

        adapter = TrackAdapter(
            onOpen = { track -> openTrack(track.id) },
            onOptions = { track -> showTrackOptions(track) },
            onExport = { track -> chooseExportFormat(track) },
            onShare = { track -> chooseShareFormat(track) },
            onDelete = { track -> confirmDelete(track.id) }
        )
        binding.recycler.layoutManager = LinearLayoutManager(this)
        binding.recycler.adapter = adapter

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                AppDatabase.get(this@TrackListActivity).trackDao().observeTracks().collect { tracks ->
                    adapter.submit(tracks, dateFormat)
                    binding.emptyView.visibility =
                        if (tracks.isEmpty()) View.VISIBLE else View.GONE
                }
            }
        }
    }

    private fun showTrackOptions(track: TrackEntity) {
        val dao = AppDatabase.get(this).trackDao()
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.options_titre, track.name))
            .setItems(
                arrayOf(
                    getString(R.string.option_renommer),
                    getString(R.string.option_affichage)
                )
            ) { _, which ->
                when (which) {
                    0 -> TrackDisplayDialogs.showRename(this, dao, track) { updated ->
                        adapter.refreshName(updated)
                    }
                    1 -> TrackDisplayDialogs.showSettings(this, dao, track) { }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun importTrack(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val fallbackName = queryFileName(uri)
                val imported = contentResolver.openInputStream(uri)?.use { stream ->
                    val sniff = stream.readBytes()
                    val content = String(sniff, Charsets.UTF_8)
                    if (content.contains("<gpx", ignoreCase = true)) {
                        GpxImporter.parse(sniff.inputStream(), fallbackName)
                    } else if (content.contains("<kml", ignoreCase = true)) {
                        KmlImporter.parse(sniff.inputStream(), fallbackName)
                    } else {
                        null
                    }
                } ?: throw IllegalArgumentException("unreadable")

                if (imported == null || imported.points.size < 2) {
                    throw IllegalArgumentException("no points")
                }

                val dao = AppDatabase.get(this@TrackListActivity).trackDao()
                val points = imported.points
                var distance = 0.0
                for (i in 1 until points.size) {
                    distance += TrackSession.distanceBetween(points[i - 1], points[i])
                }
                val track = TrackEntity(
                    name = imported.name,
                    startTime = points.first().time,
                    endTime = points.last().time,
                    distanceMeters = distance
                )
                val trackId = dao.insertTrack(track)
                dao.insertPoints(
                    points.map {
                        com.example.tracegps.data.TrackPointEntity(
                            trackId = trackId,
                            latitude = it.latitude,
                            longitude = it.longitude,
                            altitude = it.altitude,
                            time = it.time
                        )
                    }
                )
                if (imported.pois.isNotEmpty()) {
                    dao.insertPois(
                        imported.pois.map {
                            PoiEntity(
                                trackId = trackId,
                                typeId = null,
                                latitude = it.latitude,
                                longitude = it.longitude,
                                altitude = it.altitude,
                                time = it.time,
                                label = it.label,
                                iconKey = "marker"
                            )
                        }
                    )
                }
                runOnUiThread {
                    Toast.makeText(
                        this@TrackListActivity,
                        getString(
                            R.string.import_success,
                            imported.name,
                            points.size,
                            distance / 1000.0
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (_: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this@TrackListActivity,
                        R.string.import_error,
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun queryFileName(uri: Uri): String {
        var name = "Trace importée"
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) {
                name = cursor.getString(index)?.removeSuffix(".gpx")?.removeSuffix(".kml")
                    ?: name
            }
        }
        return name
    }

    private fun openTrack(trackId: Long) {
        val intent = Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_TRACK_ID, trackId)
        startActivity(intent)
        finish()
    }

    private fun chooseExportFormat(track: TrackEntity) {
        AlertDialog.Builder(this)
            .setTitle(R.string.exporter_format_titre)
            .setItems(
                arrayOf(
                    getString(R.string.partager_gpx),
                    getString(R.string.partager_kml)
                )
            ) { _, which ->
                if (which == 0) exportTrack(track, ShareUtils.FORMAT_GPX)
                else exportTrack(track, ShareUtils.FORMAT_KML)
            }
            .show()
    }

    private fun exportTrack(track: TrackEntity, format: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val dao = AppDatabase.get(this@TrackListActivity).trackDao()
            val points = dao.getPoints(track.id)
            val pois = dao.getPois(track.id)
            val file = if (format == ShareUtils.FORMAT_GPX) {
                GpxExporter.export(this@TrackListActivity, track, points, pois)
            } else {
                KmlExporter.export(this@TrackListActivity, track, points, pois)
            }
            runOnUiThread {
                android.widget.Toast.makeText(
                    this@TrackListActivity,
                    getString(R.string.gpx_exported, file.name),
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun chooseShareFormat(track: TrackEntity) {
        AlertDialog.Builder(this)
            .setTitle(R.string.partager_format_titre)
            .setItems(
                arrayOf(
                    getString(R.string.partager_gpx),
                    getString(R.string.partager_kml)
                )
            ) { _, which ->
                if (which == 0) shareTrack(track, ShareUtils.FORMAT_GPX)
                else shareTrack(track, ShareUtils.FORMAT_KML)
            }
            .show()
    }

    private fun shareTrack(track: TrackEntity, format: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val dao = AppDatabase.get(this@TrackListActivity).trackDao()
            val points = dao.getPoints(track.id)
            val pois = dao.getPois(track.id)
            val file = ShareUtils.toShareableFile(this@TrackListActivity, format, track, points, pois)
            runOnUiThread {
                ShareUtils.share(
                    this@TrackListActivity,
                    getString(R.string.partager_titre, track.name),
                    file
                )
            }
        }
    }

    private fun confirmDelete(trackId: Long) {
        AlertDialog.Builder(this)
            .setTitle(R.string.supprimer_titre)
            .setMessage(R.string.supprimer_message)
            .setPositiveButton(R.string.supprimer) { _, _ ->
                lifecycleScope.launch(Dispatchers.IO) {
                    val dao = AppDatabase.get(this@TrackListActivity).trackDao()
                    dao.deletePoints(trackId)
                    dao.deletePois(trackId)
                    dao.deleteTrack(trackId)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_track_list, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_import -> {
                importLauncher.launch(
                    arrayOf(
                        "application/gpx+xml",
                        "application/vnd.google-earth.kml+xml",
                        "application/xml",
                        "text/xml",
                        "application/octet-stream"
                    )
                )
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }
}
