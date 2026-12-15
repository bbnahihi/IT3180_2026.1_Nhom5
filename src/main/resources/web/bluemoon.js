'use strict';
const root = document.documentElement;
const systemTheme = matchMedia('(prefers-color-scheme: dark)');
let preferred;
try { preferred = localStorage.getItem('bluemoon-theme'); } catch { /* Storage may be disabled. */ }
function updateTheme() {
    const dark = preferred ? preferred === 'dark' : systemTheme.matches;
    root.dataset.theme = dark ? 'dark' : 'light';
    document.querySelector('.theme')?.setAttribute('aria-checked', String(dark));
}
updateTheme();
systemTheme.addEventListener('change', updateTheme);
document.addEventListener('DOMContentLoaded', () => {
    const theme = document.querySelector('.theme');
    if (!theme) return;
    theme.hidden = false;
    updateTheme();
    theme.onclick = () => {
        preferred = root.dataset.theme === 'dark' ? 'light' : 'dark';
        updateTheme();
        try { localStorage.setItem('bluemoon-theme', preferred); } catch { /* Use this page only. */ }
    };
    const toggle = document.querySelector('.nav-toggle');
    if (!toggle) return;
    const compact = matchMedia('(max-width: 760px)');
    const menu = document.getElementById('menu');
    function expand(open) {
        toggle.setAttribute('aria-expanded', String(open));
        menu.hidden = !open;
        root.classList.toggle('collapsed', !open);
    }
    toggle.hidden = false;
    expand(!compact.matches);
    compact.addEventListener('change', () => expand(!compact.matches));
    toggle.onclick = () => expand(menu.hidden);
    if (!compact.matches) menu.querySelector('[aria-current]')?.scrollIntoView({block: 'nearest'});
});
