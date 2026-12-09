# Site de test : galerie → lecteur du site

Reproduit le parcours signalé : une galerie de miniatures, puis un lecteur JavaScript qui affiche d'abord la miniature puis l'image haute résolution, dimensionnée en JavaScript (`innerWidth` / `innerHeight`, recalcul au chargement et au `resize`), dans un conteneur `dir="rtl"`. Cinq façons d'ouvrir le lecteur : nouvelle page (`reader.html#n`), même page par hash, même page par `pushState`, `target=_blank`, `window.open`. Le lecteur affiche en bas son propre journal (viewport au moment de chaque dimensionnement).

```
python3 make_images.py
python3 -m http.server 8010
```

Sur le téléphone (même réseau) : `http://<adresse du PC>:8010/index.html`, comparer Chrome et Poséidon, et dans Poséidon utiliser Menu → Diagnostic d'affichage (mode développeur) avec le journal en direct.
