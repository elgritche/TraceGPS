package com.example.tracegps

import android.app.Application
import android.preference.PreferenceManager
import org.osmdroid.config.Configuration
import java.io.File

/**
 * Classe Application : configure osmdroid AVANT toute création de carte.
 * - User-Agent conforme à la politique d'usage d'OpenStreetMap
 *   (sinon le serveur refuse les tuiles : "not following the usage policy").
 * - Cache de tuiles dans le stockage privé de l'application
 *   (le stockage externe par défaut est interdit depuis Android 10,
 *   ce qui empêche l'affichage des tuiles sur téléphone réel).
 */
class TraceGpsApp : Application() {

    override fun onCreate() {
        super.onCreate()
        val configuration = Configuration.getInstance()
        configuration.load(this, PreferenceManager.getDefaultSharedPreferences(this))
        configuration.userAgentValue = packageName
        configuration.osmdroidBasePath = File(cacheDir, "osmdroid")
        configuration.osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
    }
}
