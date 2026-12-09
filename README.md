# 🔱 Poséidon — navigateur Android

Poséidon est un navigateur Android moderne, rapide et sécurisé, pensé pour la lecture de mangas, manhwas, manhuas et BD en ligne.

> **Version 0.1.0 — phase 1** : navigateur, onglets, bloqueur modulaire, verrouillage et Ariane.
> Le lecteur d'images plein écran (phase 2) et la traduction Hermès (phase 3) ne sont **pas encore inclus** : aucun bouton ni réglage factice ne les représente dans l'application.

## Fonctionnalités opérationnelles (v0.1.0)

### Navigation
- Barre d'adresse intelligente : adresse ou recherche détectée automatiquement, suggestions issues de l'historique et des favoris.
- Précédent, suivant, actualiser / arrêter, accueil (page Poséidon ou adresse personnalisée).
- 7 moteurs de recherche au choix : DuckDuckGo, Google, Bing, Qwant, Ecosia, Startpage, Brave Search.
- Historique (filtre, suppression unitaire ou totale), favoris (ajout, modification, suppression, raccourcis sur l'accueil).
- Téléchargements via le gestionnaire Android (dossier « Téléchargements », progression, ouverture, annulation).
- Navigation privée : pas d'historique ni de session ; cookies, stockage et cache isolés dans un profil WebView séparé, supprimé à la fermeture du dernier onglet privé (si la WebView du téléphone prend en charge les profils multiples, sinon cache désactivé et avertissement affiché).
- Mode plein écran immersif (barres système et interface masquées), vidéos en plein écran.
- Thèmes clair, sombre et automatique aux couleurs océan (bleu océan, bleu nuit, turquoise), icône trident adaptative (et icône monochrome Android 13).
- Partage de la page, ouverture des liens externes (Poséidon peut être choisi comme navigateur par défaut).
- Gestion des pertes de connexion : page d'erreur avec « Réessayer », indicateur « Hors ligne » et rechargement automatique au retour du réseau.

### Onglets
- Onglets multiples avec aperçu miniature, onglets privés séparés.
- Fermer, fermer tout, dupliquer (avec l'historique de l'onglet), réorganiser (appui long + glisser, ou menu « Déplacer »).
- Rouvrir un onglet fermé par erreur (20 derniers).
- Restauration de la session au relancement (onglets normaux uniquement, jamais les privés), avec la position de lecture.
- Mise en veille des onglets inactifs : au-delà du nombre d'onglets actifs choisi (1 à 8), après 10 minutes d'inactivité ou quand Android manque de mémoire. La page est déchargée, l'historique et la position de défilement sont conservés.
- Position de lecture conservée lors du changement d'onglet.

### Bloqueur modulaire (7 modules indépendants)
| Module | Fonctionnement réel |
|---|---|
| AdBlock | Blocage réseau des domaines publicitaires (EasyList + liste de Peter Lowe, ~53 000 règles) |
| Anti-Tracker | Blocage réseau des traqueurs (EasyPrivacy, ~47 000 règles) |
| Anti-Script | Blocage des scripts publicitaires identifiés par leur chemin (règles génériques d'EasyList), même hébergés sur le site |
| Anti-Popup | Refus des fenêtres ouvertes sans geste de l'utilisateur, ou vers une régie connue ; `window.open` vers un autre site sans clic sur un lien/bouton |
| Anti-Redirect | Refus des changements de site forcés par script sans action de l'utilisateur, des redirections vers des régies connues et des ouvertures d'applications non demandées. Bandeau « Ouvrir » / « Autoriser sur ce site » |
| Anti-Overlay | Retrait des superpositions plein écran (position fixe, z-index élevé, ≥ 50 % de l'écran) contenant des liens ou iframes vers d'autres sites |
| Anti-Clickbait | Neutralisation des zones de clic invisibles (opacité < 10 % ou transparentes et vides) menant vers d'autres sites |

- Chaque module s'active, se désactive ou se met en pause (15 min, 1 h, 24 h) **sans toucher aux autres**.
- Configuration par site : liste blanche complète ou désactivation de modules précis (icône bouclier).
- Compteur réel par page (badge du bouclier), statistiques globales, par module et par site (base Room).
- Listes actualisables depuis l'application (manuellement ou automatiquement chaque semaine), retour possible aux listes intégrées.
- Garde-fous pour la lecture : la page demandée n'est jamais bloquée, les images du site visité ne sont jamais bloquées, seules les règles « domaine » sûres sont retenues (les règles restreintes à certains sites ou de type `$~image` sont ignorées).
- Préférences sauvegardées de façon permanente (DataStore).

### Protection par verrouillage
- Code PIN (4–12 chiffres), mot de passe (6 caractères min.) et empreinte digitale (BiometricPrompt, le code restant disponible en secours).
- Verrouillage automatique : extinction de l'écran, verrouillage du téléphone, redémarrage, fermeture complète de l'application, et passage en arrière-plan (option) avec délai immédiat / 30 s / 1 min / 5 min.
- Aucun contenu web n'est affiché avant l'authentification ; les WebView sont mises en pause pendant le verrouillage.
- Aperçu masqué dans les applications récentes quand la protection est active ou qu'un onglet privé est ouvert (`setRecentsScreenshotEnabled` sur Android 13+, `FLAG_SECURE` avant).
- Le secret n'est jamais stocké en clair : PBKDF2-HMAC-SHA256 (120 000 itérations, sel aléatoire), empreinte chiffrée en AES-256-GCM avec une clé non exportable de l'Android Keystore. Temporisation après 5 échecs. Désactivation soumise au code actuel. Sauvegarde Android désactivée.

### Ariane — retour au sommaire
- Détection automatique des pages de chapitre (`/chapter-12`, `/chapitre-3`, `/ch-5`, `/chapter/45`, `/manga/titre/375`, `titre-chapter-1050`, `?chapter=12`, identifiants MangaDex…) et des sommaires (page listant au moins 5 chapitres).
- Mémorisation de la page d'où l'on est entré dans le premier chapitre ; sommaires appris enregistrés par série (hôte + identifiant de série).
- « Définir cette page comme sommaire » (menu ou appui long sur le bouton), modification et suppression des sommaires mémorisés.
- Priorité : sommaire manuel › sommaire appris › mémoire de l'onglet › chemin parent réel de l'adresse (Ariane ne devine jamais une adresse inventée).
- Le retour réutilise l'historique de l'onglet quand c'est possible (position de lecture du sommaire conservée).
- Bouton flottant dans l'application (aucune permission de superposition) : déplaçable, aimanté aux bords, taille et opacité réglables, position sauvegardée, visible aussi en plein écran, masquable. Appui = retour au sommaire, appui long = réglages rapides. Il n'apparaît que lorsqu'un sommaire est connu.

### Cache et performances
- Taille réelle du cache, vidage manuel, taille maximale (64 Mo à 1 Go) appliquée automatiquement en arrière-plan.
- Effacement de l'historique, des cookies/données de sites, des sommaires Ariane.
- Statistiques de blocage écrites par lots (toutes les 3 s), filtrage en mémoire (tables de hachage), analyse des listes hors du thread principal, vérification PBKDF2 hors du thread principal.
- Lecture automatique des médias seulement après un geste de l'utilisateur ; récupération propre si le moteur de rendu WebView plante.

## Architecture

Projet Kotlin + Jetpack Compose, un module Gradle `:app` découpé en paquets indépendants :

```
com.poseidon.browser
├── PoseidonApp / AppContainer   Démarrage et injection manuelle des composants
├── MainActivity                 Hôte Compose, plein écran, récents masqués, liens entrants
├── browser/    Moteur de navigation : BrowserController, WebViewClient, ChromeClient,
│               barre d'adresse (UrlInput), moteurs de recherche, téléchargements
├── tabs/       Gestionnaire d'onglets : BrowserTab, TabManager (veille, session, fermés)
├── adblock/    Moteur de blocage : FilterParser, FilterSet, FilterEngine (pur Kotlin),
│               AdBlockManager (listes, configuration par site, statistiques, mises à jour)
│               + assets/js/poseidon.js (Anti-Overlay, Anti-Clickbait, Anti-Popup)
├── security/   Gestionnaire de sécurité : LockPolicy (pur), CredentialStore (Keystore), LockManager
├── ariane/     Système Ariane : ArianeDetector et ArianeResolver (purs), ArianeManager
├── cache/      Gestionnaire de cache
├── data/       Room (historique, favoris, statistiques, sites, Ariane, session, téléchargements)
│               et DataStore (préférences)
└── ui/         Thème océan, écrans (navigateur, onglets, menus, réglages, verrouillage),
                composants (bouton flottant Ariane, rangées de réglages)
```

Plus de détails : [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

Les parties logiques (heuristiques d'Ariane, correspondance des filtres, règles de verrouillage, barre d'adresse) n'ont aucune dépendance Android et sont couvertes par des tests unitaires.

## Tests réalisés

- 28 tests unitaires JVM (filtres, modules indépendants, images jamais bloquées, heuristiques Ariane, règles de verrouillage, PBKDF2, barre d'adresse) : `./gradlew testDebugUnitTest`.
- Vérifié sur émulateur Android 13 : démarrage, accueil, menu, réglages, activation d'un code PIN, verrouillage à l'extinction de l'écran, rejet d'un mauvais code, déverrouillage avec le bon code, récupération après arrêt du moteur de rendu.
- **Non vérifié sur appareil** : le rendu de pages web (l'émulateur de test, sans accélération matérielle et avec une WebView ancienne, fait planter le moteur de rendu y compris pour l'application WebView Shell de Google). Le blocage réel (réseau, popups, redirections, overlays, clics invisibles), Ariane sur de vraies pages et la biométrie doivent donc être confirmés sur un téléphone réel.

## Compilation

Prérequis : JDK 17, Android SDK (plateforme 35, build-tools 35).

```bash
echo "sdk.dir=/chemin/vers/android-sdk" > local.properties
./gradlew testDebugUnitTest      # tests unitaires
./gradlew assembleDebug          # APK de débogage (com.poseidon.browser.debug)
./gradlew assembleRelease        # APK de production
```

La signature de production est lue dans `keystore.properties` (non versionné) :

```properties
storeFile=/chemin/vers/poseidon-release.jks
storePassword=…
keyAlias=poseidon
keyPassword=…
```

ou dans les variables d'environnement `POSEIDON_STORE_FILE`, `POSEIDON_STORE_PASSWORD`, `POSEIDON_KEY_ALIAS`, `POSEIDON_KEY_PASSWORD`. Sans clé, l'APK de production est signé avec la clé de débogage.

Régénérer les listes de filtrage intégrées :

```bash
curl -o /tmp/l/easylist.txt https://easylist.to/easylist/easylist.txt
curl -o /tmp/l/easyprivacy.txt https://easylist.to/easylist/easyprivacy.txt
curl -o /tmp/l/peterlowe.txt "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=nohtml&showintro=0&mimetype=plaintext"
python3 tools/build_filters.py /tmp/l
```

## Dépendances

| Bibliothèque | Version | Rôle |
|---|---|---|
| Kotlin / Compose compiler | 2.0.21 | Langage |
| Android Gradle Plugin | 8.7.3 | Compilation |
| Jetpack Compose BOM (UI, Foundation, Material 3, icônes) | 2024.12.01 | Interface |
| androidx.activity:activity-compose | 1.9.3 | Hôte Compose |
| androidx.fragment:fragment-ktx | 1.8.5 | Requis par BiometricPrompt |
| androidx.lifecycle (runtime, process, viewmodel-compose) | 2.8.7 | Cycle de vie, détection arrière-plan |
| androidx.webkit | 1.12.1 | Profils WebView (privé), scripts de début de document, messages JS |
| androidx.biometric | 1.1.0 | Empreinte digitale |
| androidx.room (runtime, ktx, compiler via KSP) | 2.6.1 | Données persistantes |
| androidx.datastore:datastore-preferences | 1.1.1 | Préférences |
| kotlinx-coroutines-android | 1.9.0 | Traitements asynchrones |
| junit | 4.13.2 | Tests unitaires |

Moteur web : Android System WebView (Chromium), mis à jour par le Play Store.

Listes de filtrage intégrées : EasyList et EasyPrivacy (© EasyList authors, GPLv3 / CC BY-SA 3.0, <https://easylist.to>) et la liste de serveurs publicitaires de Peter Lowe (<https://pgl.yoyo.org/adservers/>).

## Limites connues (v0.1.0)

- **Pas encore inclus** : lecteur d'images plein écran (phase 2), Hermès OCR + traduction (phase 3), panneau de lecture rapide.
- Blocage réseau par domaines et chemins de scripts : les règles cosmétiques d'EasyList (`##`) et les règles restreintes à un site ne sont pas appliquées ; certaines publicités servies par le site lui-même peuvent passer.
- Anti-Redirect se base sur le signal « geste utilisateur » de la WebView : une redirection légitime déclenchée par script (connexion, page d'attente) peut être interceptée ; le bandeau permet de l'ouvrir ou d'autoriser le site.
- Les fenêtres ouvertes sans adresse (`about:blank` rempli par script) ne sont pas ouvertes.
- Domaine principal calculé avec une liste réduite de suffixes publics (pas la Public Suffix List complète).
- Isolation des cookies en navigation privée seulement si la WebView du téléphone gère les profils multiples (WebView récente) ; sinon un avertissement est affiché.
- Les miniatures d'onglets ne sont pas conservées après redémarrage de l'application (elles réapparaissent à la visite).
- Téléchargements `blob:` et `data:` non pris en charge ; caméra, micro et géolocalisation refusés aux sites.
- Sur Android 8–9, le premier téléchargement demande l'autorisation de stockage puis doit être relancé.
- Ariane repose sur des heuristiques d'adresse : sur les sites aux adresses atypiques, utilisez « Définir cette page comme sommaire ».
