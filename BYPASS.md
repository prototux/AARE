# AARE-Bypass : AARE sur Xiaomi HyperOS + Waze / Spotify sans Android Auto

Fork d'[AARE](https://github.com/prototux/AARE) testé sur un Xiaomi 18 Pro (ROM chinoise HyperOS 4, Android 17),
en USB filaire, avec **Shizuku, sans root**.

## Les problèmes de départ

1. **Il fallait ouvrir l'app sur le téléphone avant de pouvoir la lancer depuis l'écran de la voiture.**
   HyperOS bloque le démarrage automatique des apps en arrière-plan (`WakePathChecker MIUILOG-AutoStart … Reject`) :
   AARE ne pouvait ni réveiller le service voiture d'une app (Blitzer.de…), ni lancer une app sur l'écran virtuel.
2. **Waze, Spotify, Google Maps… refusent AARE** (« l'app ne fonctionne qu'avec Android Auto ») :
   leur mode voiture vérifie que l'hôte est signé par Google, impossible à contourner sans root.
3. **Radarbot restait bloqué au chargement** (APK modifié sans `car-app-api.level` : son mode voiture échoue avec n'importe quel hôte).

## Ce qui a été changé

### 1. Autostart HyperOS / MIUI (Shizuku)
- `setup/ShizukuSetup.kt`, `ShellSetupService.kt`, `IShellSetup.aidl`, `ShizukuSetupClient.kt` :
  nouvel appel `allowAutoStart` qui passe par le shell Shizuku pour autoriser les app ops MIUI
  `10008` (AUTO_START) et `10021` (BACKGROUND_START_ACTIVITY) :
  `appops set --user 0 <pkg> 10008 allow`. Les noms de paquets sont validés avant d'arriver au shell.
- `ShizukuSetup.isXiaomiRom` / `LaunchHostService` : détection d'une ROM Xiaomi (`ro.mi.os.version.name`, `ro.miui.ui.version.name`).
- `host/CarRuntime.kt` : à la connexion, l'autorisation est donnée une fois aux apps voiture, média et lancées.
- `launch/LaunchHostService.kt` : le lanceur vérifie que l'app est bien arrivée sur l'écran de la voiture ;
  sinon il l'ouvre sur le téléphone puis **déplace sa tâche** sur l'écran voiture.
- Réglage « Autoriser le démarrage auto (Xiaomi) » (`rom_autostart`, activé par défaut).

### 2. Waze, Spotify & co. en « app du téléphone »
- `launch/LockedApps.kt` : liste des apps verrouillées par Google
  (navigation : Waze, Google Maps, 2GIS, Yandex, EasyPark ; média : Spotify, YouTube Music, SoundCloud, Tidal).
  Elles sont lancées comme **apps du téléphone affichées sur l'écran voiture** (écran virtuel) au lieu de leur mode Android Auto,
  et leur entrée « voiture » native (qui ne marcherait pas) est masquée.
- Règle de conduite par défaut : **Navigation** pour les apps de nav (jamais « Suspendu pendant la conduite »),
  **Audio seulement** pour les apps média. Les règles choisies par l'utilisateur restent prioritaires.
- Radarbot, Blitzer.de, Coyote ajoutés aux apps de navigation connues (`mirror/MirrorScreen.kt`).
- Réglage « Apps verrouillées comme apps du téléphone » (`locked_apps_as_phone_apps`, activé par défaut).

### 3. Tableau de bord et menu « Où aller ? »
- `ui/car/CarShell.kt` : le menu « Où aller ? » liste toutes les apps de navigation (sans doublons, défilement horizontal).
- `ui/car/StandaloneAppScreen.kt` + `CarRuntime.kt` : une app de nav lancée s'affiche **en direct dans la carte du tableau de bord**,
  à côté du lecteur multimédia. L'écran virtuel est partagé entre la carte et le plein écran (pas de relance).

### 4. Spotify en conduisant
- `media/SessionPlayer.kt`, `MediaHub.kt`, `DefaultMediaHub.kt` : en conduisant, Spotify affiche le **lecteur d'AARE
  basé sur la session média** de l'app (titre, pochette, suivant/précédent, aléatoire, radio, file d'attente cliquable)
  au lieu de « Vidéo suspendue ».
- `ui/car/MediaVideoScreen.kt` : bouton **« Passager : app complète »** pour ouvrir l'app Spotify entière sur l'écran voiture
  (pour ce seul écran, sans passer tout AARE en mode passager).

### 5. Build « AARE dev » installable à côté de l'officiel
- `app/build.gradle.kts` : le build debug a l'id `net.prototux.aare.dev`, il s'installe **à côté** d'AARE officiel
  (qui garde le certificat Android Auto).
- `app/src/debug/AndroidManifest.xml` : nom « AARE dev », autorité du provider propre, permission `TEMPLATE_RENDERER` retirée (déjà déclarée par l'officiel).
- `transport/TcpServer.kt` + `headunit.sh` : le serveur head unit du build dev écoute sur `@aare_hu_dev`
  (corrige « connection lost » avec l'unité de bureau quand les deux AARE sont installés).
  `headunit.sh` prend AARE dev s'il est installé (`AARE_PACKAGE=net.prototux.aare` pour forcer l'officiel).

### 6. Écran de démarrage ASCII (Catppuccin Mocha)
- `ui/car/BootSplash.kt` : au branchement, la voiture affiche un anneau ASCII qui tourne, des pétales et le titre AARE
  (décalage rouge/bleu), jusqu'à ce que les apps soient chargées. L'image bouge en continu : plus d'écran figé.
- `host/CarRuntime.kt` : les apps s'affichent d'abord, l'autorisation autostart passe après en arrière-plan
  et seulement pour les apps installées (tableau de bord complet en ~3 s au lieu de ~9 s).

### Tests
- `LockedAppsTest.kt`, `setup/RomAutoStartTest.kt` (nouveaux), `DrivingRulesTest.kt`, `StandaloneNavigationTest.kt` (mis à jour).
- `./build.sh :app:testDebugUnitTest :app:assembleDebug`

## Installation
```bash
./build.sh :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Puis dans AARE dev : autoriser Shizuku, télécharger le certificat Android Auto, et choisir **AARE dev** quand Android demande quelle app utiliser au branchement.
Sur Xiaomi, activer « Installer via USB » dans les options développeur.

## État
Vérifié dans l'aperçu voiture du téléphone et avec l'unité de bureau (`./headunit.sh`) : autostart, Waze, Spotify, Radarbot, Blitzer.
**Pas encore testé dans une vraie voiture.**

## APK prêt à installer
[`release/AARE-dev.apk`](release/AARE-dev.apk) (build debug de cette branche, s'installe à côté d'AARE officiel) :
```bash
adb install -r release/AARE-dev.apk
```
