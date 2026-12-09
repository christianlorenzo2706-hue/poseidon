/* Poséidon – « Version pour ordinateur » : ignore le viewport mobile de la page (comme Chrome)
 * et impose une largeur de mise en page de 1280 px. Inactif avec l'agent utilisateur mobile. */
(function () {
  if (/Android|Mobile/.test(navigator.userAgent) || window.__poseidonDesktop) return;
  window.__poseidonDesktop = true;
  var CONTENT = 'width=1280';
  function fix() {
    var parent = document.head || document.documentElement;
    if (!parent) return;
    var metas = document.querySelectorAll('meta[name=viewport]');
    var m = metas[0];
    if (!m) { m = document.createElement('meta'); m.name = 'viewport'; parent.appendChild(m); }
    for (var i = 1; i < metas.length; i++) metas[i].remove();
    if (m.getAttribute('content') !== CONTENT) m.setAttribute('content', CONTENT);
  }
  fix();
  new MutationObserver(fix).observe(document, { childList: true, subtree: true, attributes: true, attributeFilter: ['content', 'name'] });
})();
