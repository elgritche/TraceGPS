package com.example.tracegps

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.tracegps.data.AppDatabase
import com.example.tracegps.data.DouglasPeucker
import com.example.tracegps.data.GpsPoint
import com.example.tracegps.data.PoiEntity
import com.example.tracegps.data.PoiTypeEntity
import com.example.tracegps.data.TrackDao
import com.example.tracegps.data.TrackEntity
import com.example.tracegps.data.TrackPointEntity
import com.example.tracegps.databinding.ActivityMainBinding
import com.example.tracegps.export.GpxExporter
import com.example.tracegps.export.KmlExporter
import com.example.tracegps.export.ShareUtils
import com.example.tracegps.importer.ImportedPoi
import com.example.tracegps.importer.KmlImporter
import com.example.tracegps.navigation.Navigator
import org.mapsforge.map.rendertheme.InternalRenderTheme
import com.example.tracegps.service.TrackSession
import com.example.tracegps.service.TrackSession.SessionPoi
import com.example.tracegps.service.TrackingService
import com.example.tracegps.ui.PoiDialogs
import com.example.tracegps.ui.PoiIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.mapsforge.MapsForgeTileProvider
import org.osmdroid.mapsforge.MapsForgeTileSource
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.BoundingBox
import org.osmdroid.tileprovider.util.SimpleRegisterReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val polylines = mutableListOf<Polyline>()
    private val poiMarkers = mutableListOf<Marker>()
    private var marker: Marker? = null
    private var trackPolyline: Polyline? = null
    private var navMode = false
    private var navPoints: List<GpsPoint> = emptyList()
    private var navTotalKm = 0.0
    private var currentTrackId = -1L
    private val navigator = Navigator(this)

    // Radars chargés depuis un fichier KML (menu ⋮ → Radars)
    private var radars: List<ImportedPoi> = emptyList()
    private val lastRadarWarnTimes = mutableMapOf<String, Long>()
    private val radarMarkers = mutableListOf<Marker>()
    private var toneGenerator: ToneGenerator? = null

    // POI autonomes (créés hors enregistrement, trackId = -1)
    private val standalonePoiMarkers = mutableListOf<Marker>()

    private val radarLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { loadRadarsFromUri(it) }
    }

    // Carte vectorielle Mapsforge (.map hors ligne)
    private var vectorActive = false

    private val vectorMapLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { importVectorMap(it) }
    }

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
        // NB : le User-Agent osmdroid est défini UNE SEULE FOIS dans TraceGpsApp
        // (format conforme OSM). Ne PAS le réécraser ici avec packageName :
        // les identifiants génériques com.example.* sont bloqués par OpenStreetMap.
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)

        setupMap()
        setupButtons()
        observeSession()
        seedDefaultPoiTypes()
        loadSavedRadars()
        redrawStandalonePois()
        applyVectorMapIfSaved()
        val trackId = intent.getLongExtra(EXTRA_TRACK_ID, -1L)
        if (trackId != -1L) {
            displaySavedTrack(trackId)
        }
    }

    private fun setupMap() {
        binding.map.setTileSource(osmFranceTileSource())
        binding.map.setMultiTouchControls(true)
        binding.map.setUseDataConnection(true)
        binding.map.minZoomLevel = 3.0
        binding.map.maxZoomLevel = 19.0
        binding.map.controller.setZoom(17.0)
        // Contournement : sur certains GPU (Adreno + Vulkan/MIUI), le shader de
        // dessin des tuiles échoue ("Shader compilation failed") et les tuiles
        // restent invisibles alors qu'elles sont bien en cache. Le rendu logiciel
        // contourne le GPU pour la carte.
        binding.map.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
    }

    /**
     * Serveur de tuiles communautaire OSM-France (même style carto que Mapnik).
     * Utilisé en remplacement de tile.openstreetmap.org : le serveur officiel
     * bloque agressivement les applications (403 "Access blocked") dès que
     * l'usage s'écarte de sa politique très stricte, y compris avec un
     * User-Agent conforme. OSM-France est plus adapté aux applis de suivi GPS.
     */
    private fun osmFranceTileSource(): OnlineTileSourceBase = XYTileSource(
        "OSM-France",
        0, 19,
        256,
        ".png",
        arrayOf(
            "https://a.tile.openstreetmap.fr/osmfr/",
            "https://b.tile.openstreetmap.fr/osmfr/",
            "https://c.tile.openstreetmap.fr/osmfr/"
        )
    )

    private fun setupButtons() {
        binding.buttonToggle.setOnClickListener {
            if (TrackSession.state.value.tracking) {
                stopTracking()
            } else {
                checkPermissionsAndStart()
            }
        }
        binding.buttonPause.setOnClickListener {
            if (TrackSession.state.value.paused) {
                TrackSession.resume()
            } else {
                TrackSession.pause()
            }
        }
        binding.buttonPoi.setOnClickListener { showPoiPicker() }
        binding.buttonFollow.setOnClickListener { showFollowDialog() }
        binding.buttonSave.setOnClickListener { saveTrack() }
        binding.buttonCenter.setOnClickListener { centerOnLastPoint() }
    }

    private fun showPoiPicker() {
        val last = TrackSession.state.value.lastPoint
        if (last == null) {
            Toast.makeText(this, R.string.poi_pas_de_position, Toast.LENGTH_SHORT).show()
            return
        }
        PoiDialogs.showTypePicker(this, AppDatabase.get(this).trackDao()) { type ->
            val point = TrackSession.state.value.lastPoint ?: return@showTypePicker
            TrackSession.addPoi(
                SessionPoi(
                    typeId = type.id,
                    typeName = type.name,
                    iconKey = type.iconKey,
                    latitude = point.latitude,
                    longitude = point.longitude,
                    altitude = point.altitude,
                    time = point.time
                )
            )
            Toast.makeText(this, getString(R.string.poi_ajoute, type.name), Toast.LENGTH_SHORT).show()
        }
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
        if (navMode && !state.tracking) {
            navMode = false
            navigator.stop()
            binding.textNav.visibility = View.GONE
            binding.buttonFollow.visibility = View.GONE
        }
        if (navMode && state.tracking) {
            state.lastPoint?.let { point ->
                navigator.onGpsUpdate(point)?.let { info ->
                    binding.textNav.text = getString(
                        R.string.nav_format,
                        info.progressMeters / 1000.0,
                        navTotalKm,
                        info.remainingMeters / 1000.0,
                        info.deviationMeters
                    )
                }
            }
        }
        if (state.tracking) {
            state.lastPoint?.let { checkRadars(it) }
        }
        binding.buttonToggle.setText(
            if (state.tracking) R.string.arreter else R.string.demarrer
        )
        binding.buttonPause.visibility = if (state.tracking) View.VISIBLE else View.GONE
        binding.buttonPause.setText(if (state.paused) R.string.reprendre else R.string.pause)
        binding.buttonPoi.visibility = if (state.tracking) View.VISIBLE else View.GONE
        binding.buttonSave.isEnabled = state.pointCount >= 2 && !state.tracking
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
        binding.textPointCount.text = getString(R.string.points_format, state.pointCount)

        state.lastPoint?.let { point ->
            drawPoint(point)
        }
        redrawPolylines(state.segments)
        redrawPois(state.pois)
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

    private fun redrawPolylines(segments: List<List<GpsPoint>>) {
        for (line in polylines) {
            binding.map.overlays.remove(line)
        }
        polylines.clear()
        for (segment in segments) {
            if (segment.size < 2) continue
            val polyline = Polyline().apply {
                outlinePaint.strokeWidth = 8f
                outlinePaint.color = ContextCompat.getColor(
                    this@MainActivity, R.color.trace_red
                )
                setPoints(segment.map { GeoPoint(it.latitude, it.longitude) })
                binding.map.overlays.add(this)
            }
            polylines.add(polyline)
        }
        binding.map.invalidate()
    }

    private fun redrawPois(pois: List<SessionPoi>) {
        if (pois.isEmpty() && navMode) return
        for (poiMarker in poiMarkers) {
            binding.map.overlays.remove(poiMarker)
        }
        poiMarkers.clear()
        for (poi in pois) {
            val poiMarker = Marker(binding.map).apply {
                position = GeoPoint(poi.latitude, poi.longitude)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                title = poi.typeName
                icon = ContextCompat.getDrawable(this@MainActivity, PoiIcons.iconRes(poi.iconKey))
                binding.map.overlays.add(this)
            }
            poiMarkers.add(poiMarker)
        }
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

    private fun startTracking(keepLoadedOverlays: Boolean = false) {
        TrackSession.clear()
        for (line in polylines) {
            binding.map.overlays.remove(line)
        }
        polylines.clear()
        if (!keepLoadedOverlays) {
            for (poiMarker in poiMarkers) {
                binding.map.overlays.remove(poiMarker)
            }
            poiMarkers.clear()
            trackPolyline?.let { binding.map.overlays.remove(it) }
            trackPolyline = null
        }
        marker?.let { binding.map.overlays.remove(it) }
        marker = null
        binding.buttonFollow.visibility = View.GONE
        val intent = Intent(this, TrackingService::class.java)
            .setAction(TrackingService.ACTION_START)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun showFollowDialog() {
        val prefs = getSharedPreferences(PREFS_NAV, MODE_PRIVATE)
        val view = layoutInflater.inflate(R.layout.dialog_follow, null)
        val voiceCheck = view.findViewById<android.widget.CheckBox>(R.id.checkVoice)
        voiceCheck.isChecked = prefs.getBoolean(PREF_VOICE, true)
        AlertDialog.Builder(this)
            .setTitle(R.string.suivre_titre)
            .setMessage(R.string.suivre_message)
            .setView(view)
            .setPositiveButton(R.string.suivre) { _, _ ->
                prefs.edit().putBoolean(PREF_VOICE, voiceCheck.isChecked).apply()
                startNavigation(voiceCheck.isChecked)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun startNavigation(voice: Boolean) {
        if (navPoints.size < 2) return
        navMode = true
        binding.textNav.visibility = View.VISIBLE
        navigator.start(navPoints, voice)
        startTracking(keepLoadedOverlays = true)
    }

    private fun stopTracking() {
        val intent = Intent(this, TrackingService::class.java)
            .setAction(TrackingService.ACTION_STOP)
        startService(intent)
    }

    private fun saveTrack() {
        val state = TrackSession.state.value
        if (state.pointCount < 2) return
        val points = state.points
        val pois = state.pois
        // Simplification Douglas-Peucker : les points redondants (alignés à
        // moins de 3 m du tracé) ne sont pas stockés ; le tracé visuel reste
        // identique et le GPX/KML exporté est bien plus léger.
        val simplifiedPoints = DouglasPeucker.simplify(points)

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
                simplifiedPoints.map {
                    TrackPointEntity(
                        trackId = trackId,
                        latitude = it.latitude,
                        longitude = it.longitude,
                        altitude = it.altitude,
                        time = it.time
                    )
                }
            )
            if (pois.isNotEmpty()) {
                dao.insertPois(
                    pois.map {
                        PoiEntity(
                            trackId = trackId,
                            typeId = it.typeId,
                            latitude = it.latitude,
                            longitude = it.longitude,
                            altitude = it.altitude,
                            time = it.time,
                            label = it.label ?: it.typeName,
                            iconKey = it.iconKey
                        )
                    }
                )
            }
            val storedPoints = dao.getPoints(trackId)
            val storedPois = dao.getPois(trackId)
            GpxExporter.export(this@MainActivity, savedTrack, storedPoints, storedPois)
            KmlExporter.export(this@MainActivity, savedTrack, storedPoints, storedPois)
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
            val pois = dao.getPois(track.id)
            val file = ShareUtils.toShareableFile(
                this@MainActivity, format, track, points, pois
            )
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
            val pois = dao.getPois(trackId)
            runOnUiThread {
                if (points.isEmpty()) return@runOnUiThread
                currentTrackId = trackId
                navPoints = points.map {
                    GpsPoint(it.latitude, it.longitude, it.altitude, it.time)
                }
                navTotalKm = track.distanceMeters / 1000.0
                for (line in polylines) {
                    binding.map.overlays.remove(line)
                }
                polylines.clear()
                trackPolyline?.let { binding.map.overlays.remove(it) }
                val polyline = Polyline().apply {
                    outlinePaint.strokeWidth = track.strokeWidth
                    outlinePaint.color = track.color
                    setPoints(points.map { GeoPoint(it.latitude, it.longitude) })
                    binding.map.overlays.add(this)
                }
                trackPolyline = polyline
                for (poiMarker in poiMarkers) {
                    binding.map.overlays.remove(poiMarker)
                }
                poiMarkers.clear()
                for (poi in pois) {
                    val poiMarker = Marker(binding.map).apply {
                        position = GeoPoint(poi.latitude, poi.longitude)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        title = poi.label
                        icon = ContextCompat.getDrawable(
                            this@MainActivity, PoiIcons.iconRes(poi.iconKey)
                        )
                        binding.map.overlays.add(this)
                    }
                    poiMarkers.add(poiMarker)
                }
                // Zoom automatique sur l'ensemble de la trace (bounding box)
                val box = BoundingBox.fromGeoPoints(points.map { GeoPoint(it.latitude, it.longitude) })
                binding.map.post {
                    binding.map.zoomToBoundingBox(box.increaseByScale(1.2f), false)
                }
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
                binding.buttonPause.visibility = View.GONE
                binding.buttonPoi.visibility = View.GONE
                binding.buttonFollow.visibility =
                    if (TrackSession.state.value.tracking) View.GONE else View.VISIBLE
                binding.map.invalidate()
            }
        }
    }

    private fun defaultPoiTypes(): List<PoiTypeEntity> = listOf(
        PoiTypeEntity(name = getString(R.string.poi_type_source), iconKey = "water"),
        PoiTypeEntity(name = getString(R.string.poi_type_point_de_vue), iconKey = "view"),
        PoiTypeEntity(name = getString(R.string.poi_type_danger), iconKey = "danger"),
        PoiTypeEntity(name = getString(R.string.poi_type_bivouac), iconKey = "camp"),
        PoiTypeEntity(name = getString(R.string.poi_type_photo), iconKey = "photo"),
        PoiTypeEntity(name = getString(R.string.poi_type_parking), iconKey = "parking"),
        PoiTypeEntity(name = getString(R.string.poi_type_arbre), iconKey = "tree"),
        PoiTypeEntity(name = getString(R.string.poi_type_spot), iconKey = "spot"),
        PoiTypeEntity(name = getString(R.string.poi_type_passerelle), iconKey = "bridge")
    )

    private fun seedDefaultPoiTypes() {
        lifecycleScope.launch(Dispatchers.IO) {
            val dao = AppDatabase.get(this@MainActivity).trackDao()
            val prefs = getSharedPreferences("seed_prefs", MODE_PRIVATE)
            val seedVersion = prefs.getInt("poi_seed_version", 0)
            if (seedVersion >= POI_SEED_VERSION) return@launch
            if (seedVersion == 0 && dao.countPoiTypes() == 0) {
                // Installation neuve : insérer la liste complète
                defaultPoiTypes().forEach { dao.insertPoiType(it) }
            } else {
                // Mise à niveau : ajouter les nouveaux types, retirer les obsolètes
                // (sauf s'ils sont référencés par des POI enregistrés)
                val defaults = defaultPoiTypes()
                val existing = dao.getPoiTypes()
                val existingNames = existing.map { it.name }.toSet()
                defaults.filter { it.name !in existingNames }.forEach { dao.insertPoiType(it) }
                val defaultNames = defaults.map { it.name }.toSet()
                existing
                    .filter { it.name !in defaultNames }
                    .filter { dao.countPoisOfType(it.id) == 0 }
                    .forEach { dao.deletePoiType(it.id) }
            }
            prefs.edit().putInt("poi_seed_version", POI_SEED_VERSION).apply()
        }
    }

    private fun confirmOfflineDownload() {
        AlertDialog.Builder(this)
            .setTitle(R.string.menu_offline)
            .setMessage(R.string.offline_confirmation)
            .setPositiveButton(android.R.string.ok) { _, _ -> downloadVisibleArea() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /**
     * Télécharge en arrière-plan toutes les tuiles de la zone visible
     * (du zoom actuel - 1 jusqu'au zoom actuel + 1, borné à 13..17)
     * pour permettre l'affichage de la carte sans connexion Internet.
     * Plage volontairement limitée : OSM interdit le téléchargement massif
     * (bulk downloading), qui déclenche un blocage temporaire de l'adresse IP.
     */
    private fun downloadVisibleArea() {
        val cacheManager = CacheManager(binding.map)
        val box = binding.map.boundingBox
        val currentZoom = binding.map.zoomLevelDouble.toInt()
        val zoomMin = (currentZoom - 1).coerceIn(13, 17)
        val zoomMax = (currentZoom + 1).coerceIn(13, 17)
        Toast.makeText(this, R.string.offline_lancement, Toast.LENGTH_SHORT).show()
        cacheManager.downloadAreaAsync(
            this, box, zoomMin, zoomMax,
            object : CacheManager.CacheManagerCallback {
                override fun onTaskComplete() {
                    Toast.makeText(this@MainActivity, R.string.offline_termine, Toast.LENGTH_LONG).show()
                    binding.map.invalidate()
                }

                override fun onTaskFailed(errors: Int) {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.offline_echec, errors),
                        Toast.LENGTH_LONG
                    ).show()
                }

                override fun updateProgress(
                    progress: Int,
                    currentZoomLevel: Int,
                    zoomMin: Int,
                    zoomMax: Int
                ) {
                    // progression silencieuse : la notification de fin suffit
                }

                override fun downloadStarted() {}

                override fun setPossibleTilesInArea(total: Int) {}
            }
        )
    }

    // ---------- POI autonomes (hors enregistrement) ----------

    /**
     * Crée un POI au centre de la carte (fonctionne même sans trace ni GPS) :
     * on choisit le type, le POI est stocké en base (trackId = -1) et affiché.
     */
    private fun addPoiAtMapCenter() {
        PoiDialogs.showTypePicker(this, AppDatabase.get(this).trackDao()) { type ->
            val center = binding.map.mapCenter
            lifecycleScope.launch(Dispatchers.IO) {
                AppDatabase.get(this@MainActivity).trackDao().insertPoi(
                    PoiEntity(
                        trackId = -1L,
                        typeId = type.id,
                        latitude = center.latitude,
                        longitude = center.longitude,
                        altitude = 0.0,
                        time = System.currentTimeMillis(),
                        label = type.name,
                        iconKey = type.iconKey
                    )
                )
                runOnUiThread {
                    redrawStandalonePois()
                    Toast.makeText(this@MainActivity, R.string.poi_ajoute_carte, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /** Affiche les POI autonomes (trackId = -1) sur la carte. */
    private fun redrawStandalonePois() {
        for (marker in standalonePoiMarkers) {
            binding.map.overlays.remove(marker)
        }
        standalonePoiMarkers.clear()
        lifecycleScope.launch(Dispatchers.IO) {
            val pois = AppDatabase.get(this@MainActivity).trackDao().getPois(-1L)
            runOnUiThread {
                for (poi in pois) {
                    val marker = Marker(binding.map).apply {
                        position = GeoPoint(poi.latitude, poi.longitude)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        title = poi.label
                        icon = ContextCompat.getDrawable(
                            this@MainActivity, PoiIcons.iconRes(poi.iconKey)
                        )
                        binding.map.overlays.add(this)
                    }
                    standalonePoiMarkers.add(marker)
                }
                binding.map.invalidate()
            }
        }
    }

    // ---------- Carte vectorielle Mapsforge (.map hors ligne) ----------

    /** Ré-active la dernière carte vectorielle chargée, si présente. */
    private fun applyVectorMapIfSaved() {
        val path = getSharedPreferences(PREFS_MAIN, MODE_PRIVATE).getString(KEY_VECTOR_MAP, null)
            ?: return
        val file = File(path)
        if (file.exists()) {
            try {
                activateVectorMap(file)
            } catch (_: Exception) {
                vectorActive = false
            }
        }
    }

    /**
     * Copie le fichier .map choisi dans le stockage privé de l'application
     * (un URI content:// ne peut pas être ouvert par Mapsforge directement),
     * puis active le rendu vectoriel.
     */
    private fun importVectorMap(uri: Uri) {
        Toast.makeText(this, R.string.map_vector_copy, Toast.LENGTH_LONG).show()
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val dir = File(getExternalFilesDir(null) ?: filesDir, "vector")
                dir.mkdirs()
                val dest = File(dir, "selected.map")
                contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } ?: run {
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, R.string.map_vector_error, Toast.LENGTH_LONG).show()
                    }
                    return@launch
                }
                getSharedPreferences(PREFS_MAIN, MODE_PRIVATE)
                    .edit().putString(KEY_VECTOR_MAP, dest.absolutePath).apply()
                runOnUiThread {
                    try {
                        activateVectorMap(dest)
                    } catch (e: Exception) {
                        Toast.makeText(this@MainActivity, R.string.map_vector_error, Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this@MainActivity, R.string.map_vector_error, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun activateVectorMap(file: File) {
        val source = MapsForgeTileSource.createFromFiles(
            arrayOf(file), InternalRenderTheme.DEFAULT, "mapforge-default", "fr"
        )
        val provider = MapsForgeTileProvider(SimpleRegisterReceiver(this), source, null)
        binding.map.setTileProvider(provider)
        binding.map.setUseDataConnection(false)
        binding.map.minZoomLevel = 2.0
        binding.map.maxZoomLevel = 20.0
        vectorActive = true
        Toast.makeText(this, R.string.map_vector_active, Toast.LENGTH_LONG).show()
    }

    /** Retour à la carte en ligne OSM-France. */
    private fun applyOnlineMap() {
        val provider = MapTileProviderBasic(this)
        binding.map.setTileProvider(provider)
        binding.map.setTileSource(osmFranceTileSource())
        binding.map.setUseDataConnection(true)
        binding.map.minZoomLevel = 3.0
        binding.map.maxZoomLevel = 19.0
        vectorActive = false
        Toast.makeText(this, R.string.map_online_active, Toast.LENGTH_SHORT).show()
    }

    // ---------- Radars (fichier KML de points) ----------

    private fun loadRadarsFromUri(uri: Uri) {
        try {
            val dest = File(filesDir, "radars.kml")
            contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            } ?: run {
                Toast.makeText(this, R.string.radars_aucun, Toast.LENGTH_SHORT).show()
                return
            }
            radars = parseRadarFile(dest)
            lastRadarWarnTimes.clear()
            if (radars.isEmpty()) {
                Toast.makeText(this, R.string.radars_aucun, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(
                    this,
                    getString(R.string.radars_charges, radars.size),
                    Toast.LENGTH_LONG
                ).show()
            }
            redrawRadars()
        } catch (e: Exception) {
            Toast.makeText(this, R.string.radars_aucun, Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadSavedRadars() {
        val file = File(filesDir, "radars.kml")
        if (!file.exists()) return
        try {
            radars = parseRadarFile(file)
            redrawRadars()
        } catch (_: Exception) {
            radars = emptyList()
        }
    }

    /**
     * Icône radar agrandie ×3. NB : Marker.drawAt() d'osmdroid recalcule la
     * taille affichée à partir de getIntrinsicWidth() et écrase les bounds :
     * la seule façon fiable d'agrandir est de générer un bitmap plus grand.
     */
    private fun scaledRadarIcon(): Drawable? {
        val src = ContextCompat.getDrawable(this, R.drawable.ic_radar) ?: return null
        val w = src.intrinsicWidth * 3
        val h = src.intrinsicHeight * 3
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        src.setBounds(0, 0, w, h)
        src.draw(canvas)
        return BitmapDrawable(resources, bitmap)
    }

    /** Affiche un marqueur (icône radar agrandie ×3) sur la carte pour chaque radar chargé. */
    private fun redrawRadars() {
        for (marker in radarMarkers) {
            binding.map.overlays.remove(marker)
        }
        radarMarkers.clear()
        val radarIcon = scaledRadarIcon()
        for (radar in radars) {
            val marker = Marker(binding.map).apply {
                position = GeoPoint(radar.latitude, radar.longitude)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                title = radar.label
                this.icon = radarIcon?.constantState?.newDrawable()
                    ?: ContextCompat.getDrawable(this@MainActivity, R.drawable.ic_radar)
            }
            binding.map.overlays.add(marker)
            radarMarkers.add(marker)
        }
        binding.map.invalidate()
    }

    private fun parseRadarFile(file: File): List<ImportedPoi> {
        val result = file.inputStream().use { input ->
            KmlImporter.parse(input, "radars")
        }
        if (result.pois.isNotEmpty()) return result.pois
        // KML de points simples : chaque Point devient un radar nommé
        return result.points.map { point ->
            ImportedPoi(
                latitude = point.latitude,
                longitude = point.longitude,
                altitude = point.altitude,
                time = point.time,
                label = "Radar"
            )
        }
    }

    private fun checkRadars(point: GpsPoint) {
        if (radars.isEmpty()) return
        val now = System.currentTimeMillis()
        for (radar in radars) {
            val distance = distanceMeters(
                point.latitude, point.longitude, radar.latitude, radar.longitude
            )
            if (distance > RADAR_RADIUS_M) continue
            val key = "%.5f,%.5f".format(radar.latitude, radar.longitude)
            val lastWarn = lastRadarWarnTimes[key] ?: 0L
            if (now - lastWarn < RADAR_COOLDOWN_MS) continue
            lastRadarWarnTimes[key] = now
            beep()
            val speedKmh = TrackSession.state.value.speedKmh
            navigator.speakNow(
                getString(R.string.radar_alerte, distance.toInt(), speedKmh.toInt())
            )
            Toast.makeText(
                this,
                getString(R.string.radar_toast, radar.label, distance.toInt()),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    /** Bip sonore d'alerte radar. */
    private fun beep() {
        try {
            if (toneGenerator == null) {
                toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
            }
            toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP2, 350)
        } catch (_: Exception) {
            // pas grave si le bip échoue, l'alerte vocale reste active
        }
    }

    private fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
            Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
            Math.sin(dLon / 2) * Math.sin(dLon / 2)
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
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
            R.id.action_offline -> {
                confirmOfflineDownload()
                true
            }
            R.id.action_pois -> {
                if (TrackSession.state.value.tracking) {
                    // Pendant un enregistrement : POI de la session (non encore sauvegardés)
                    PoiDialogs.showSessionPoiList(this, TrackSession.state.value.pois) {
                        redrawPois(TrackSession.state.value.pois)
                    }
                } else if (currentTrackId != -1L) {
                    PoiDialogs.showPoiList(
                        this,
                        AppDatabase.get(this).trackDao(),
                        currentTrackId
                    ) { displaySavedTrack(currentTrackId) }
                } else {
                    // Hors enregistrement : POI autonomes (créés sur la carte)
                    PoiDialogs.showPoiList(
                        this,
                        AppDatabase.get(this).trackDao(),
                        -1L
                    ) { redrawStandalonePois() }
                }
                true
            }
            R.id.action_poi_add -> {
                addPoiAtMapCenter()
                true
            }
            R.id.action_radars -> {
                radarLauncher.launch(arrayOf("*/*"))
                true
            }
            R.id.action_vector_load -> {
                vectorMapLauncher.launch(arrayOf("*/*"))
                true
            }
            R.id.action_online -> {
                applyOnlineMap()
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

    override fun onDestroy() {
        navigator.shutdown()
        toneGenerator?.release()
        toneGenerator = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TRACK_ID = "track_id"
        /** Version du jeu de types de POI par défaut (incrémenter pour déployer une nouvelle liste). */
        private const val POI_SEED_VERSION = 2
        private const val PREFS_NAV = "nav_prefs"
        private const val PREF_VOICE = "voice_enabled"
        private const val RADAR_RADIUS_M = 500
        private const val RADAR_COOLDOWN_MS = 60_000L
        private const val PREFS_MAIN = "prefs_main"
        private const val KEY_VECTOR_MAP = "vector_map_path"
    }
}
