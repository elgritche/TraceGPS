package com.example.tracegps

import android.app.Application
import android.preference.PreferenceManager
import org.osmdroid.config.Configuration
import java.io.File

/**
 * Classe Application : configure osmdroid AVANT toute création de carte.
 * - Cache de tuiles dans le stockage privé de l'application (configuré AVANT
 *   load() pour garantir qu'aucun composant n'utilise l'ancien chemin) :
 *   le stockage externe par défaut est interdit depuis Android 10.
 * - User-Agent conforme à la politique d'usage d'OpenStreetMap.
 */
class TraceGpsApp : Application() {

    override fun onCreate() {
        super.onCreate()
        val configuration = Configuration.getInstance()
        val base = File(getExternalFilesDir(null) ?: filesDir, "osmdroid")
        configuration.osmdroidBasePath = base
        configuration.osmdroidTileCache = File(base, "tiles")
        configuration.userAgentValue = userAgent()
        configuration.load(this, PreferenceManager.getDefaultSharedPreferences(this))
        // re-force après load() : load() peut réimporter d'anciennes valeurs des préférences
        configuration.osmdroidBasePath = base
        configuration.osmdroidTileCache = File(base, "tiles")
        configuration.userAgentValue = userAgent()
        // cache de tuiles généreux pour le mode hors ligne (~512 Mo)
        configuration.tileFileSystemCacheMaxBytes = 512L * 1024 * 1024
    }

    /**
     * User-Agent conforme à la politique d'usage des tuiles OpenStreetMap :
     * les identifiants génériques (com.example.*) sont bloqués (HTTP 403,
     * tuiles "Access blocked"). Format requis par OSM :
     * NomAppli/version (+URL de contact).
     */
    private fun userAgent(): String {
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0"
        } catch (e: Exception) {
            "1.0"
        }
        return "TraceGPS/$version (+https://github.com/elgritche/TraceGPS)"
    }
}
