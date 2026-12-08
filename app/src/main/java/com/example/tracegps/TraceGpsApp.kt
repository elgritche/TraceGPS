package com.example.tracegps

import android.app.Application
import android.preference.PreferenceManager
import org.osmdroid.config.Configuration

/**
 * Classe Application : configure osmdroid (User-Agent conforme à la politique
 * d'usage d'OpenStreetMap) AVANT toute création de carte, sinon les tuiles
 * sont refusées par le serveur et la carte reste noire.
 */
class TraceGpsApp : Application() {

    override fun onCreate() {
        super.onCreate()
        val configuration = Configuration.getInstance()
        configuration.load(this, PreferenceManager.getDefaultSharedPreferences(this))
        configuration.userAgentValue = packageName
    }
}
