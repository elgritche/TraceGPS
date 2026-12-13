package com.example.tracegps.ui

import androidx.appcompat.app.AlertDialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.tracegps.R
import com.example.tracegps.data.PoiEntity
import com.example.tracegps.data.PoiTypeEntity
import com.example.tracegps.data.TrackDao
import com.example.tracegps.service.TrackSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object PoiDialogs {

    fun showTypePicker(activity: AppCompatActivity, dao: TrackDao, onPicked: (PoiTypeEntity) -> Unit) {
        activity.lifecycleScope.launch(Dispatchers.IO) {
            val types = dao.getPoiTypes()
            activity.runOnUiThread {
                if (types.isEmpty()) {
                    showManager(activity, dao) { showTypePicker(activity, dao, onPicked) }
                    return@runOnUiThread
                }
                val container = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(activity, 16), dp(activity, 8), dp(activity, 16), dp(activity, 8))
                }
                for (type in types) {
                    container.addView(buildTypeRow(activity, type) {
                        onPicked(type)
                    })
                }
                AlertDialog.Builder(activity)
                    .setTitle(R.string.poi_choisir_type)
                    .setView(container)
                    .setNeutralButton(R.string.poi_gerer_types) { _, _ ->
                        showManager(activity, dao) { showTypePicker(activity, dao, onPicked) }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .showLightButtons()
            }
        }
    }

    fun showManager(activity: AppCompatActivity, dao: TrackDao, onClosed: () -> Unit) {
        activity.lifecycleScope.launch(Dispatchers.IO) {
            val types = dao.getPoiTypes()
            activity.runOnUiThread {
                val container = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(activity, 16), dp(activity, 8), dp(activity, 16), dp(activity, 8))
                }
                if (types.isEmpty()) {
                    container.addView(TextView(activity).apply {
                        text = activity.getString(R.string.poi_aucun_type)
                        setPadding(0, dp(activity, 12), 0, dp(activity, 12))
                    })
                }
                for (type in types) {
                    container.addView(buildManageRow(activity, dao, type) {
                        showManager(activity, dao, onClosed)
                    })
                }
                AlertDialog.Builder(activity)
                    .setTitle(R.string.poi_gerer_types)
                    .setView(ScrollView(activity).apply { addView(container) })
                    .setPositiveButton(R.string.poi_ajouter) { _, _ ->
                        showEditor(activity, dao, null) { showManager(activity, dao, onClosed) }
                    }
                    .setNegativeButton(android.R.string.cancel) { _, _ -> onClosed() }
                    .showLightButtons()
            }
        }
    }

    private fun buildTypeRow(
        activity: AppCompatActivity,
        type: PoiTypeEntity,
        onPicked: () -> Unit
    ): View = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(activity, 8), 0, dp(activity, 8))
        val typed = activity.theme.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        background = typed.getDrawable(0)
        typed.recycle()
        isClickable = true
        isFocusable = true
        setOnClickListener { onPicked() }
        addView(ImageView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(activity, 32), dp(activity, 32))
            setImageResource(PoiIcons.iconRes(type.iconKey))
        })
        addView(TextView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(activity, 16)
            }
            text = type.name
            textSize = 16f
        })
    }

    private fun buildManageRow(
        activity: AppCompatActivity,
        dao: TrackDao,
        type: PoiTypeEntity,
        onChanged: () -> Unit
    ): View = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(activity, 6), 0, dp(activity, 6))
        addView(ImageView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(activity, 32), dp(activity, 32))
            setImageResource(PoiIcons.iconRes(type.iconKey))
        })
        addView(TextView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(activity, 12)
            }
            text = type.name
            textSize = 16f
        })
        addView(ImageButton(activity).apply {
            setImageResource(android.R.drawable.ic_menu_edit)
            background = null
            setOnClickListener {
                showEditor(activity, dao, type, onChanged)
            }
        })
        addView(ImageButton(activity).apply {
            setImageResource(android.R.drawable.ic_menu_delete)
            background = null
            setOnClickListener {
                activity.lifecycleScope.launch(Dispatchers.IO) {
                    val inUse = dao.countPoisOfType(type.id) > 0
                    activity.runOnUiThread {
                        if (inUse) {
                            Toast.makeText(activity, R.string.poi_type_utilise, Toast.LENGTH_SHORT).show()
                        } else {
                            confirmDelete(activity, dao, type, onChanged)
                        }
                    }
                }
            }
        })
    }

    private fun confirmDelete(activity: AppCompatActivity, dao: TrackDao, type: PoiTypeEntity, onChanged: () -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle(R.string.poi_supprimer_type_titre)
            .setMessage(activity.getString(R.string.poi_supprimer_type_message, type.name))
            .setPositiveButton(R.string.supprimer) { _, _ ->
                activity.lifecycleScope.launch(Dispatchers.IO) {
                    dao.deletePoiType(type.id)
                    activity.runOnUiThread { onChanged() }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .showLightButtons()
    }

    private fun showEditor(
        activity: AppCompatActivity,
        dao: TrackDao,
        existing: PoiTypeEntity?,
        onSaved: () -> Unit
    ) {
        var selectedIcon = existing?.iconKey ?: PoiIcons.ALL.first().first

        val nameInput = EditText(activity).apply {
            hint = activity.getString(R.string.poi_nom_type)
            setText(existing?.name ?: "")
            setSingleLine(true)
        }

        val iconRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(activity, 12), 0, dp(activity, 4))
        }
        val iconViews = mutableListOf<Pair<String, ImageView>>()
        for ((key, res) in PoiIcons.ALL) {
            val view = ImageView(activity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(activity, 40), dp(activity, 40)).apply {
                    marginEnd = dp(activity, 8)
                }
                setImageResource(res)
                if (key == selectedIcon) {
                    setColorFilter(ContextCompat.getColor(activity, R.color.trace_red))
                }
                setOnClickListener {
                    selectedIcon = key
                    for ((k, v) in iconViews) {
                        if (k == key) {
                            v.setColorFilter(ContextCompat.getColor(activity, R.color.trace_red))
                        } else {
                            v.colorFilter = null
                        }
                    }
                }
            }
            iconViews.add(key to view)
            iconRow.addView(view)
        }

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 8), dp(activity, 20), 0)
            addView(nameInput)
            addView(HorizontalScrollView(activity).apply { addView(iconRow) })
        }

        AlertDialog.Builder(activity)
            .setTitle(
                if (existing == null) R.string.poi_ajouter else R.string.poi_modifier_type
            )
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = nameInput.text.toString().trim()
                if (name.isEmpty()) {
                    Toast.makeText(activity, R.string.poi_nom_requis, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                activity.lifecycleScope.launch(Dispatchers.IO) {
                    if (existing == null) {
                        dao.insertPoiType(PoiTypeEntity(name = name, iconKey = selectedIcon))
                    } else {
                        dao.updatePoiType(existing.copy(name = name, iconKey = selectedIcon))
                    }
                    activity.runOnUiThread { onSaved() }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .showLightButtons()
    }

    /** Dialogue de liste courant, pour le rafraîchir après une modification. */
    private var currentListDialog: AlertDialog? = null

    /**
     * Liste des POI de la session EN COURS (non encore sauvegardés) :
     * édition du commentaire et suppression directement en mémoire.
     */
    fun showSessionPoiList(
        activity: AppCompatActivity,
        pois: List<TrackSession.SessionPoi>,
        onChanged: () -> Unit
    ) {
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 8), dp(activity, 8), 0)
        }
        if (pois.isEmpty()) {
            container.addView(TextView(activity).apply {
                text = activity.getString(R.string.poi_liste_vide)
                setTextColor(android.graphics.Color.WHITE)
                setPadding(0, dp(activity, 12), 0, dp(activity, 12))
            })
        } else {
            pois.forEach { poi -> container.addView(buildSessionPoiRow(activity, poi, onChanged)) }
        }
        val scroll = ScrollView(activity).apply { addView(container) }
        currentListDialog = AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.poi_liste_titre) + " (en cours)")
            .setView(scroll)
            .setPositiveButton(android.R.string.ok, null)
            .showLightButtons()
    }

    private fun buildSessionPoiRow(
        activity: AppCompatActivity,
        poi: TrackSession.SessionPoi,
        onChanged: () -> Unit
    ): View {
        val density = activity.resources.displayMetrics.density
        fun dpx(v: Int) = (v * density).toInt()

        val icon = ImageView(activity).apply {
            setImageResource(PoiIcons.iconRes(poi.iconKey))
            layoutParams = LinearLayout.LayoutParams(dpx(32), dpx(32)).apply {
                gravity = Gravity.CENTER_VERTICAL
            }
        }

        val label = TextView(activity).apply {
            text = poi.label ?: poi.typeName
            setTextColor(android.graphics.Color.WHITE)
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val coords = TextView(activity).apply {
            text = "%.5f, %.5f".format(poi.latitude, poi.longitude)
            setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
            textSize = 12f
        }
        val textCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(label)
            addView(coords)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dpx(12)
            }
        }

        fun actionButton(iconRes: Int, onClick: (View) -> Unit): ImageButton {
            val typed = activity.theme.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
            val bg = typed.getDrawable(0)
            typed.recycle()
            return ImageButton(activity).apply {
                setImageResource(iconRes)
                background = bg
                layoutParams = LinearLayout.LayoutParams(dpx(40), dpx(40)).apply {
                    gravity = Gravity.CENTER_VERTICAL
                }
                setOnClickListener(onClick)
            }
        }

        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dpx(6), 0, dpx(6))
            gravity = Gravity.CENTER_VERTICAL
            addView(icon)
            addView(textCol)
            addView(actionButton(android.R.drawable.ic_menu_edit) {
                val input = EditText(activity).apply {
                    setText(poi.label ?: poi.typeName)
                    hint = activity.getString(R.string.poi_commentaire)
                }
                AlertDialog.Builder(activity)
                    .setTitle(R.string.poi_modifier_commentaire)
                    .setView(input)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        TrackSession.updatePoiLabel(poi, input.text.toString().trim())
                        onChanged()
                        showSessionPoiList(activity, TrackSession.state.value.pois, onChanged)
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .showLightButtons()
            })
            addView(actionButton(android.R.drawable.ic_menu_delete) {
                val name = poi.label ?: poi.typeName
                AlertDialog.Builder(activity)
                    .setTitle(R.string.poi_supprimer_titre)
                    .setMessage(activity.getString(R.string.poi_supprimer_message, name))
                    .setPositiveButton(android.R.string.yes) { _, _ ->
                        TrackSession.removePoi(poi)
                        onChanged()
                        showSessionPoiList(activity, TrackSession.state.value.pois, onChanged)
                    }
                    .setNegativeButton(android.R.string.no, null)
                    .showLightButtons()
            })
        }
    }

    /**
     * Liste tous les POI d'une trace avec édition du commentaire et suppression.
     */
    fun showPoiList(
        activity: AppCompatActivity,
        dao: TrackDao,
        trackId: Long,
        onChanged: () -> Unit
    ) {
        activity.lifecycleScope.launch(Dispatchers.IO) {
            val pois = dao.getPois(trackId)
            activity.runOnUiThread {
                currentListDialog?.dismiss()
                renderPoiList(activity, dao, trackId, pois, onChanged)
            }
        }
    }

    private fun renderPoiList(
        activity: AppCompatActivity,
        dao: TrackDao,
        trackId: Long,
        pois: List<PoiEntity>,
        onChanged: () -> Unit
    ) {
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 8), dp(activity, 8), 0)
        }
        if (pois.isEmpty()) {
            container.addView(TextView(activity).apply {
                text = activity.getString(R.string.poi_liste_vide)
                setTextColor(android.graphics.Color.WHITE)
                setPadding(0, dp(activity, 12), 0, dp(activity, 12))
            })
        } else {
            pois.forEach { poi -> container.addView(buildPoiListRow(activity, dao, trackId, poi, onChanged)) }
        }
        val scroll = ScrollView(activity).apply { addView(container) }
        currentListDialog = AlertDialog.Builder(activity)
            .setTitle(R.string.poi_liste_titre)
            .setView(scroll)
            .setPositiveButton(android.R.string.ok, null)
            .showLightButtons()
    }

    private fun buildPoiListRow(
        activity: AppCompatActivity,
        dao: TrackDao,
        trackId: Long,
        poi: PoiEntity,
        onChanged: () -> Unit
    ): View {
        val density = activity.resources.displayMetrics.density
        fun dpx(v: Int) = (v * density).toInt()

        val icon = ImageView(activity).apply {
            setImageResource(PoiIcons.iconRes(poi.iconKey))
            layoutParams = LinearLayout.LayoutParams(dpx(32), dpx(32)).apply {
                gravity = Gravity.CENTER_VERTICAL
            }
        }

        val label = TextView(activity).apply {
            text = if (poi.label.isBlank()) activity.getString(R.string.poi_sans_nom) else poi.label
            setTextColor(android.graphics.Color.WHITE)
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val coords = TextView(activity).apply {
            text = "%.5f, %.5f".format(poi.latitude, poi.longitude)
            setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
            textSize = 12f
        }
        val textCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(label)
            addView(coords)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dpx(12)
            }
        }

        fun editButton(iconRes: Int, onClick: (View) -> Unit): ImageButton {
            val typed = activity.theme.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
            val bg = typed.getDrawable(0)
            typed.recycle()
            return ImageButton(activity).apply {
                setImageResource(iconRes)
                background = bg
                layoutParams = LinearLayout.LayoutParams(dpx(40), dpx(40)).apply {
                    gravity = Gravity.CENTER_VERTICAL
                }
                setOnClickListener(onClick)
            }
        }

        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dpx(6), 0, dpx(6))
            gravity = Gravity.CENTER_VERTICAL
            addView(icon)
            addView(textCol)
            addView(editButton(android.R.drawable.ic_menu_edit) {
                editPoiComment(activity, dao, trackId, poi, onChanged)
            })
            addView(editButton(android.R.drawable.ic_menu_delete) {
                confirmPoiDelete(activity, dao, trackId, poi, onChanged)
            })
        }
    }

    private fun editPoiComment(
        activity: AppCompatActivity,
        dao: TrackDao,
        trackId: Long,
        poi: PoiEntity,
        onChanged: () -> Unit
    ) {
        val input = EditText(activity).apply {
            setText(poi.label)
            hint = activity.getString(R.string.poi_commentaire)
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.poi_modifier_commentaire)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val newLabel = input.text.toString().trim()
                activity.lifecycleScope.launch(Dispatchers.IO) {
                    dao.updatePoi(poi.copy(label = newLabel))
                    activity.runOnUiThread {
                        onChanged()
                        showPoiList(activity, dao, trackId, onChanged)
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .showLightButtons()
    }

    private fun confirmPoiDelete(
        activity: AppCompatActivity,
        dao: TrackDao,
        trackId: Long,
        poi: PoiEntity,
        onChanged: () -> Unit
    ) {
        val name = if (poi.label.isBlank()) activity.getString(R.string.poi_sans_nom) else poi.label
        AlertDialog.Builder(activity)
            .setTitle(R.string.poi_supprimer_titre)
            .setMessage(activity.getString(R.string.poi_supprimer_message, name))
            .setPositiveButton(android.R.string.yes) { _, _ ->
                activity.lifecycleScope.launch(Dispatchers.IO) {
                    dao.deletePoi(poi.id)
                    activity.runOnUiThread {
                        onChanged()
                        showPoiList(activity, dao, trackId, onChanged)
                    }
                }
            }
            .setNegativeButton(android.R.string.no, null)
            .showLightButtons()
    }

    /**
     * Affiche la boîte de dialogue en coloriant les textes des boutons du bas
     * (positif/négatif/neutre) en blanc : le AlertDialog système les rend
     * sombres, illisibles sur le thème sombre de l'application.
     */
    private fun AlertDialog.Builder.showLightButtons(): AlertDialog {
        val dialog = show()
        val white = android.graphics.Color.WHITE
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(white)
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(white)
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(white)
        return dialog
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
