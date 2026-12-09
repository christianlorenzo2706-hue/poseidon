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
| Gestionnaire de cache | `CacheManager` | Taille, vidage, limite maximale |
| Données | `AppDatabase` + DAO, `SettingsRepository` | Room (7 tables), DataStore |

## Flux d'une requête
1. `shouldInterceptRequest` (thread réseau) : la page principale n'est jamais bloquée ; pour une sous-ressource, `FilterEngine.shouldBlock` teste dans l'ordre AdBlock → Anti-Tracker → Anti-Script, chacun seulement s'il est actif pour le site (`AdBlockManager.isActive` : activation globale, pause temporaire, liste blanche, réglage du site).
2. En cas de blocage : réponse vide, compteur de la page incrémenté, statistique mise en file puis écrite en base par lots.
3. `shouldOverrideUrlLoading` : Anti-Redirect (geste utilisateur, même site, régie connue).
4. `onCreateWindow` : Anti-Popup (geste utilisateur, régie connue), sinon ouverture dans un nouvel onglet.
5. Script de page : demande sa configuration (`hello`) et reçoit les modules actifs ; signale chaque élément retiré (`overlay:1`, `clickbait:1`, `popup:1`).

## Préparation des phases suivantes
- **Phase 2 (lecteur plein écran)** : ajouter un paquet `reader/` (lecteur d'images) alimenté par le `BrowserController` (images de la page via un script dédié). Le mode plein écran immersif, `keepScreenOn` et Ariane (`BrowserController.arianeGo`) sont déjà réutilisables par le panneau de lecture rapide.
- **Phase 3 (Hermès)** : paquets `ocr/`, `translation/`, `rendering/`, branchés sur le lecteur ; le gestionnaire de cache accueillera le cache des traductions ; les préférences s'ajoutent à `AppSettings`.
