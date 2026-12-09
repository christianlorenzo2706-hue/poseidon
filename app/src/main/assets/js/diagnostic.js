/* Poséidon – diagnostic du rendu (lecture seule : rien n'est modifié dans la page).
 * Renvoie un texte lisible (copiable) décrivant le viewport, les images principales
 * visibles, leurs conteneurs, et le journal en direct s'il est actif. */
(function () {
  var PROPS = ['display', 'position', 'width', 'height', 'max-width', 'max-height', 'min-width', 'min-height', 'transform', 'zoom',
    'float', 'object-fit', 'object-position', 'overflow', 'overflow-x', 'overflow-y', 'flex', 'flex-direction', 'justify-content',
    'align-items', 'grid-template-columns', 'text-align', 'margin-left', 'margin-right', 'padding-left', 'padding-right', 'box-sizing', 'direction'];
  function css(el) {
    var cs = getComputedStyle(el), o = {};
    for (var i = 0; i < PROPS.length; i++) {
      var v = cs.getPropertyValue(PROPS[i]);
      if (v !== '' && v !== 'none' && v !== 'normal' && v !== 'auto' && v !== '0px' && v !== 'visible' && v !== 'static' && v !== 'start' && v !== 'ltr') o[PROPS[i]] = v;
    }
    o.display = cs.display;
    return o;
  }
  function desc(el) {
    var s = el.tagName.toLowerCase();
    if (el.id) s += '#' + el.id;
    if (typeof el.className === 'string' && el.className.trim()) s += '.' + el.className.trim().split(/\s+/).slice(0, 3).join('.');
    return s;
  }
  function rect(el) { var r = el.getBoundingClientRect(); return { x: Math.round(r.left), y: Math.round(r.top), width: Math.round(r.width), height: Math.round(r.height) }; }
  var vw = window.innerWidth, vh = window.innerHeight;
  var imgs = Array.prototype.slice.call(document.querySelectorAll('img'));
  var scored = imgs.map(function (img) {
    var r = img.getBoundingClientRect();
    var visible = r.bottom > 0 && r.right > 0 && r.top < vh * 2 && r.left < vw * 2 && r.width > 0 && r.height > 0;
    var area = Math.max(r.width * r.height, (img.naturalWidth || 0) * (img.naturalHeight || 0) / 50);
    return { img: img, score: visible ? area : 0 };
  }).filter(function (x) { return x.score > 0 && ((x.img.naturalWidth || 0) >= 200 || x.img.getBoundingClientRect().width >= 150); })
    .sort(function (a, b) { return b.score - a.score; }).slice(0, 3);
  var images = scored.map(function (x) {
    var img = x.img, parents = [], p = img.parentElement;
    for (var d = 0; p && d < 6; p = p.parentElement, d++) {
      parents.push({ el: desc(p), clientWidth: p.clientWidth, clientHeight: p.clientHeight, rect: rect(p), css: css(p) });
      if (p === document.body) break;
    }
    var container = img.closest('[id]');
    var lazy = {};
    ['data-src', 'data-lazy-src', 'data-original', 'data-srcset', 'srcset', 'sizes', 'loading'].forEach(function (a) { var v = img.getAttribute(a); if (v) lazy[a] = v.slice(0, 300); });
    var pic = img.parentElement && img.parentElement.tagName === 'PICTURE' ? Array.prototype.map.call(img.parentElement.querySelectorAll('source'), function (s) { return { type: s.type, srcset: (s.srcset || '').slice(0, 300), media: s.media }; }) : [];
    var dispW = img.getBoundingClientRect().width;
    return {
      el: desc(img), containerId: container ? container.id : null,
      naturalWidth: img.naturalWidth, naturalHeight: img.naturalHeight,
      clientWidth: img.clientWidth, clientHeight: img.clientHeight,
      offsetWidth: img.offsetWidth, offsetHeight: img.offsetHeight,
      rect: rect(img), currentSrc: (img.currentSrc || img.src || '').slice(0, 300), attributes: lazy, pictureSources: pic,
      parentAvailableWidth: img.parentElement ? img.parentElement.clientWidth : null,
      // Miniature réelle (peu de pixels) ou grande image affichée trop petite ?
      verdict: img.naturalWidth > 0 && img.naturalWidth < 400 ? 'miniature (image téléchargée de petite taille)' :
        (dispW < vw * 0.6 && img.naturalWidth >= vw * 0.6 ? 'image haute résolution affichée trop petite' : 'taille d\'affichage cohérente'),
      css: css(img), parents: parents
    };
  });
  var meta = document.querySelectorAll('meta[name=viewport]');
  var o = {
    url: location.href, userAgent: navigator.userAgent,
    innerWidth: vw, innerHeight: vh, outerWidth: window.outerWidth,
    docClientWidth: document.documentElement.clientWidth, docScrollWidth: document.documentElement.scrollWidth,
    bodyScrollWidth: document.body ? document.body.scrollWidth : null,
    devicePixelRatio: window.devicePixelRatio, screen: { width: screen.width, height: screen.height },
    visualViewport: window.visualViewport ? { width: Math.round(visualViewport.width), height: Math.round(visualViewport.height), scale: visualViewport.scale, offsetLeft: Math.round(visualViewport.offsetLeft) } : null,
    viewportMeta: Array.prototype.map.call(meta, function (m) { return m.getAttribute('content'); }),
    poseidonDesktopScript: !!window.__poseidonDesktop, poseidonPageScript: !!window.__poseidon,
    poseidonFit: window.__poseidonFit ? window.__poseidonFit.state() : null,
    localStorage: (function () { try { localStorage.setItem('__p', '1'); localStorage.removeItem('__p'); return true; } catch (e) { return false; } })(),
    cookiesEnabled: navigator.cookieEnabled,
    images: images
  };
  function kv(obj) { return Object.keys(obj).map(function (k) { return k + ': ' + obj[k]; }).join('; '); }
  var L = [];
  L.push('== Page ==');
  L.push('URL : ' + o.url);
  L.push('UA réel : ' + o.userAgent);
  L.push('innerWidth x innerHeight : ' + o.innerWidth + ' x ' + o.innerHeight + ' | documentElement.clientWidth : ' + o.docClientWidth +
    ' | scrollWidth : ' + o.docScrollWidth + ' | devicePixelRatio : ' + o.devicePixelRatio);
  L.push('visualViewport : ' + (o.visualViewport ? o.visualViewport.width + ' x ' + o.visualViewport.height + ', échelle ' + o.visualViewport.scale : 'indisponible') +
    ' | écran : ' + o.screen.width + ' x ' + o.screen.height);
  L.push('meta viewport : ' + (o.viewportMeta.length ? o.viewportMeta.join(' | ') : 'absente'));
  L.push('Scripts Poséidon dans la page : page=' + o.poseidonPageScript + ', desktop.js=' + o.poseidonDesktopScript + ', ajustement=' + (o.poseidonFit ? JSON.stringify(o.poseidonFit) : 'non'));
  L.push('localStorage : ' + (o.localStorage ? 'disponible' : 'INDISPONIBLE') + ' | cookies : ' + o.cookiesEnabled);
  var ss = -1; try { ss = sessionStorage.length; } catch (e) {}
  L.push('document.referrer : ' + (document.referrer || '(vide)') + ' | window.opener : ' + (window.opener ? 'présent' : 'absent') +
    ' | sessionStorage : ' + (ss < 0 ? 'INDISPONIBLE' : ss + ' clé(s)') + ' | history.length : ' + history.length);
  L.push('html : ' + kv(css(document.documentElement)));
  if (document.body) L.push('body' + (document.body.className ? '.' + document.body.className : '') + ' : ' + kv(css(document.body)));
  if (!images.length) L.push('Aucune grande image visible.');
  images.forEach(function (im, i) {
    L.push('');
    L.push('== Image ' + (i + 1) + ' : ' + im.el + (im.containerId ? ' (dans #' + im.containerId + ')' : '') + ' ==');
    L.push('Verdict : ' + im.verdict);
    L.push('naturelle : ' + im.naturalWidth + ' x ' + im.naturalHeight + ' | client : ' + im.clientWidth + ' x ' + im.clientHeight +
      ' | offset : ' + im.offsetWidth + ' x ' + im.offsetHeight);
    L.push('getBoundingClientRect : x=' + im.rect.x + ' y=' + im.rect.y + ' ' + im.rect.width + ' x ' + im.rect.height);
    L.push('largeur disponible du parent : ' + im.parentAvailableWidth);
    L.push('currentSrc : ' + im.currentSrc);
    if (Object.keys(im.attributes).length) L.push('attributs : ' + JSON.stringify(im.attributes));
    if (im.pictureSources.length) L.push('<source> : ' + JSON.stringify(im.pictureSources));
    L.push('CSS image : ' + kv(im.css));
    im.parents.forEach(function (p) { L.push('  parent ' + p.el + ' (' + p.clientWidth + ' x ' + p.clientHeight + ') : ' + kv(p.css)); });
  });
  var W = window.__poseidonDiagWatch;
  if (W) { L.push(''); L.push('== Journal en direct (' + W.events.length + ' évènements) =='); L.push(W.text()); }
  return L.join('\n');
})()
