# Architecture de Poséidon

## Principes
- **Un composant = un paquet**, sans dépendance circulaire. Les règles « métier » (filtres, Ariane, verrouillage, barre d'adresse) sont en Kotlin pur et testées sur la JVM.
- **Injection manuelle** dans `AppContainer` (créé par `PoseidonApp`), sans framework.
- **État observable** : Compose lit directement l'état des onglets (`mutableStateOf`) et du contrôleur ; les préférences sont un `Flow<AppSettings>` (DataStore) ; les données persistantes sont des `Flow` Room.
- **Aucune fonction simulée** : chaque bouton déclenche une action réelle ; ce qui n'existe pas encore n'est pas affiché.

## Composants

| Composant | Classes | Rôle |
|---|---|---|
| Moteur de navigation | `BrowserController`, `PoseidonWebViewClient`, `PoseidonChromeClient`, `UrlInput`, `SearchEngine`, `DownloadHelper` | Création et configuration des WebView, événements de navigation, historique, favoris, téléchargements, plein écran vidéo, pertes de réseau |
| Gestionnaire d'onglets | `BrowserTab`, `TabManager` | Liste des onglets, sélection, veille (`saveState` + `destroy`), réveil (`restoreState`), duplication, réorganisation, onglets fermés, session Room |
| Moteur de blocage | `FilterParser`, `FilterSet`, `FilterEngine`, `AdBlockManager`, `assets/js/poseidon.js` | Listes, décision réseau dans `shouldInterceptRequest`, modules de page via script de début de document + `WebMessageListener`, configuration par site, statistiques |
| Gestionnaire de sécurité | `LockPolicy`, `CredentialStore`, `LockManager`, `LockScreen` | Événements de verrouillage (écran éteint, arrière-plan via `ProcessLifecycleOwner`, démarrage à froid, fermeture), stockage PBKDF2 + Keystore, biométrie |
| Système Ariane | `ArianeDetector`, `ArianeResolver`, `ArianeManager`, `ArianeFloatingButton` | Classification des pages, mémoire par onglet, sommaires appris/manuels (Room), bouton flottant |
| Lecteur d'images | `ImageDetection`, `ReaderMath` (purs), `ReaderImageLoader`, `ReaderController`, `assets/js/reader_extract.js`, `ui/reader/*` | Détection des images du chapitre, téléchargement des originaux, préchargement, position par chapitre, secours (choix manuel, captures), écrans pages/webtoon, panneau rapide, menu d'appui long |
| Gestionnaire de cache | `CacheManager` | Taille, vidage, limite maximale (le cache du lecteur est exclu du vidage automatique et limité à 150 Mo par le lecteur) |
| Données | `AppDatabase` + DAO, `SettingsRepository` | Room (8 tables, version 2), DataStore |

## Chargement des pages et agent utilisateur (v0.2.1)
- `BrowserController.createWebView` configure la WebView puis appelle `prelayout` (measure/layout à la taille connue, `viewportW/H` mesurés par `WebViewHost`) **avant** que `TabManager.ensureLive` n'appelle `loadUrl`/`restoreState`.
- `UserAgents` (pur) construit l'agent Chrome mobile ou ordinateur à partir de la version de Chrome de la WebView ; `DesktopPolicy` (pur) résout le choix pour un site (mémorisé > défaut). Les choix sont dans DataStore (`desktop_hosts`, `mobile_hosts`, `desktop_default`).
- `BrowserTab.desktop` / `desktopOverride`. `syncDesktop` est appelé avant `loadInCurrent` et dans `shouldOverrideUrlLoading` (navigation principale acceptée) ; `setDesktop` (menu) change l'agent, vide le cache pour ce chargement et recharge.
- `assets/js/desktop.js` impose `width=1280` au viewport. Depuis la v0.2.2 il n'est **installé que dans un onglet en version pour ordinateur** (`syncScripts`, poignée `ScriptHandler` retirée au retour en mobile ; le changement de mode recharge la page, donc aucun observateur ne survit) et garde sa vérification de l'agent (inactif si Android/Mobile).

## Diagnostic, isolation et ajustement d'image (v0.2.2)
- `BrowserController.syncScripts(tab, wv)` est l'unique point qui installe/retire le pont `poseidonBridge` et les scripts de début de document (`page` = poseidon.js, `desktop` = desktop.js, `diag` = diag_watch.js) selon `tab.isolation`, `tab.desktop` et `tab.diagLive`. `applyViewSettings` applique UA, `useWideViewPort` et `loadWithOverviewMode` (création, `syncDesktop`, `setDesktop`, `setIsolation`).
- `Isolation` (pur, testé) : bascules temporaires par onglet ; `moduleOn(tab, module, host)` combine réglages, site et isolation et sert au blocage réseau, à Anti-Redirect, Anti-Popup et à la configuration envoyée au script de page.
- `assets/js/diagnostic.js` (lecture seule) produit le rapport de page ; `runDiagnostic` y ajoute l'état natif (vue, échelle, réglages, injections, modules), `BrowserTab.nativeLog` (taille de la vue, `onScaleChanged`, début/fin de page, historique, nouvelles fenêtres) et `BrowserTab.requestLog` (requêtes bloquées ; toutes les requêtes quand le journal en direct est actif).
- `assets/js/diag_watch.js` (journal en direct) : `MutationObserver` + écouteurs (load/error en capture, resize, visualViewport, hashchange, popstate, pushState/replaceState enveloppés, plein écran), arrêt complet par `stop()` (observateur déconnecté, écouteurs et enveloppes retirés). Un onglet ouvert par une nouvelle fenêtre hérite du journal et de l'isolation de l'ouvreur.
- `assets/js/fit.js` (« Ajuster l'image à l'écran ») : identifie l'image de lecture (la plus grande visible hors barres de navigation), mémorise les styles d'origine de l'image et de ses conteneurs directs, applique la taille choisie ; `MutationObserver` limité au conteneur du lecteur + `load` en capture + `resize` pour suivre les changements d'image ; `stop()` rétablit tout. Réinjecté par `onPageFinished` pour un nouveau document du même site.
- `ui/screens/DiagnosticPanel.kt` : panneau de diagnostic (Analyser, Copier, Partager, journal en direct, isolation) et `FitImageDialog`.

## Lecteur (v0.2.0)
1. **Ouverture** : `BrowserController.handleLongPress` (`WebView.HitTestResult`) publie `longPress` → `LongPressMenu` ; ou Menu → `ReaderController.openFromPage(tab)`.
2. **Détection** : `evaluateJavascript(reader_extract.js)` renvoie un JSON de candidats (adresse résolue, tailles naturelle et affichée, conteneur lecteur, indice publicitaire, chargement paresseux, clé du conteneur parent, nombre de `<canvas>` et d'images `blob:`). `ImageDetection.chapterImages` filtre (schéma, espaceurs, doublons, domaines publicitaires via `FilterEngine.isKnownAdHost`, tailles minimales 300 × 150 px, groupe principal) en gardant l'ordre du document.
3. **Session** : `ReaderSession` (pages, état de chaque page `Loading/Ready/Failed`, index et avancement). La position est relue dans la table `reader_position` (clé `ReaderMath.chapterKey`) et réécrite 800 ms après chaque changement et à la fermeture (jamais pour un onglet privé).
4. **Chargement** : `ReaderImageLoader` (HttpURLConnection, cookies du `CookieManager` ou du profil privé, `Referer`, agent utilisateur, redirections suivies, réponses texte refusées). Fichier d'origine écrit dans `cacheDir/reader` (ou `reader-private`, effacé à la fermeture), jamais recompressé. Préchargement : `ReaderMath.preloadOrder`.
5. **Affichage** : mode pages = `HorizontalPager` (sens inversé pour la lecture japonaise) + `PageImageView` (SubsamplingScaleImageView : décodage en tâche de fond, tuiles, gestes, `requestDisallowInterceptTouchEvent` coopérant avec le pager) ; mode webtoon = `LazyColumn` de tranches (`ReaderMath.slices`) décodées par `StripDecoder` (`BitmapRegionDecoder` + `LruCache` borné, décodeurs libérés à la fermeture).
6. **Secours** : `ReaderFallback` → choix manuel (`ManualPicker`), `capture(scrolling)` (dessin de la WebView dans un bitmap, PNG), ou message d'incompatibilité.
7. **Fenêtre** : `MainActivity` passe en immersif tant qu'une session est ouverte ; `ReaderScreen` règle la luminosité de la fenêtre et l'orientation, et les rétablit à la fermeture.
8. **Réseau** : `BrowserController.onOnline` → `ReaderController.onOnline` relance les images en échec.

## Flux d'une requête
1. `shouldInterceptRequest` (thread réseau) : la page principale n'est jamais bloquée ; pour une sous-ressource, `FilterEngine.shouldBlock` teste dans l'ordre AdBlock → Anti-Tracker → Anti-Script, chacun seulement s'il est actif pour le site (`AdBlockManager.isActive` : activation globale, pause temporaire, liste blanche, réglage du site).
2. En cas de blocage : réponse vide, compteur de la page incrémenté, statistique mise en file puis écrite en base par lots.
3. `shouldOverrideUrlLoading` : Anti-Redirect (geste utilisateur, même site, régie connue).
4. `onCreateWindow` : Anti-Popup (geste utilisateur, régie connue), sinon ouverture dans un nouvel onglet.
5. Script de page : demande sa configuration (`hello`) et reçoit les modules actifs ; signale chaque élément retiré (`overlay:1`, `clickbait:1`, `popup:1`).

## Préparation des phases suivantes
- **Phase 3 (Hermès)** : paquets `ocr/`, `translation/`, `rendering/`, branchés sur le lecteur : chaque `PageState.Ready` fournit le fichier d'origine et ses dimensions (`ImageInfo`), point d'entrée naturel de l'OCR ; la traduction rendue pourra être affichée par-dessus `PageImageView` / les tranches webtoon. Le panneau rapide accueillera alors les commandes Hermès (activation, langue, « afficher l'original »), absentes tant qu'elles ne fonctionnent pas. Le gestionnaire de cache accueillera le cache des traductions ; les préférences s'ajoutent à `AppSettings`.
