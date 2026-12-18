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
// Run after form-specific validation and leave GET filters and downloads alone.
const pending = new Map();
document.addEventListener('submit', event => {
    const form = event.target;
    if (event.defaultPrevented || form.method !== 'post') return;
    if (pending.has(form)) {
        event.preventDefault();
        return;
    }
    const button = event.submitter || form.querySelector('button[type="submit"]');
    if (!button || button.name) return;
    const label = button.textContent;
    pending.set(form, () => {
        form.removeAttribute('aria-busy');
        button.disabled = false;
        button.textContent = label;
    });
    form.setAttribute('aria-busy', 'true');
    button.disabled = true;
    button.textContent = 'Đang xử lý…';
});
window.addEventListener('pageshow', () => {
    for (const restore of pending.values()) restore();
    pending.clear();
});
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
    const filters = [...document.querySelectorAll('form[action="/notices"]')].find((f) => f.querySelector('select[name="kind"]'));
    const send = document.querySelector('form[action="/notices/send"]');
    if (filters && send) {
        const kind = filters.querySelector('select[name="kind"]');
        const period = filters.querySelector('select[name="period"]');
        const submit = send.querySelector('button[type="submit"]');
        const all = send.querySelector('input[name="all"]');
        const refresh = () => {
            submit.disabled = true;
            if (filters.requestSubmit) filters.requestSubmit(); else filters.submit();
        };
        kind.addEventListener('change', refresh);
        period.addEventListener('change', refresh);
        send.addEventListener('input', () => send.querySelector('.alert')?.remove());
        send.addEventListener('submit', (event) => {
            send.querySelector('.alert')?.remove();
            const picked = [...send.querySelectorAll('input[type="checkbox"][name^="apartment_"]:checked')];
            if (!all?.checked && picked.length === 0) {
                event.preventDefault();
                const note = document.createElement('p');
                note.className = 'notice alert';
                note.setAttribute('role', 'alert');
                note.textContent = 'Chọn ít nhất một căn hộ hoặc gửi đến tất cả.';
                send.prepend(note);
                return;
            }
            const who = all.checked ? 'tất cả căn hộ phù hợp' : picked.length + ' căn hộ đã chọn';
            const mail = send.querySelector('input[name="email"]')?.checked ? ', có mô phỏng email' : '';
            const summary = `Gửi "${kind.options[kind.selectedIndex].text}" cho kỳ ${period.options[period.selectedIndex].text} đến ${who}${mail}?`;
            if (!confirm(summary)) event.preventDefault();
        });
    }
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
