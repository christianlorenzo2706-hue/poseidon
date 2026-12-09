/* Poséidon – modules de page : Anti-Overlay, Anti-Clickbait, Anti-Popup (window.open).
 * Injecté au début de chaque document ; reste inactif tant que l'application
 * n'a pas envoyé la configuration du site (modules actifs). */
(function () {
  if (window.__poseidon) return;
  var P = window.__poseidon = { cfg: null, removed: new WeakSet(), observing: false, lastClick: null, lastClickAt: 0 };
  var bridge = window.poseidonBridge;

  function report(kind, n) { try { if (bridge) bridge.postMessage(kind + ':' + (n || 1)); } catch (e) {} }
  function vw() { return window.innerWidth || document.documentElement.clientWidth || 1; }
  function vh() { return window.innerHeight || document.documentElement.clientHeight || 1; }
  function regd(h) { var p = String(h || '').replace(/^www\./, '').split('.'); return p.length > 2 && p[p.length - 2].length <= 3 && p[p.length - 1].length <= 2 ? p.slice(-3).join('.') : p.slice(-2).join('.'); }
  function sameSite(url) {
    try { var u = new URL(url, location.href); if (u.protocol !== 'http:' && u.protocol !== 'https:') return true; return regd(u.hostname) === regd(location.hostname); }
    catch (e) { return true; }
  }
  function coverage(el) {
    var r = el.getBoundingClientRect();
    var w = Math.max(0, Math.min(r.right, vw()) - Math.max(r.left, 0));
    var h = Math.max(0, Math.min(r.bottom, vh()) - Math.max(r.top, 0));
    return (w * h) / (vw() * vh());
  }
  function zIndex(cs) { var v = parseInt(cs.zIndex, 10); return isNaN(v) ? 0 : v; }
  function hasReadingContent(el) {
    if (el.querySelector('input,textarea,select,form')) return true;
    var media = el.querySelectorAll('img,video,canvas'), n = 0;
    for (var i = 0; i < media.length && i < 50; i++) {
      var src = media[i].currentSrc || media[i].src || '';
      if (!src || sameSite(src)) { if (++n >= 2) return true; }
    }
    return false;
  }
  function adSignals(el) {
    if (el.tagName === 'A' && el.href && !sameSite(el.href)) return true;
    if (el.tagName === 'IFRAME' && (!el.src || !sameSite(el.src))) return true;
    var f = el.querySelectorAll('iframe');
    for (var i = 0; i < f.length; i++) if (!f[i].src || !sameSite(f[i].src)) return true;
    var a = el.querySelectorAll('a[href]');
    for (var j = 0; j < a.length && j < 30; j++) if (!sameSite(a[j].href)) return true;
    return false;
  }
  function isInvisible(el, cs) {
    if (parseFloat(cs.opacity) < 0.1) return true;
    var noBg = (cs.backgroundColor === 'rgba(0, 0, 0, 0)' || cs.backgroundColor === 'transparent') && cs.backgroundImage === 'none';
    var noContent = !(el.innerText || '').trim() && !el.querySelector('img,video,canvas,svg,picture');
    return noBg && noContent;
  }
  function removeEl(el, kind) {
    P.removed.add(el);
    try { el.style.setProperty('pointer-events', 'none', 'important'); el.remove(); } catch (e) {}
    report(kind, 1);
  }
  function checkOverlay(el) {
    if (el.offsetWidth < vw() * 0.5 || el.offsetHeight < vh() * 0.4) return false;
    var cs = getComputedStyle(el);
    var z = zIndex(cs);
    if (!(cs.position === 'fixed' || (cs.position === 'absolute' && z >= 1000))) return false;
    if (z < 10 || coverage(el) < 0.5) return false;
    if (hasReadingContent(el) || !adSignals(el)) return false;
    removeEl(el, 'overlay');
    return true;
  }
  function checkClickbait(el) {
    var cs = getComputedStyle(el);
    if (cs.position !== 'fixed' && cs.position !== 'absolute') return false;
    if (coverage(el) < 0.3 || !isInvisible(el, cs)) return false;
    var clickable = (el.tagName === 'A' && el.href && !sameSite(el.href)) || el.hasAttribute('onclick') ||
      (cs.cursor === 'pointer' && adSignals(el)) || (el.tagName === 'IFRAME' && adSignals(el));
    if (!clickable || hasReadingContent(el)) return false;
    removeEl(el, 'clickbait');
    return true;
  }
  function unlockScroll() {
    [document.documentElement, document.body].forEach(function (n) {
      if (n && getComputedStyle(n).overflow === 'hidden') n.style.setProperty('overflow', 'auto', 'important');
    });
  }
  function checkOne(el) {
    if (!el || el.nodeType !== 1 || !el.isConnected || P.removed.has(el) || el === document.body || el === document.documentElement) return 0;
    if (P.cfg.overlay && checkOverlay(el)) return 1;
    if (P.cfg.clickbait) checkClickbait(el);
    return 0;
  }
  function scan(root, shallow) {
    if (!P.cfg || !root || !root.querySelectorAll) return;
    if (!P.cfg.overlay && !P.cfg.clickbait) return;
    var overlays = checkOne(root);
    if (!shallow) {
      var list = root.querySelectorAll('div,a,span,iframe,section,aside,ins');
      for (var i = 0; i < list.length && i < 4000; i++) overlays += checkOne(list[i]);
    }
    if (overlays > 0) unlockScroll();
  }
  var pending = [], timer = null;
  function schedule(node, shallow) {
    if (node && node.nodeType === 1) pending.push([node, shallow]);
    if (timer) return;
    timer = setTimeout(function () {
      timer = null;
      var nodes = pending; pending = [];
      for (var i = 0; i < nodes.length && i < 300; i++) scan(nodes[i][0], nodes[i][1]);
    }, 400);
  }
  function observe() {
    if (P.observing || !document.documentElement) return;
    P.observing = true;
    new MutationObserver(function (muts) {
      for (var i = 0; i < muts.length; i++) {
        var m = muts[i];
        if (m.type === 'attributes') schedule(m.target, true);
        else for (var j = 0; j < m.addedNodes.length; j++) schedule(m.addedNodes[j], false);
      }
    }).observe(document.documentElement, { childList: true, subtree: true, attributes: true, attributeFilter: ['style', 'class'] });
  }

  // Anti-Clickbait : clic intercepté sur un lien invisible vers un autre site
  document.addEventListener('click', function (e) {
    P.lastClick = e.target; P.lastClickAt = Date.now();
    if (!P.cfg || !P.cfg.clickbait) return;
    var a = e.target && e.target.closest && e.target.closest('a[href]');
    if (!a || sameSite(a.href)) return;
    var cs = getComputedStyle(a);
    var hidden = parseFloat(cs.opacity) < 0.1 || cs.visibility === 'hidden' ||
      (coverage(a) > 0.3 && !(a.innerText || '').trim() && !a.querySelector('img,video,canvas,svg,picture'));
    if (hidden) { e.preventDefault(); e.stopImmediatePropagation(); report('clickbait', 1); }
  }, true);

  // Anti-Popup : window.open vers un autre site sans clic sur un lien ou un bouton
  var origOpen = window.open;
  window.open = function (url) {
    if (P.cfg && P.cfg.popup) {
      var t = P.lastClick, recent = Date.now() - P.lastClickAt < 1500;
      var onControl = recent && t && t.closest && t.closest('a,button,input,select,label,[role=button]');
      if (!onControl && url && !sameSite(String(url))) { report('popup', 1); return null; }
    }
    return origOpen.apply(window, arguments);
  };

  P.configure = function (cfg) {
    P.cfg = cfg;
    if (document.body) scan(document.body);
    else document.addEventListener('DOMContentLoaded', function () { scan(document.body); });
    window.addEventListener('load', function () { scan(document.body); });
    observe();
  };
  if (bridge) {
    bridge.onmessage = function (ev) { try { P.configure(JSON.parse(ev.data)); } catch (e) {} };
    try { bridge.postMessage('hello'); } catch (e) {}
  }
})();
