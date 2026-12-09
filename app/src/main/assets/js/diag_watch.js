/* Poséidon – journal de diagnostic en direct (mode développeur uniquement).
 * Observe, sans rien modifier à la mise en page, ce qui arrive aux images pendant la vie
 * de la page : ajout d'images, changement de src/srcset/style/taille, chargements, erreurs,
 * redimensionnements, navigations par hash/pushState, plein écran. Chaque évènement note
 * l'état du viewport À CE MOMENT-LÀ (innerWidth, clientWidth, visualViewport).
 * Arrêt complet par window.__poseidonDiagWatch.stop() (observateurs et écouteurs retirés). */
(function () {
  if (window.__poseidonDiagWatch) return;
  var MAX = 400, t0 = performance.now();
  var W = window.__poseidonDiagWatch = { events: [], stopped: false };
  function vp() {
    var vv = window.visualViewport, de = document.documentElement;
    return innerWidth + 'x' + innerHeight + ' cw=' + (de ? de.clientWidth : '?') +
      (vv ? ' vv=' + Math.round(vv.width) + 'x' + Math.round(vv.height) + '@' + (+vv.scale.toFixed(3)) : '');
  }
  function tail(u) { u = String(u || ''); if (u.indexOf('data:') === 0) return u.slice(0, 30) + '…'; return u.length > 90 ? '…' + u.slice(-90) : u; }
  function imgInfo(img) {
    var r = img.getBoundingClientRect();
    return 'nat=' + img.naturalWidth + 'x' + img.naturalHeight + ' rect=' + Math.round(r.width) + 'x' + Math.round(r.height) +
      '@' + Math.round(r.left) + ',' + Math.round(r.top) + (img.getAttribute('style') ? ' style="' + img.getAttribute('style').slice(0, 120) + '"' : '') +
      (img.getAttribute('width') ? ' width=' + img.getAttribute('width') : '') + (img.getAttribute('height') ? ' height=' + img.getAttribute('height') : '') +
      ' src=' + tail(img.currentSrc || img.src);
  }
  function add(type, detail) {
    if (W.stopped) return;
    W.events.push({ t: Math.round(performance.now() - t0), type: type, vp: vp(), d: detail || '' });
    if (W.events.length > MAX) W.events.shift();
  }
  W.add = add;
  W.text = function () { return W.events.map(function (e) { return '+' + e.t + 'ms ' + e.type + ' [' + e.vp + '] ' + e.d; }).join('\n'); };
  function big(img) { return img.naturalWidth >= 200 || img.getBoundingClientRect().width >= 150 || /p\d|page|img|chapter|reader|comic|manga/i.test(img.className + ' ' + (img.parentElement ? img.parentElement.id + img.parentElement.className : '')); }

  var listeners = [];
  function on(target, type, fn, opt) { target.addEventListener(type, fn, opt); listeners.push([target, type, fn, opt]); }
  on(window, 'resize', function () { add('resize'); });
  if (window.visualViewport) on(window.visualViewport, 'resize', function () { add('visualViewport.resize'); });
  on(window, 'orientationchange', function () { add('orientationchange'); });
  on(window, 'hashchange', function () { add('hashchange', location.hash); });
  on(window, 'popstate', function () { add('popstate', location.href); });
  on(window, 'pageshow', function (e) { add('pageshow', e.persisted ? 'bfcache' : ''); });
  on(document, 'DOMContentLoaded', function () { add('DOMContentLoaded'); });
  on(window, 'load', function () { add('window.load'); });
  on(document, 'visibilitychange', function () { add('visibilitychange', document.visibilityState); });
  on(document, 'fullscreenchange', function () { add('fullscreenchange', document.fullscreenElement ? 'entrée' : 'sortie'); });
  on(document, 'load', function (e) { var el = e.target; if (el && el.tagName === 'IMG' && big(el)) add('img.load', imgInfo(el)); }, true);
  on(document, 'error', function (e) { var el = e.target; if (el && (el.tagName === 'IMG' || el.tagName === 'SCRIPT' || el.tagName === 'LINK' || el.tagName === 'SOURCE')) add(el.tagName.toLowerCase() + '.error', tail(el.currentSrc || el.src || el.href || el.srcset)); }, true);

  // pushState / replaceState : enveloppes transparentes, retirées à l'arrêt.
  var origPush = history.pushState, origReplace = history.replaceState;
  function wrap(orig, name) { var f = function () { var r = orig.apply(this, arguments); add(name, location.href); return r; }; f.__poseidonDiag = true; return f; }
  history.pushState = wrap(origPush, 'pushState');
  history.replaceState = wrap(origReplace, 'replaceState');

  var mo = new MutationObserver(function (muts) {
    for (var i = 0; i < muts.length; i++) {
      var m = muts[i];
      if (m.type === 'attributes') {
        var el = m.target;
        if (el.tagName === 'IMG') add('img@' + m.attributeName, imgInfo(el));
        else if (el.tagName === 'SOURCE') add('source@' + m.attributeName, tail(el.srcset));
        else if (el === document.body || el === document.documentElement) add((el === document.body ? 'body' : 'html') + '@' + m.attributeName, String(el.getAttribute(m.attributeName) || '').slice(0, 120));
      } else {
        for (var j = 0; j < m.addedNodes.length; j++) {
          var n = m.addedNodes[j];
          if (n.nodeType !== 1) continue;
          var imgs = n.tagName === 'IMG' ? [n] : (n.querySelectorAll ? n.querySelectorAll('img') : []);
          for (var k = 0; k < imgs.length && k < 10; k++) add('img+ajoutée', (imgs[k].parentElement ? imgs[k].parentElement.tagName.toLowerCase() + (imgs[k].parentElement.id ? '#' + imgs[k].parentElement.id : '') + ' > ' : '') + imgInfo(imgs[k]));
          if (n.tagName === 'META' && n.name === 'viewport') add('meta viewport ajoutée', n.content);
        }
      }
    }
  });
  function startObserver() {
    mo.observe(document.documentElement, { childList: true, subtree: true, attributes: true, attributeFilter: ['src', 'srcset', 'style', 'width', 'height', 'class'] });
  }
  if (document.documentElement) startObserver(); else document.addEventListener('readystatechange', startObserver, { once: true });

  W.stop = function () {
    W.stopped = true;
    mo.disconnect();
    listeners.forEach(function (l) { l[0].removeEventListener(l[1], l[2], l[3]); });
    if (history.pushState.__poseidonDiag) history.pushState = origPush;
    if (history.replaceState.__poseidonDiag) history.replaceState = origReplace;
    delete window.__poseidonDiagWatch;
  };
  add('journal démarré', document.readyState + ' ' + location.href);
})();
