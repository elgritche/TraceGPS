# TraceGPS

Application Android (Kotlin) de suivi de parcours GPS : carte, tracé en temps réel, enregistrement et export GPX.

## Fonctionnalités

- **Carte OpenStreetMap** (osmdroid, aucune clé API requise)
- **Position GPS en temps réel** : marqueur qui suit la position, recentrage automatique
- **Tracé du parcours** : polyligne rouge dessinée au fur et à mesure des points GPS
- **Service de premier plan** : le suivi continue en arrière-plan, avec notification permanente
- **Distance totale** parcourue affichée en direct
- **Enregistrement** : les traces sont sauvegardées dans une base Room (points GPS + distance + dates)
- **Historique** : liste des traces (menu « Mes traces »), consultation sur la carte, suppression
- **Export GPX** : fichier standard GPX 1.1 enregistré dans le dossier Téléchargements, ouvrable dans tout logiciel SIG, Google Earth, GPS Visualizer, etc.

## Structure

```
app/src/main/java/com/example/tracegps/
├── MainActivity.kt          # Carte, suivi temps réel, boutons Démarrer/Arrêter/Enregistrer
├── TrackListActivity.kt     # Historique des traces (afficher / exporter / supprimer)
├── TrackAdapter.kt          # Adaptateur RecyclerView de l'historique
├── data/                    # Room : TrackEntity, TrackPointEntity, TrackDao, AppDatabase
├── service/
│   ├── TrackingService.kt   # Service de premier plan : reçoit les positions GPS
│   └── TrackSession.kt      # État de la session en cours (StateFlow partagé)
└── export/GpxExporter.kt    # Génération du fichier GPX 1.1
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
- Les fichiers GPX sont écrits via `MediaStore.Downloads` (Android 10+) ou dans le répertoire externe privé de l'application (modes legacy).
