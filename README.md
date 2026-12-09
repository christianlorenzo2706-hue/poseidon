# 🔱 Poséidon — navigateur Android

Poséidon est un navigateur Android moderne, rapide et sécurisé, pensé pour la lecture de mangas, manhwas, manhuas et BD en ligne.

> **Version 0.3.0 — phase 3 Hermès** : traduction des bulles dans le lecteur plein écran (OCR sur l'appareil, traduction hors ligne ou en ligne avec votre clé, rendu dans la bulle, image d'origine jamais modifiée), « Ouvrir des images » / « Ouvrir un dossier d'images » de l'appareil. Base de données migrée 2 → 3 (glossaire), données conservées.
> **Version 0.2.2** : diagnostic d'affichage (mode développeur), bascules d'isolation, « Ajuster l'image à l'écran », desktop.js limité à la version pour ordinateur.
> **Version 0.2.1** : WebView dimensionnée avant le premier chargement, agent Chrome et « Version pour ordinateur ».
> **Version 0.2.0 — phases 1 et 2** : navigateur, onglets, bloqueur modulaire, verrouillage, Ariane, **lecteur d'images plein écran et panneau de lecture rapide**.
> La v0.2.0 s'installe par-dessus la v0.1.0 (même signature) ; vos données sont conservées (migration de base 1 → 2).

## Fonctionnalités opérationnelles (v0.3.0)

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

### Image du lecteur d'un site affichée en petit (v0.2.2)
- **Problème signalé** : sur une galerie, après un appui sur une miniature, le lecteur **du site** s'ouvre (barre et boutons corrects) mais l'image reste petite en haut à droite, alors que Chrome l'affiche en pleine largeur.
- **Cause : non prouvée à ce jour.** L'hypothèse de la v0.2.1 (WebView chargée avant d'avoir sa taille) **n'a pas corrigé** le problème. Sans l'adresse du site et sans moteur de rendu fonctionnel sur l'émulateur de test, la cause n'a pas pu être reproduite ; la v0.2.2 fournit donc les outils pour l'établir sur le téléphone (ci-dessous) au lieu d'un correctif approximatif.
- **Mode développeur** (Réglages → Développeur) puis menu « Diagnostic d'affichage » : rapport copiable / partageable avec, pour chaque grande image visible, tailles naturelle / client / offset, `getBoundingClientRect`, `currentSrc`, `srcset`, `<source>`, attributs de chargement différé, largeur disponible du parent, CSS calculé de l'image et de 6 parents (largeur, hauteur, max-*, position, transform, zoom, display, float, object-fit, overflow, flex, grid…) et un verdict « miniature » / « haute résolution affichée trop petite » ; état de la page (innerWidth, clientWidth, devicePixelRatio, visualViewport, balise viewport, UA réel, referrer, opener, sessionStorage, localStorage) ; réglages WebView, injections actives, modules actifs et **requêtes bloquées** de la page.
- **Journal en direct** : suit, sans recharger et sans modifier la mise en page, chaque ajout ou changement d'image (src, srcset, style, taille), chargement, erreur, redimensionnement, navigation hash / pushState / popstate et plein écran, **avec la taille du viewport à cet instant**, ainsi que les évènements côté application (taille de la vue WebView, échelle, pages) et toutes les requêtes de la page. Il continue dans un nouvel onglet ouvert par le site (nouvelle fenêtre).
- **Bascules d'isolation** (onglet actuel, temporaires) : UA natif, script de page, desktop.js, `useWideViewPort`, `loadWithOverviewMode`, chacun des 7 modules ; « Configuration minimale », « Tout réactiver » et **réactivation progressive** brique par brique.
- **Ajuster l'image à l'écran** (menu) : Automatique, Largeur, Hauteur, Taille originale, Plein écran. Seules l'image du lecteur identifiée et ses conteneurs directs sont modifiés (jamais toutes les images), proportions conservées, image centrée, défilement possible, rien n'est coupé ; réappliqué automatiquement quand le lecteur change d'image (observateur limité au conteneur du lecteur, déconnecté au retrait). Si le site propose une meilleure source (`srcset`, attributs de chargement différé), elle est demandée ; l'image n'est jamais remplacée par une copie, sa résolution d'origine reste disponible (lecteur Poséidon, futur OCR).
- **desktop.js** n'est plus installé que dans les onglets en version pour ordinateur (retiré dès le retour en mobile ; il garde en plus sa vérification de l'agent utilisateur).

### Affichage des pages comme dans Chrome (v0.2.1)
- La WebView reçoit sa taille réelle avant le premier chargement (taille de la zone web mesurée par l'hôte Compose, écran à défaut), puis suit les redimensionnements. Mesure de prudence : elle **n'a pas résolu** le problème d'image ci-dessus.
- **Agent utilisateur « Chrome »** : l'agent par défaut d'une WebView contient `; wv` et `Version/4.0`, par lesquels certains sites reconnaissent une WebView et servent une autre mise en page. Poséidon envoie désormais l'agent de Chrome Android (`Mozilla/5.0 (Linux; Android 10; K) … Chrome/<version de la WebView>.0.0.0 Mobile Safari/537.36`).
- **Version pour ordinateur** : case à cocher dans le menu, par onglet. Elle applique l'agent de Chrome sur Linux (`X11; Linux x86_64`, sans `Mobile`), ignore le viewport mobile de la page (largeur de mise en page 1280 px, vue d'ensemble) et recharge la page sans cache. Le choix est mémorisé **par site** (sauf en navigation privée), s'applique aux onglets réveillés et aux navigations vers un autre site, et une option « Version pour ordinateur par défaut » existe dans Réglages → Général (avec la liste des sites mémorisés, effaçable).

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

### Lecteur d'images plein écran (v0.2.0)
- **Ouverture** : appui long sur une image → « Lire en plein écran » (le lecteur s'ouvre sur cette image, au sein du chapitre si elle en fait partie), ou Menu → « Mode lecture (images de la page) ».
- Le même appui long propose aussi : ouvrir l'image dans un nouvel onglet, télécharger l'image, copier son adresse ; sur un lien : nouvel onglet, onglet privé, copier le lien.
- **Détection des images du chapitre** (script `assets/js/reader_extract.js`, lecture seule du DOM) : balises `<img>` avec `src`, `currentSrc`, `srcset` (plus grande variante), `<picture>`, et attributs de chargement paresseux (`data-src`, `data-lazy-src`, `data-original`, `data-srcset`…). Filtrage : petites images, icônes/logos/avatars/bannières, espaceurs, domaines publicitaires connus (listes du bloqueur), doublons ; conservation du conteneur principal (lecteur) et de l'ordre du document.
- **Chargement** : l'image d'origine est téléchargée avec les cookies de la WebView (y compris le profil privé), le `Referer` de la page et l'agent utilisateur — exactement ce que la page affiche déjà, sans contourner de protection. Les octets d'origine sont conservés (**aucune recompression**), 3 téléchargements en parallèle, préchargement limité (0 à 4 images suivantes + la précédente), cache disque limité à 150 Mo ; les images des onglets privés sont effacées à la fermeture du lecteur.
- **Mode pages** (horizontal) : zoom par pincement, double appui, déplacement, glissement page suivante/précédente, zones de toucher sur les bords, sens **gauche → droite** ou **droite → gauche (manga japonais)**, ajustement automatique / largeur / hauteur / page entière, bouton « Taille réelle » (1 pixel image = 1 pixel écran). Décodage par tuiles hors du fil principal (Subsampling Scale Image View) : les très grandes images restent nettes sans saturer la mémoire.
- **Mode webtoon** (défilement vertical continu) : les longues bandes sont découpées en tranches décodées à la demande (`BitmapRegionDecoder`, 2 décodages en parallèle hors du fil principal, cache mémoire borné à 1/6 du tas, 16–96 Mo) ; pincement à deux doigts, double appui (×2), déplacement horizontal une fois zoomé.
- **Mode automatique** : webtoon si la majorité des images sont des bandes verticales (hauteur ≥ 2 × largeur), sinon pages.
- **Position mémorisée par chapitre** (image et avancement dans la bande), clé = adresse normalisée (sans `#…`, `utm_*`, `fbclid`, `page`…) ; reprise automatique à la réouverture. Jamais enregistrée pour les onglets privés ; désactivable et effaçable dans Réglages → Lecteur d'images.
- **Solutions de secours** quand aucune image n'est détectée : choix manuel parmi les images de la page (miniatures, sélection multiple), **capture de l'écran affiché**, ou **capture de toute la page** par défilement (jusqu'à 40 écrans, PNG sans perte) ; sinon un message explique l'incompatibilité (images dessinées en `<canvas>`, images `blob:`).
- **Coupure réseau** : message clair par image, bouton « Recharger l'image », rechargement automatique des images en échec au retour du réseau.

### Panneau de lecture rapide (v0.2.0)
Discret et entièrement masquable (appui au centre de l'image ; il se masque seul après 3,5 s à l'ouverture ; seul un petit compteur « 3 / 24 » reste visible) :
- Curseur de navigation dans le chapitre, titre et numéro d'image.
- **Sommaire (Ariane)** : ferme le lecteur et revient au sommaire du manga (actif seulement si un sommaire est connu).
- **Mode pages / webtoon**, **sens de lecture**, **ajustement**, **taille réelle**.
- **Verrouillage de la rotation** (rétabli à la fermeture du lecteur).
- **Luminosité** de la fenêtre (curseur) ou luminosité système ; la luminosité du système n'est jamais modifiée.
- **Écran toujours allumé**.
- **Page d'origine** : ferme le lecteur et fait défiler la page web jusqu'à l'image en cours.

### Hermès — traduction des mangas (v0.3.0)
Hermès travaille dans le lecteur plein écran, sur le **fichier d'origine** de chaque page (jamais sur l'image réduite affichée).
- **Chaîne** : OCR local (ML Kit Text Recognition v2, modèles latin, japonais, coréen et chinois **inclus dans l'APK**, aucun service Google requis) → regroupement des lignes en bulles et ordre de lecture (japonais vertical : colonnes de droite à gauche ; bulles de droite à gauche en manga) → contour de la bulle par remplissage (flood fill) → identification de la langue (ML Kit Language ID) → traduction → nettoyage → mise en page.
- **Nettoyage** : seuls les pixels d'encre du texte d'origine sont repeints, avec le fond voisin (remplissage progressif), et jamais au-delà de l'intérieur de la bulle. Aucun rectangle opaque, aucun redessin génératif.
- **Mise en page** : texte placé dans la forme réelle de la bulle (largeur disponible ligne par ligne), taille de police automatique, retour à la ligne, taille minimale lisible. Si la traduction ne tient pas : en ligne, le modèle reçoit une longueur maximale par bulle ; sinon, la bulle n'est pas nettoyée et une **pastille « T »** s'affiche ; un appui ouvre la traduction complète.
- **Calque réversible** : la traduction est un calque dessiné par-dessus l'image, qui suit le zoom et le déplacement sans nouvelle analyse. Bascule instantanée **original / traduction** (panneau ou pastille « Traduit » en bas à gauche).
- **Onomatopées et texte hors bulle** ignorés par défaut (grands caractères stylisés, texte non entouré d'une bulle fermée) ; option « Traduire aussi le texte hors des bulles » (cartouches).
- **Modes** : Original (aucune analyse), **Automatique** (page affichée dès qu'elle est chargée, puis 1 à 2 pages suivantes préparées), **Manuel** (« Traduire la page »), **Sélectif** (toucher une bulle, ou « Tracer une zone » en mode pages).
- **Hors ligne** (par défaut) : ML Kit Translate sur l'appareil ; écran **Réglages → Hermès → Modèles hors ligne** : liste des langues, téléchargement (Wi-Fi seulement si souhaité), suppression, taille mesurée sur l'appareil. Aucun téléchargement implicite : un modèle manquant est signalé.
- **En ligne (facultatif)** avec **votre propre clé** : DeepL (contexte des pages précédentes, glossaire protégé), ou un service compatible OpenAI (adresse et modèle au choix ; traduction contextuelle : pages précédentes du chapitre + glossaire + longueur maximale par bulle). La clé est chiffrée par l'Android Keystore. **Seul le texte reconnu est envoyé, jamais l'image.** Le mode actif est toujours affiché (« Hors ligne · ML Kit », « En ligne · DeepL »…). Sans réseau, repli automatique hors ligne si les modèles sont installés.
- **Glossaire par série** (panneau → Glossaire) : terme d'origine → traduction imposée (ou conservée telle quelle pour un nom propre). Hors ligne, les termes sont protégés par des jetons pendant la traduction.
- **Panneau rapide** : Hermès activé/désactivé, mode, langue de traduction (français par défaut), voir l'original / la traduction, traduire la page (Manuel), tracer une zone (Sélectif), nouvelle tentative, glossaire, et une ligne d'état réelle (moteur, langues, nombre de bulles, bulles ignorées, erreur).
- **Ressources** : une seule page analysée à la fois, hors du fil principal ; page affichée prioritaire ; changement rapide de page = traitements abandonnés annulés, et un résultat n'est appliqué que si la page affichée est toujours la même (clé = empreinte SHA-256 du contenu) ; aucune analyse au zoom ou au déplacement ; aucune analyse quand Hermès est désactivé ou en mode Original (modèles libérés après 5–20 s) ; appareil à faible mémoire : au plus 1 page préparée et analyse à résolution réduite ; mémoire faible du système : pas de préchargement, caches vidés. Cache mémoire (6–16 pages) + cache disque des traductions avec taille maximale (32 à 256 Mo) et vidage dans Réglages → Hermès.
- **Erreurs** : OCR ou traduction en échec = message dans la ligne d'état, la page reste lisible et le navigateur utilisable ; « Nouvelle tentative » ; au retour du réseau, les pages en échec sont relancées.

### Ouvrir des images de l'appareil (v0.3.0)
Menu → **Ouvrir des images de l'appareil** (sélecteur système, sélection multiple) ou **Ouvrir un dossier d'images** (dossier choisi dans le sélecteur, images triées par nom avec ordre naturel). Aucune autorisation de stockage : seuls les fichiers choisis sont lus, copiés dans le cache privé du lecteur.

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
├── reader/     Lecteur : ImageDetection et ReaderMath (purs), ReaderImageLoader, ReaderController
│               + assets/js/reader_extract.js (détection des images du chapitre)
├── hermes/     Hermès : logique pure (BubbleGrouper, BubbleDetector, TextFitter, Glossary,
│               PageWorkQueue, Inpaint, HermesKeys), HermesController (file, caches, moteurs)
│               ocr/ (ML Kit), translation/ (ML Kit, DeepL, compatible OpenAI),
│               rendering/ (PageAnalyzer, HermesOverlay)
├── cache/      Gestionnaire de cache
├── data/       Room (historique, favoris, statistiques, sites, Ariane, session, téléchargements)
│               et DataStore (préférences)
└── ui/         Thème océan, écrans (navigateur, onglets, menus, réglages, verrouillage),
                composants (bouton flottant Ariane, rangées de réglages),
                ui/reader (lecteur pages/webtoon, panneau rapide, menu d'appui long, secours)
```

Plus de détails : [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

Les parties logiques (heuristiques d'Ariane, correspondance des filtres, règles de verrouillage, barre d'adresse, filtrage des images du lecteur, clés de position, calculs d'ajustement et de découpage) n'ont aucune dépendance Android et sont couvertes par des tests unitaires.

## Tests réalisés

- **v0.3.0 — Hermès, sur émulateur Android 13 (sans accélération), pages de manga synthétiques** (bulles anglaises, bulles japonaises verticales, onomatopées « BOOM! » / « ドン », cartouche de narration) ouvertes depuis l'appareil, moteur hors ligne ML Kit, cible français :
  - chaîne complète OCR → traduction → rendu dans la bulle (nettoyage de l'encre d'origine, texte français ajusté dans la forme de la bulle), onomatopées ignorées, cartouche traduit ;
  - test 7 : mode Automatique, pages suivantes préparées (page 2 déjà traduite à l'arrivée) ; dossier mélangé anglais → japonais : écriture détectée de nouveau sur la page japonaise ;
  - test 8 : traductions dans les bulles (pas de débordement observé sur les 6 pages) ;
  - test 9 : « Voir l'original » / « Voir la traduction » dans le panneau (bascule instantanée, sans nouvelle analyse) ;
  - test 10 : mode avion, modèles installés : traduction hors ligne correcte ;
  - test 11 : trois appuis rapides de page en page : la page affichée reçoit sa propre traduction, aucun résultat appliqué à la mauvaise page ;
  - test 12 : page blanche → « Hermès : rien à traduire » ; fichier corrompu → non ouvert, sans plantage ; modèle manquant → message clair ; le lecteur et le navigateur restent utilisables (retour à l'accueil hors ligne) ;
  - Non testé : moteurs en ligne (pas de clé), vraies pages de sites, téléphone réel, mode webtoon avec Hermès.
- 86 tests unitaires JVM dont 31 pour Hermès (regroupement des bulles et ordre de lecture, détection des bulles, ajustement du texte, glossaire, clés, file de travail, lettrage en majuscules).
- Tests des versions précédentes (`./gradlew testDebugUnitTest`) :
  - v0.2.2 (7) : bascules d'isolation (normal, minimal, réactivation progressive une brique à la fois, description), décodage des résultats JavaScript, ressources d'un lecteur de galerie jamais bloquées par les listes embarquées (scripts, CSS et images du CDN) alors que les régies de la même page le sont.
  - v0.2.1 (5) : agents utilisateurs mobile/ordinateur, repli sans version de Chrome, choix par site.
  - v0.1.0 (28) : filtres, modules indépendants, images jamais bloquées, heuristiques Ariane, règles de verrouillage, PBKDF2, barre d'adresse.
  - v0.2.0 (15) : détection des images de chapitre (ordre du document, petites images, publicités par indice et par domaine, chargement paresseux, doublons, schémas refusés, espaceurs, groupe principal, image appuyée, détection webtoon), position de lecture (normalisation de la clé de chapitre, reprise bornée), ajustement, sous-échantillonnage, découpage des bandes, ordre de préchargement.
- v0.2.0 vérifié sur émulateur Android 13 : installation **par-dessus la v0.1.0** (même signature, versionCode 1 → 2) avec conservation des réglages et migration de la base sans erreur ; nouvelle entrée de menu « Mode lecture » (grisée sans page chargée) ; écran Réglages → Lecteur d'images.
- Vérifié sur émulateur Android 13 : démarrage, accueil, menu, réglages, activation d'un code PIN, verrouillage à l'extinction de l'écran, rejet d'un mauvais code, déverrouillage avec le bon code, récupération après arrêt du moteur de rendu.
- v0.2.2 : comparaisons de rendu dans Chrome sans interface en émulation mobile (412 px, DPR 2,625) — lecteur hitomi.la (mobile, UA WebView, scripts Poséidon, UA ordinateur ± desktop.js, préférences d'ajustement en cookie, fenêtre de taille fausse au chargement) et site de test local galerie → lecteur (nouvelle page, hash, pushState, `target=_blank`, `window.open`, page suivante) : image en pleine largeur dans tous les cas, **défaut non reproduit hors WebView**. « Ajuster l'image à l'écran » vérifié sur une image volontairement réduite en haut à droite (Automatique / Largeur / Hauteur / Taille originale, réapplication à la page suivante, retrait complet). Émulateur Android 14 (WebView 113) : l'application démarre, mais le moteur de rendu plante (signal 5) comme sur Android 13 — **rendu WebView réel non vérifié**.
- v0.2.1 : installation par-dessus la v0.2.0 vérifiée sur émulateur (versionCode 3). **Non vérifié** : le correctif de taille, l'agent utilisateur envoyé et la case « Version pour ordinateur » sur une vraie page (le moteur de rendu de l'émulateur plante ; à confirmer sur téléphone).
- **Non vérifié sur appareil** : le rendu de pages web (l'émulateur de test, sans accélération matérielle et avec une WebView 101, fait planter le moteur de rendu y compris pour l'application WebView Shell de Google ; nouvel essai en v0.2.0 avec un autre modèle de processeur émulé et V8 sans JIT : même plantage). Le blocage réel, Ariane sur de vraies pages, la biométrie et **tout le lecteur sur de vraies pages** (détection, chargement, gestes, modes, panneau, captures) doivent donc être confirmés sur un téléphone réel.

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
| com.davemorrissey.labs:subsampling-scale-image-view-androidx | 3.10.0 | Lecteur : zoom et décodage par tuiles (Apache 2.0) |
| kotlinx-coroutines-android | 1.9.0 | Traitements asynchrones |
| kotlinx-coroutines-play-services | 1.9.0 | `await` sur les tâches ML Kit |
| com.google.mlkit:text-recognition (+ -japanese, -korean, -chinese) | 16.0.1 | Hermès : OCR sur l'appareil, modèles inclus dans l'APK |
| com.google.mlkit:language-id | 17.0.6 | Hermès : identification de la langue |
| com.google.mlkit:translate | 17.0.3 | Hermès : traduction hors ligne (modèles téléchargés à la demande, ~30–45 Mo par langue) |
| androidx.documentfile | 1.0.1 | Ouverture d'un dossier d'images |
| junit | 4.13.2 | Tests unitaires |
| org.json:json, kotlinx-coroutines-test | 20240303, 1.9.0 | Tests unitaires (JVM) |

Moteur web : Android System WebView (Chromium), mis à jour par le Play Store.

Listes de filtrage intégrées : EasyList et EasyPrivacy (© EasyList authors, GPLv3 / CC BY-SA 3.0, <https://easylist.to>) et la liste de serveurs publicitaires de Peter Lowe (<https://pgl.yoyo.org/adservers/>).

## Limites connues (v0.3.0)

- **Hermès** :
  - Testé sur émulateur uniquement avec des **pages de manga synthétiques** (bulles anglaises et japonaises verticales générées) ouvertes depuis l'appareil ; non vérifié sur de vraies pages de sites ni sur le téléphone.
  - Moteurs en ligne (DeepL, compatible OpenAI) **non testés avec de vraies clés** ; seul le moteur hors ligne ML Kit a été vérifié.
  - Qualité de la traduction hors ligne limitée (ML Kit traduit bulle par bulle, sans contexte ; les jeux de mots et le ton ne sont pas conservés).
  - Détection des bulles heuristique : les bulles non fermées, très stylisées, ou le texte posé directement sur un dessin peuvent être ignorés ou laissés en original ; onomatopées non traduites.
  - « Tracer une zone » (Sélectif) seulement en mode pages, pas en webtoon (en webtoon : toucher une bulle).
  - L'OCR japonais vertical de ML Kit peut mal lire les petits kana (furigana) ; textes manuscrits rarement reconnus.
  - Observé en test : ML Kit hors ligne renvoie parfois une phrase inchangée (« IS ANYONE THERE? » restée en anglais malgré le passage en casse de phrase) ; l'OCR japonais a mal lu une bulle (traduction fausse) ; une petite trace de ponctuation japonaise (« 。 ») peut rester après nettoyage.
  - Une page de dessin sans texte relance la détection d'écriture (4 passes OCR) si la langue d'origine est « Automatique » ; choisir la langue d'origine évite ce coût.
  - Modèles OCR inclus dans l'APK (fonctionne sans services Google et immédiatement hors ligne), au prix d'un APK plus lourd.
- Lecteur : les images dessinées dans un `<canvas>` ou chargées en `blob:` ne sont pas extractibles (utiliser la capture). Les images servies uniquement à la WebView par un mécanisme non reproductible (jeton éphémère en JavaScript, en-têtes spécifiques) peuvent être refusées par le serveur : le lecteur affiche alors l'erreur HTTP ; la capture reste possible.
- Lecteur : la détection se fait sur les images déjà présentes dans le DOM ; un site qui n'insère les pages suivantes qu'au défilement n'expose que celles déjà insérées (faire défiler la page puis relancer, ou utiliser la capture de toute la page).
- Mode webtoon : les tranches sont décodées à la résolution de l'écran (sous-échantillonnées seulement si l'image fait au moins deux fois la largeur de l'écran) ; le zoom ×4 peut donc paraître légèrement moins net qu'en mode pages. Les GIF ne sont pas découpés (affichés en une seule image).
- Version pour ordinateur : `navigator.userAgentData` (indices client) reste celui d'un mobile ; le changement d'agent lors d'un retour arrière entre deux sites de réglages différents n'est pas appliqué à la page restaurée ; la largeur de mise en page est fixée à 1280 px.
- Lecteur : les zones de toucher (bords gauche/droit) n'existent qu'en mode pages ; en mode webtoon un appui affiche/masque le panneau.
- La capture de page utilise le dessin logiciel de la WebView : les vidéos et contenus WebGL peuvent apparaître vides.
- Blocage réseau par domaines et chemins de scripts : les règles cosmétiques d'EasyList (`##`) et les règles restreintes à un site ne sont pas appliquées ; certaines publicités servies par le site lui-même peuvent passer.
- Anti-Redirect se base sur le signal « geste utilisateur » de la WebView : une redirection légitime déclenchée par script (connexion, page d'attente) peut être interceptée ; le bandeau permet de l'ouvrir ou d'autoriser le site.
- Les fenêtres ouvertes sans adresse (`about:blank` rempli par script) ne sont pas ouvertes.
- Domaine principal calculé avec une liste réduite de suffixes publics (pas la Public Suffix List complète).
- Isolation des cookies en navigation privée seulement si la WebView du téléphone gère les profils multiples (WebView récente) ; sinon un avertissement est affiché.
- Les miniatures d'onglets ne sont pas conservées après redémarrage de l'application (elles réapparaissent à la visite).
- Téléchargements `blob:` et `data:` non pris en charge ; caméra, micro et géolocalisation refusés aux sites.
- Sur Android 8–9, le premier téléchargement demande l'autorisation de stockage puis doit être relancé.
- Ariane repose sur des heuristiques d'adresse : sur les sites aux adresses atypiques, utilisez « Définir cette page comme sommaire ».
