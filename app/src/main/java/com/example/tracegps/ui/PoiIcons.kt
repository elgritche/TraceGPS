package com.example.tracegps.ui

import com.example.tracegps.R

object PoiIcons {

    val ALL: List<Pair<String, Int>> = listOf(
        "water" to R.drawable.ic_poi_water,
        "summit" to R.drawable.ic_poi_summit,
        "view" to R.drawable.ic_poi_view,
        "danger" to R.drawable.ic_poi_danger,
        "camp" to R.drawable.ic_poi_camp,
        "food" to R.drawable.ic_poi_food,
        "photo" to R.drawable.ic_poi_photo,
        "flag" to R.drawable.ic_poi_flag,
        "parking" to R.drawable.ic_poi_parking,
        "tree" to R.drawable.ic_poi_tree,
        "spot" to R.drawable.ic_poi_spot,
        "bridge" to R.drawable.ic_poi_bridge,
        "marker" to R.drawable.ic_poi_marker
    )

    fun iconRes(key: String): Int =
        ALL.firstOrNull { it.first == key }?.second ?: R.drawable.ic_poi_marker
}
