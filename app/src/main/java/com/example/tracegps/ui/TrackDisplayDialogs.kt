package com.example.tracegps.ui

import androidx.appcompat.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.tracegps.R
import com.example.tracegps.data.TrackDao
import com.example.tracegps.data.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object TrackDisplayDialogs {

    val COLORS: List<Int> = listOf(
        0xFFE53935.toInt(),
        0xFF1E88E5.toInt(),
        0xFF43A047.toInt(),
        0xFFFB8C00.toInt(),
        0xFF8E24AA.toInt(),
        0xFF00ACC1.toInt(),
        0xFFD81B60.toInt(),
        0xFF212121.toInt()
    )

    val WIDTHS: List<Float> = listOf(3f, 5f, 8f, 12f, 16f)

    fun showSettings(
        activity: AppCompatActivity,
        dao: TrackDao,
        track: TrackEntity,
        onSaved: (TrackEntity) -> Unit
    ) {
        var selectedColor = track.color
        var selectedWidth = track.strokeWidth

        val dp = { v: Int -> (v * activity.resources.displayMetrics.density).toInt() }

        val colorRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val colorViews = mutableListOf<Pair<Int, View>>()
        for (color in COLORS) {
            val view = View(activity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                    marginEnd = dp(8)
                }
                background = circle(activity, color, selected = color == selectedColor)
                setOnClickListener {
                    selectedColor = color
                    for ((c, v) in colorViews) {
                        v.background = circle(activity, c, selected = c == selectedColor)
                    }
                }
            }
            colorViews.add(color to view)
            colorRow.addView(view)
        }

        val widthRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val widthViews = mutableListOf<Pair<Float, TextView>>()
        for (width in WIDTHS) {
            val view = TextView(activity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                    marginEnd = dp(6)
                }
                gravity = Gravity.CENTER
                text = width.toInt().toString()
                textSize = 15f
                background = pill(activity, selected = width == selectedWidth)
                setOnClickListener {
                    selectedWidth = width
                    for ((w, v) in widthViews) {
                        v.background = pill(activity, selected = w == selectedWidth)
                    }
                }
            }
            widthViews.add(width to view)
            widthRow.addView(view)
        }

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), 0)
            addView(TextView(activity).apply {
                text = activity.getString(R.string.couleur)
                textSize = 14f
            })
            addView(colorRow)
            addView(TextView(activity).apply {
                text = activity.getString(R.string.epaisseur)
                textSize = 14f
                setPadding(0, dp(12), 0, 0)
            })
            addView(widthRow)
        }

        AlertDialog.Builder(activity)
            .setTitle(R.string.display_titre)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                activity.lifecycleScope.launch(Dispatchers.IO) {
                    val updated = track.copy(color = selectedColor, strokeWidth = selectedWidth)
                    dao.updateTrack(updated)
                    activity.runOnUiThread { onSaved(updated) }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    fun showRename(
        activity: AppCompatActivity,
        dao: TrackDao,
        track: TrackEntity,
        onRenamed: (TrackEntity) -> Unit
    ) {
        val input = EditText(activity).apply {
            setText(track.name)
            setSingleLine(true)
            val pad = (16 * activity.resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.rename_titre)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                activity.lifecycleScope.launch(Dispatchers.IO) {
                    val updated = track.copy(name = name)
                    dao.updateTrack(updated)
                    activity.runOnUiThread { onRenamed(updated) }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun circle(context: Context, color: Int, selected: Boolean) =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setStroke(
                if (selected) 4 else 0,
                Color.WHITE
            )
        }

    private fun pill(context: Context, selected: Boolean) =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 20f
            setColor(
                if (selected) context.getColor(R.color.toolbar_bg)
                else context.getColor(android.R.color.transparent)
            )
            setStroke(2, context.getColor(R.color.text_secondary))
        }
}
