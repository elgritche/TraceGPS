package com.example.tracegps.ui

import android.app.AlertDialog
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
import com.example.tracegps.data.PoiTypeEntity
import com.example.tracegps.data.TrackDao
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
