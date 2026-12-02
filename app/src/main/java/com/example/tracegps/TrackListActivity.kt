package com.example.tracegps

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.tracegps.data.AppDatabase
import com.example.tracegps.databinding.ActivityTrackListBinding
import com.example.tracegps.export.GpxExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TrackListActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTrackListBinding
    private lateinit var adapter: TrackAdapter
    private val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTrackListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = TrackAdapter(
            onOpen = { track -> openTrack(track.id) },
            onExport = { track -> exportTrack(track.id) },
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

    private fun openTrack(trackId: Long) {
        val intent = Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_TRACK_ID, trackId)
        startActivity(intent)
        finish()
    }

    private fun exportTrack(trackId: Long) {
        lifecycleScope.launch(Dispatchers.IO) {
            val dao = AppDatabase.get(this@TrackListActivity).trackDao()
            val track = dao.getTrack(trackId) ?: return@launch
            val points = dao.getPoints(trackId)
            val file = GpxExporter.export(this@TrackListActivity, track, points)
            runOnUiThread {
                android.widget.Toast.makeText(
                    this@TrackListActivity,
                    getString(R.string.gpx_exported, file.name),
                    android.widget.Toast.LENGTH_LONG
                ).show()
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
                    dao.deleteTrack(trackId)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
