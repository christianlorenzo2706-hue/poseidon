/* Lecteur de test façon « hitomi » : l'image est dimensionnée en JavaScript. */
var R = window.R = { cur: 1, n: 6, log: [], img: null };
function rlog(ev) {
  var vv = window.visualViewport;
  var e = { t: Math.round(performance.now()), ev: ev, iw: innerWidth, ih: innerHeight, cw: document.documentElement.clientWidth,
    vvw: vv ? Math.round(vv.width) : null, vvs: vv ? +vv.scale.toFixed(3) : null, dpr: devicePixelRatio, vis: document.visibilityState };
  if (R.img) { e.nat = R.img.naturalWidth + 'x' + R.img.naturalHeight; e.css = R.img.style.width + 'x' + R.img.style.height; e.src = (R.img.currentSrc || '').split('/').pop(); }
  R.log.push(e); if (R.log.length > 200) R.log.shift();
  var p = document.getElementById('rlog'); if (p) p.textContent = R.log.slice(-8).map(function (x) { return JSON.stringify(x); }).join('\n');
}
function fit(why) {
  var img = R.img; if (!img || !img.naturalWidth) { rlog('fit-skip:' + why); return; }
  var W = window.innerWidth, H = window.innerHeight - 41;
  var s = Math.min(W / img.naturalWidth, H / img.naturalHeight);
  if (document.body.classList.contains('fitH')) s = W / img.naturalWidth;
  img.style.width = Math.round(img.naturalWidth * s) + 'px';
  img.style.height = Math.round(img.naturalHeight * s) + 'px';
  rlog('fit:' + why);
}
function show(n) {
  R.cur = n;
  var box = document.getElementById('readerImages');
  box.innerHTML = '';
  var img = document.createElement('img');
  R.img = img;
  img.alt = 'page ' + n;
  // Miniature d'abord (déjà en cache depuis la galerie), puis l'image haute résolution.
  img.src = 'img/t' + n + '.jpg';
  img.addEventListener('load', function () {
    fit('load ' + img.src.split('/').pop());
    if (/\/t\d+\.jpg$/.test(img.src)) setTimeout(function () { img.src = 'img/p' + n + '.jpg'; rlog('swap-hires'); }, 50);
  });
  box.appendChild(img);
  document.getElementById('sel').value = n;
  rlog('show ' + n);
}
function initReader(first) {
  document.getElementById('prev').onclick = function () { if (R.cur > 1) go(R.cur - 1); };
  document.getElementById('next').onclick = function () { if (R.cur < R.n) go(R.cur + 1); };
  document.getElementById('sel').onchange = function () { go(+this.value); };
  document.getElementById('fs').onclick = function () { var d = document.documentElement; (d.requestFullscreen || d.webkitRequestFullscreen).call(d); };
  window.addEventListener('resize', function () { fit('resize'); });
  if (window.visualViewport) visualViewport.addEventListener('resize', function () { rlog('vv-resize'); });
  document.addEventListener('visibilitychange', function () { rlog('visibility'); });
  show(first);
}
