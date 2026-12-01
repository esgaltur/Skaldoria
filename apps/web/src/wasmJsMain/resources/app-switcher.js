(() => {
  'use strict';
  const button = document.getElementById('app-switcher-button');
  const menu = document.getElementById('app-switcher-menu');
  const links = Array.from(menu.querySelectorAll('[role="menuitem"]'));
  function close(restoreFocus = false) {
    menu.hidden = true;
    button.setAttribute('aria-expanded', 'false');
    if (restoreFocus) button.focus();
  }
  button.addEventListener('click', () => {
    const opening = menu.hidden;
    menu.hidden = !opening;
    button.setAttribute('aria-expanded', String(opening));
    if (opening) (links.find(a => a.getAttribute('aria-current') === 'page') || links[0]).focus();
  });
  menu.addEventListener('click', e => { if (e.target.closest('a')) close(); });
  document.addEventListener('pointerdown', e => { if (!menu.contains(e.target) && !button.contains(e.target)) close(); });
  document.addEventListener('keydown', e => {
    if (menu.hidden) return;
    if (e.key === 'Escape') { e.preventDefault(); close(true); return; }
    const index = links.indexOf(document.activeElement);
    const step = {ArrowRight:1,ArrowLeft:-1,ArrowDown:2,ArrowUp:-2}[e.key];
    if (step) { e.preventDefault(); links[(Math.max(index,0)+step+links.length)%links.length].focus(); }
  });
  function refresh() {
    const route = (location.hash.match(/^#\/(studio|writer|canvas|cv)/) || [,'studio'])[1];
    const selected = links.find(a => a.dataset.tool === route);
    document.getElementById('suite-current-app').textContent = selected?.dataset.title || 'Studio';
    links.forEach(a => a.setAttribute('aria-current', a === selected ? 'page' : 'false'));
    close();
  }
  addEventListener('hashchange',refresh);
  refresh();
})();
