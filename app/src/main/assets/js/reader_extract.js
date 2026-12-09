/* Poséidon – extraction of chapter image candidates (read-only, nothing is modified).
 * Returns a JSON string: {images:[...], canvases:n, blobs:n} */
(function () {
  var READER = /(reader|chapter|chapitre|viewer|page|manga|comic|webtoon|scan|episode|content|entry|reading|lecture|image)/i;
  var AD = /(^|[\s_\-])(ad|ads|advert|banner|sponsor|promo|logo|avatar|icon|emoji|thumb|thumbnail|badge|button|footer|header|nav|social|share|comment|gravatar|pixel)([\s_\-]|$)/i;
  var LAZY = ['data-src', 'data-lazy-src', 'data-original', 'data-url', 'data-lazy', 'data-full', 'data-img', 'data-image', 'data-cfsrc', 'data-echo', 'data-pagespeed-lazy-src'];
  function abs(u) { try { return new URL(u.trim(), document.baseURI).href; } catch (e) { return ''; } }
  function bestFromSrcset(s) {
    if (!s) return '';
    var best = '', bw = -1;
    s.split(',').forEach(function (part) {
      var p = part.trim().split(/\s+/);
      if (!p[0]) return;
      var w = p[1] ? parseFloat(p[1]) : 1;
      if (w > bw) { bw = w; best = p[0]; }
    });
    return best;
  }
  function attrsText(el) { return ((el.id || '') + ' ' + (typeof el.className === 'string' ? el.className : '')).trim(); }
  function inReader(el) {
    for (var n = el.parentElement, d = 0; n && d < 8; n = n.parentElement, d++) {
      if (n === document.body) break;
      if (READER.test(attrsText(n))) return true;
    }
    return false;
  }
  function adHint(el, url) {
    var t = attrsText(el) + ' ' + (el.alt || '');
    for (var n = el.parentElement, d = 0; n && d < 3; n = n.parentElement, d++) t += ' ' + attrsText(n);
    return AD.test(t) || /\/(ads?|banners?|logos?|avatars?|icons?|emojis?)\//i.test(url);
  }
  function groupKey(el) {
    var n = el.parentElement, parts = [];
    // skip wrappers that contain a single image (figure, a, div.page)
    while (n && n !== document.body && n.querySelectorAll('img').length < 2) n = n.parentElement;
    for (var d = 0; n && n !== document.body && d < 3; n = n.parentElement, d++) {
      parts.push(n.tagName + '#' + (n.id || '') + '.' + (typeof n.className === 'string' ? n.className.split(/\s+/).slice(0, 2).join('.') : ''));
    }
    return parts.join('<');
  }
  var out = [], blobs = 0;
  var imgs = document.querySelectorAll('img');
  for (var i = 0; i < imgs.length && i < 2000; i++) {
    var el = imgs[i], url = '', lazy = false;
    for (var k = 0; k < LAZY.length; k++) {
      var v = el.getAttribute(LAZY[k]);
      if (v && !/^data:image\/(gif|svg)/i.test(v)) { url = v; lazy = true; break; }
    }
    if (!url) { var ss = el.getAttribute('data-srcset') || el.getAttribute('data-lazy-srcset'); if (ss) { url = bestFromSrcset(ss); lazy = true; } }
    if (!url && el.parentElement && el.parentElement.tagName === 'PICTURE') {
      var srcs = el.parentElement.querySelectorAll('source[srcset],source[data-srcset]');
      if (srcs.length) url = bestFromSrcset(srcs[0].getAttribute('data-srcset') || srcs[0].getAttribute('srcset'));
    }
    if (!url && el.srcset) url = bestFromSrcset(el.getAttribute('srcset'));
    if (!url) url = el.currentSrc || el.src || '';
    if (/^blob:/i.test(url)) { blobs++; continue; }
    if (!/^data:/i.test(url)) url = abs(url);
    if (!url) continue;
    var r = el.getBoundingClientRect();
    var aw = parseInt(el.getAttribute('width') || '0', 10) || 0, ah = parseInt(el.getAttribute('height') || '0', 10) || 0;
    // Lazy image still showing its placeholder: its current size says nothing about the real page.
    var placeholder = lazy && abs(el.currentSrc || el.src || '') !== url;
    out.push({
      url: url,
      nw: placeholder ? aw : (el.naturalWidth || aw),
      nh: placeholder ? ah : (el.naturalHeight || ah),
      rw: placeholder ? 0 : Math.round(r.width), rh: placeholder ? 0 : Math.round(r.height),
      inReader: inReader(el), adHint: adHint(el, url), lazy: lazy,
      group: groupKey(el), alt: (el.alt || '').slice(0, 80)
    });
  }
  return JSON.stringify({ images: out, canvases: document.querySelectorAll('canvas').length, blobs: blobs });
})()
