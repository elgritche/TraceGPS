# TraceGPS

Application Android (Kotlin) de suivi de parcours GPS : carte, tracé en temps réel, enregistrement et export GPX.

## Fonctionnalités

- **Carte OpenStreetMap** (osmdroid, aucune clé API requise)
- **Renommage** des traces (appui sur l\'en-tête d\'une trace dans l\'historique)
- **Import de traces** GPX ou KML (menu « Importer » de l\'historique) : tracé et waypoints convertis en trace + POI
- **Affichage personnalisable** par trace : couleur (8 teintes) et épaisseur du tracé (3 à 16)
- **Suivi d\'une trace existante** : bouton « Suivre cette trace » avec progression (km parcourus / restants / écart au tracé) et messages vocaux optionnels (TTS : kilomètres, écart > 75 m, arrivée)
- **Pause / reprise** de l'enregistrement : le tracé est coupé pendant la pause, distance et vitesses n'accumulent rien pendant l'arrêt
- **Position GPS en temps réel** : marqueur qui suit la position, recentrage automatique
- **Tracé du parcours** : polyligne rouge dessinée au fur et à mesure des points GPS
- **Service de premier plan** : le suivi continue en arrière-plan, avec notification permanente
- **Distance totale** parcourue affichée en direct
- **Statistiques en direct** : vitesse instantanée, vitesse moyenne et maximale, dénivelé positif cumulé
- **Enregistrement** : les traces sont sauvegardées dans une base Room (points GPS + distance + vitesses + dénivelé + durée)
- **Historique** : liste des traces (menu « Mes traces »), consultation sur la carte, suppression
- **Export GPX et KML** : fichiers standards enregistrés dans le dossier Téléchargements, ouvrables dans tout logiciel SIG, Google Earth, GPS Visualizer, etc.
- **Partage** : envoi de la trace (GPX ou KML) via n'importe quelle application (e-mail, messagerie, cloud) grâce au menu de partage Android
- **Points d'intérêt (POI)** : ajout en un clic à la position GPS courante, avec type personnalisable (nom + icône dédiée parmi 9 icônes) ; types modifiables (ajout, renommage, suppression), POI marqués sur la carte, sauvegardés avec la trace et exportés en GPX (`<wpt>`) et KML (Placemarks)

## Structure

```
app/src/main/java/com/example/tracegps/
├── MainActivity.kt          # Carte, suivi temps réel, pause/reprise, stats, POI, partage
├── TrackListActivity.kt     # Historique des traces (afficher / exporter / partager / supprimer)
├── TrackAdapter.kt          # Adaptateur RecyclerView de l'historique
├── data/                    # Room : TrackEntity (couleur/épaisseur), TrackPointEntity, PoiTypeEntity, PoiEntity, TrackDao
├── importer/
│   ├── GpxImporter.kt       # Analyse GPX (trkpts + waypoints → POI)
│   └── KmlImporter.kt       # Analyse KML (LineString + Points → POI)
├── navigation/
│   └── Navigator.kt         # Mode « suivre une trace » : progression, écarts, synthèse vocale (TTS)
├── ui/
│   ├── PoiDialogs.kt        # Sélecteur de type de POI et gestionnaire de types (ajout/modif/suppression)
│   ├── PoiIcons.kt          # Registre des icônes POI (clé → drawable)
│   └── TrackDisplayDialogs.kt # Renommage et réglages d\'affichage (couleur, épaisseur)
├── service/
│   ├── TrackingService.kt   # Service de premier plan : reçoit les positions GPS
│   └── TrackSession.kt      # État de la session (StateFlow : segments, pause, POI, vitesse, dénivelé)
└── export/
    ├── GpxExporter.kt       # Génération du fichier GPX 1.1
    ├── KmlExporter.kt       # Génération du fichier KML 2.2 (Google Earth) avec POI
    └── ShareUtils.kt        # Partage via FileProvider (menu de partage Android)
```

## Compilation

1. Ouvrir le dossier dans **Android Studio** (Ladybug ou plus récent, SDK 34).
2. Laisser Gradle synchroniser (téléchargement automatique des dépendances).
3. Lancer sur un appareil physique (le GPS de l'émulateur est simulable via « Extended controls > Location »).

Aucune clé API n'est nécessaire : les fonds de carte proviennent d'OpenStreetMap.

## Permissions demandées

| Permission | Raison |
|---|---|
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | Localisation GPS |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_LOCATION` | Suivi continu en arrière-plan |
| `POST_NOTIFICATIONS` | Notification du service de suivi (Android 13+) |
| `INTERNET` / `ACCESS_NETWORK_STATE` | Chargement des tuiles de carte OpenStreetMap |

## Notes techniques

- minSdk 26, targetSdk 34, Kotlin 1.9, Gradle 8.7, AGP 8.5.
- Les points GPS sont collectés toutes les 2 secondes ou tous les 3 mètres de déplacement minimum.
- Les fichiers GPX/KML sont écrits via `MediaStore.Downloads` (Android 10+) ou dans le répertoire externe privé de l'application (modes legacy) ; les partages passent par un `FileProvider`.
- Le dénivelé positif cumule uniquement les montées de plus d'un mètre, pour filtrer le bruit GPS.
- Pendant la pause, les points GPS sont ignorés : un nouveau segment démarre à la reprise (le tracé reste coupé, la distance ne « saute » pas).
- L\'import GPX accepte `<trkpt>`, `<rtept>` et les `<wpt>` (converties en POI) ; l\'import KML accepte les `LineString` et les `Point` (→ POI).
- En mode « suivre », la voix se règle à chaque démarrage (case « Messages vocaux », mémorisée) ; annonces : départ, kilomètre par kilomètre, écart au tracé > 75 m (max 1 fois/minute), arrivée.
- 8 types de POI sont pré-créés au premier lancement (source d'eau, sommet, point de vue, danger, bivouac, restaurant, photo, arrivée).
- La migration Room est destructive (données de traces effacées en cas de mise à jour du schéma).
