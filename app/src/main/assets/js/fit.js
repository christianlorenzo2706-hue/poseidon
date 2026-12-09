/* Poséidon – « Ajuster l'image à l'écran » (secours manuel, à la demande de l'utilisateur).
 * Ne touche QU'À l'image de lecture identifiée et à ses conteneurs directs (jamais à toutes les
 * images de la page). Styles d'origine mémorisés et rétablis par stop(). Réappliqué quand le
 * lecteur du site change d'image (MutationObserver limité au conteneur du lecteur, déconnecté
 * à l'arrêt). L'image n'est jamais remplacée par une copie : sa résolution d'origine est conservée. */
(function () {
  if (window.__poseidonFit) return;
  var F = window.__poseidonFit = { mode: null, img: null, container: null, info: null };
  var saved = []; // [élément, attribut style d'origine]
  var mo = null, timer = null, onResize = null, onLoad = null;

  function save(el) { for (var i = 0; i < saved.length; i++) if (saved[i][0] === el) return; saved.push([el, el.getAttribute('style')]); }
  function restore() {
    for (var i = saved.length - 1; i >= 0; i--) { var el = saved[i][0], st = saved[i][1]; if (st === null) el.removeAttribute('style'); else el.setAttribute('style', st); }
    saved = [];
  }
  function set(el, prop, val) { save(el); el.style.setProperty(prop, val, 'important'); }

  function visible(img) { var r = img.getBoundingClientRect(); return r.width > 0 && r.height > 0 && r.bottom > -innerHeight && r.top < innerHeight * 2; }
  function inChrome(img) { return !!(img.closest && img.closest('nav,header,footer,.navbar,.mobile-navbar,button,select')); }
  function find(root) {
    var list = (root || document).querySelectorAll('img'), best = null, bestScore = 0;
    for (var i = 0; i < list.length; i++) {
      var img = list[i];
      if (!visible(img) || inChrome(img)) continue;
      var nat = (img.naturalWidth || 0) * (img.naturalHeight || 0);
      var r = img.getBoundingClientRect();
      var score = Math.max(nat, r.width * r.height);
      if ((img.naturalWidth || r.width) < 120) continue;
      if (score > bestScore) { best = img; bestScore = score; }
    }
    return best;
  }
  function containerOf(img) {
    var withId = img.parentElement && img.parentElement.closest('[id]');
    var depth = 0, p = img.parentElement;
    while (p && p !== withId && depth < 4) { p = p.parentElement; depth++; }
    if (withId && p === withId && withId !== document.body && withId !== document.documentElement) return withId;
    var c = img.parentElement;
    if (c && c.tagName === 'PICTURE') c = c.parentElement;
    return c && c !== document.documentElement ? c : document.body;
  }

  /* Meilleure source déjà prévue par le site (srcset / attributs de chargement différé). */
  function upgradeSource(img, targetCssW) {
    var need = targetCssW * (window.devicePixelRatio || 1) * 0.75;
    if (img.naturalWidth >= need) return null;
    if (img.getAttribute('srcset') || (img.parentElement && img.parentElement.tagName === 'PICTURE')) {
      var sizes = Math.round(targetCssW) + 'px';
      if (img.getAttribute('sizes') !== sizes) { img.setAttribute('sizes', sizes); return 'srcset (sizes=' + sizes + ')'; }
      return null;
    }
    var attrs = ['data-src', 'data-original', 'data-lazy-src', 'data-full', 'data-hires', 'data-large'];
    for (var i = 0; i < attrs.length; i++) {
      var v = img.getAttribute(attrs[i]);
      if (v && !/^data:/.test(v)) {
        var abs; try { abs = new URL(v, location.href).href; } catch (e) { continue; }
        if (abs !== img.currentSrc && abs !== img.src) { img.src = abs; return attrs[i]; }
      }
    }
    return null;
  }

  function apply() {
    timer = null;
    var img = F.img;
    if (!img || !img.isConnected) { img = find(F.container && F.container.isConnected ? F.container : null) || find(null); if (img && img !== F.img) { restore(); F.img = img; } }
    if (!img) { F.info = { erreur: "aucune image de lecture trouvée" }; return; }
    var nw = img.naturalWidth, nh = img.naturalHeight;
    if (!nw || !nh) { F.info = { attente: 'image en cours de chargement' }; return; }
    var de = document.documentElement;
    var vw = de.clientWidth || innerWidth;
    var top = Math.max(0, Math.min((F.container || img).getBoundingClientRect().top + (window.scrollY || 0), innerHeight * 0.25));
    var vh = Math.max(100, innerHeight - top);
    var mode = F.mode, w, h;
    var tall = nh / nw > 2.5;
    if (mode === 'original') { w = nw; h = nh; }
    else if (mode === 'width' || ((mode === 'auto' || mode === 'fullscreen') && tall)) { w = vw; h = vw * nh / nw; }
    else if (mode === 'height') { h = vh; w = vh * nw / nh; }
    else { w = Math.min(vw, vh * nw / nh); h = w * nh / nw; }
    w = Math.round(w); h = Math.round(h);
    var upgraded = upgradeSource(img, w);

    set(img, 'width', w + 'px'); set(img, 'height', h + 'px');
    set(img, 'max-width', 'none'); set(img, 'max-height', 'none'); set(img, 'min-width', '0'); set(img, 'min-height', '0');
    set(img, 'display', 'block'); set(img, 'margin', '0 auto'); set(img, 'float', 'none'); set(img, 'object-fit', 'contain');
    set(img, 'transform', 'none'); set(img, 'position', 'relative'); set(img, 'left', 'auto'); set(img, 'right', 'auto'); set(img, 'top', 'auto');
    // Conteneurs directs : jamais plus étroits que l'image, contenu centré, défilement possible (rien n'est coupé).
    var p = img.parentElement, stop = F.container ? F.container.parentElement : null;
    for (var d = 0; p && p !== stop && p !== document.body && p !== de && d < 6; p = p.parentElement, d++) {
      var cs = getComputedStyle(p);
      if (p.tagName === 'PICTURE') { set(p, 'display', 'block'); continue; }
      // Conteneur au moins aussi large que l'image : rien ne déborde hors d'atteinte (même en rtl).
      if (p.clientWidth < w) { set(p, 'min-width', w + 'px'); set(p, 'max-width', 'none'); }
      if (cs.transform && cs.transform !== 'none') set(p, 'transform', 'none');
      if (cs.zoom && cs.zoom !== '1' && cs.zoom !== 'normal') set(p, 'zoom', '1');
      if (cs.float !== 'none') set(p, 'float', 'none');
      set(p, 'text-align', 'center');
      if (w > p.clientWidth || h > p.clientHeight) { if (cs.overflowX === 'hidden' || cs.overflowY === 'hidden') set(p, 'overflow', 'auto'); }
    }
    F.info = { mode: mode, naturelle: nw + 'x' + nh, affichee: w + 'x' + h, ecran: vw + 'x' + vh,
      source: upgraded ? 'meilleure source demandée : ' + upgraded : (nw < w * 0.9 ? "agrandie (aucune version plus grande proposée par le site)" : 'résolution suffisante'),
      conteneur: F.container ? (F.container.id ? '#' + F.container.id : F.container.tagName.toLowerCase()) : '?' };
  }
  function schedule() { if (!timer) timer = setTimeout(apply, 60); }

  F.apply = function (mode) {
    F.mode = mode;
    if (!F.img || !F.img.isConnected) { restore(); F.img = find(null); }
    if (!F.img) { F.info = { erreur: "aucune image de lecture trouvée" }; return JSON.stringify(F.info); }
    F.container = containerOf(F.img);
    if (!mo) {
      // Changement d'image par le lecteur du site (page suivante, hash, pushState) : nouvelle image dans le conteneur.
      mo = new MutationObserver(function (muts) {
        for (var i = 0; i < muts.length; i++) {
          var m = muts[i];
          if (m.type === 'childList') {
            for (var j = 0; j < m.addedNodes.length; j++) {
              var n = m.addedNodes[j]; if (n.nodeType !== 1) continue;
              var im = n.tagName === 'IMG' ? n : n.querySelector && n.querySelector('img');
              if (im) { restore(); F.img = im; schedule(); return; }
            }
            if (F.img && !F.img.isConnected) { restore(); F.img = null; schedule(); return; }
          } else if (m.target === F.img) schedule(); // src / srcset changés
        }
      });
      mo.observe(F.container, { childList: true, subtree: true, attributes: true, attributeFilter: ['src', 'srcset'] });
      onLoad = function (e) { if (e.target && e.target.tagName === 'IMG' && F.container && F.container.contains(e.target)) { if (e.target !== F.img) { restore(); F.img = e.target; } schedule(); } };
      F.container.addEventListener('load', onLoad, true);
      onResize = function () { schedule(); };
      window.addEventListener('resize', onResize);
    }
    apply();
    return JSON.stringify(F.info);
  };
  F.state = function () { return F.mode ? F.info : null; };
  F.stop = function () {
    if (mo) mo.disconnect(); mo = null;
    if (F.container && onLoad) F.container.removeEventListener('load', onLoad, true);
    if (onResize) window.removeEventListener('resize', onResize);
    if (timer) clearTimeout(timer);
    restore();
    delete window.__poseidonFit;
    return 'arrêté';
  };
})();
