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
function paginate(scope) {
    for (const list of scope.querySelectorAll('[data-paginate]')) {
        const size = Number(list.dataset.paginate);
        if (!Number.isInteger(size) || size < 1) continue;
        const items = list.querySelectorAll(list.classList.contains('table-wrap') ? ':scope > table > tbody > tr' : 'li');
        if (!items.length || items.length === 1 && items[0].querySelector('td.empty')) continue;
        const pages = Math.ceil(items.length / size);
        const nav = document.createElement('p');
        nav.setAttribute('role', 'navigation');
        nav.className = 'list-pager screen-only';
        nav.setAttribute('aria-label', 'Phân trang ' + list.getAttribute('aria-label'));
        const status = document.createElement('span');
        status.setAttribute('role', 'status');
        const previous = document.createElement('button');
        const next = document.createElement('button');
        previous.type = next.type = 'button';
        previous.textContent = 'Trang trước';
        next.textContent = 'Trang sau';
        let current = 0;
        const beforePrevious = document.createTextNode('');
        const beforeNext = document.createTextNode('');
        nav.append(status, beforePrevious, previous, beforeNext, next);
        list.before(nav);
        function show(index, focus = true) {
            const start = index * size;
            const end = Math.min(start + size, items.length);
            // Keep form controls attached and hide rows only on screen so print includes every page.
            items.forEach((item, i) => item.classList.toggle('page-hidden', i < start || i >= end));
            current = index;
            status.textContent = `Trang ${index + 1}/${pages}, ${items.length} kết quả`;
            previous.hidden = index === 0;
            next.hidden = index === pages - 1;
            beforePrevious.data = previous.hidden ? '' : '. ';
            beforeNext.data = next.hidden ? '' : '. ';
            if (focus) {
                if (previous.hidden || next.hidden) (next.hidden ? previous : next).focus({ preventScroll: true });
                nav.scrollIntoView({ block: 'nearest' });
            }
        }
        previous.onclick = () => show(current - 1);
        next.onclick = () => show(current + 1);
        show(0, false);
    }
}

function liveSearch(input) {
    const form = input.form;
    const panel = form.closest('section');
    if (!panel) return;
    let timer, request;
    const cancel = () => { clearTimeout(timer); request?.abort(); };
    form.addEventListener('submit', cancel);
    form.addEventListener('input', event => {
        cancel();
        if (event.target !== input || event.isComposing) return;
        timer = setTimeout(async () => {
            const url = new URL(form.action);
            url.search = new URLSearchParams(new FormData(form));
            request = new AbortController();
            const { signal } = request;
            try {
                const response = await fetch(url, { signal, redirect: 'error' });
                if (!response.ok) return;
                const doc = new DOMParser().parseFromString(await response.text(), 'text/html');
                const next = doc.querySelector(`form[action="${url.pathname}"] input[type=search][name=q]`)?.form;
                if (!next || signal.aborted || !panel.isConnected || doc.querySelector('[name=csrf]')?.value !== document.querySelector('[name=csrf]')?.value) return;
                const result = next.closest('section');
                const focused = document.activeElement === input;
                const cursor = input.selectionStart;
                next.replaceWith(form);
                panel.replaceChildren(...result.childNodes);
                paginate(panel);
                history.replaceState(null, '', url);
                if (focused) {
                    input.focus({ preventScroll: true });
                    input.setSelectionRange(cursor, cursor);
                }
            } catch { /* Enter still submits the normal server filter. */ }
        }, 300);
    });
}

function setupStatementImport(picker) {
    const form = picker.form;
    const csv = form.elements.csv;
    const status = document.getElementById('bank-csv-status');
    const submit = form.querySelector('button[type=submit]');
    picker.addEventListener('change', async () => {
        const file = picker.files[0];
        if (!file) return;
        submit.disabled = true;
        csv.readOnly = true;
        csv.value = '';
        status.textContent = 'Đang đọc sao kê…';
        try {
            if (file.size > 5 * 1024 * 1024) {
                status.textContent = 'Tệp vượt quá 5 MiB. Hãy chia nhỏ sao kê.';
                return;
            }
            const bytes = await file.arrayBuffer();
            if (file !== picker.files[0]) return;
            csv.value = new TextDecoder('utf-8', {fatal: true}).decode(bytes);
            status.textContent = 'Kiểm tra nội dung trước khi nhập sao kê.';
        } catch {
            if (file === picker.files[0]) status.textContent = 'Không đọc được tệp. Chọn CSV mã hóa UTF-8.';
        } finally {
            if (!picker.files.length || file === picker.files[0]) {
                submit.disabled = false;
                csv.readOnly = false;
                picker.value = '';
            }
        }
    });
    form.addEventListener('submit', async event => {
        event.preventDefault();
        if (submit.disabled) return;
        const body = new Blob([csv.value], { type: 'text/csv' });
        if (body.size > 5 * 1024 * 1024) {
            status.textContent = 'Sao kê vượt quá 5 MiB. Hãy chia nhỏ sao kê.';
            csv.focus();
            return;
        }
        if (!confirm('Chỉ nhập giao dịch tiền vào đã xác nhận. Các dòng đủ điều kiện sẽ được ghi thu tự động. Tiếp tục?')) return;
        submit.disabled = picker.disabled = csv.readOnly = true;
        status.textContent = 'Đang đối chiếu…';
        try {
            const response = await fetch(form.action, { method: 'POST', redirect: 'manual', body,
                headers: { 'X-CSRF-Token': form.elements.csrf.value } });
            if (response.status === 204) { location.assign('/bank'); return; }
            status.textContent = response.status === 422 ? await response.text()
                : 'Chưa nhập được sao kê. Kiểm tra phiên đăng nhập và thử lại.';
        } catch {
            status.textContent = 'Mất kết nối. Kiểm tra giao dịch đã nhập trước khi thử lại.';
        }
        submit.disabled = picker.disabled = csv.readOnly = false;
    });
}

function watchNotices(emergency, payment) {
    const url = '/notices/pending';
    for (const dialog of [emergency, payment]) {
        const form = dialog.querySelector('form');
        const status = dialog.querySelector('[role=status]');
        const button = form.querySelector('button');
        dialog.addEventListener('cancel', event => {
            if (dialog !== payment) return;
            event.preventDefault();
            if (!button.disabled) form.requestSubmit();
        });
        form.addEventListener('submit', async event => {
            event.preventDefault();
            if (button.disabled) return;
            button.disabled = true;
            try {
                const response = await fetch(form.action, { method: 'POST', redirect: 'manual',
                    headers: { Prefer: 'return=minimal' }, body: new URLSearchParams(new FormData(form)) });
                if (response.status !== 204) {
                    status.textContent = 'Chưa thể xác nhận. Kiểm tra phiên đăng nhập và thử lại.';
                    return;
                }
                dialog.close();
                if (location.pathname === '/notices') {
                    location.reload();
                    return;
                }
                if (dialog === emergency) document.querySelector('.overview [role=alert]')?.remove();
            } catch {
                status.textContent = 'Mất kết nối. Hãy thử xác nhận lại.';
            } finally { button.disabled = false; }
        });
    }
    const available = () => !document.hidden && !document.querySelector('dialog[open], dialog button:disabled');
    const poll = async () => {
        if (available()) {
            try {
                const response = await fetch(url, {cache: 'no-store', redirect: 'manual'});
                if (response.type === 'opaqueredirect' || response.status === 403) return;
                if (response.ok) {
                    const [key, ...content] = (await response.text()).split('\n');
                    const match = /^(PT-)?(\d+)$/.exec(key);
                    const dialog = match?.[1] ? payment : emergency;
                    if (match && dialog && available()) {
                        const fields = dialog.querySelector('form').elements;
                        if (dialog === payment) {
                            fields.paymentId.value = match[2];
                            dialog.querySelector('a').href = `/payments/receipt?paymentId=${match[2]}&format=pdf`;
                        } else fields.noticeId.value = match[2];
                        dialog.querySelector('[role=status]').textContent = '';
                        dialog.querySelector('p').textContent = content.join('\n');
                        dialog.showModal();
                    }
                }
            } catch { /* Retry after a temporary network failure. */ }
        }
        setTimeout(poll, 5000);
    };
    poll();
}

document.addEventListener('DOMContentLoaded', () => {
    paginate(document);
    if (['/dashboard', '/charges', '/collection', '/billing', '/debts', '/bank'].includes(location.pathname)) {
        document.querySelectorAll('input[type=search][name=q]').forEach(liveSearch);
    }
    for (const role of document.querySelectorAll('form:is([action="/accounts/create"],[action="/accounts/role"]) select[name=role]')) {
        const apartment = role.form.elements.apartment;
        const update = () => {
            apartment.required = role.value === 'RESIDENT';
            apartment.disabled = apartment.closest('label').hidden = !apartment.required;
        };
        role.addEventListener('change', update);
        update();
    }
    for (const form of document.querySelectorAll('.guest form, form[action="/profile/password"]')) {
        const fields = [...form.querySelectorAll('input:not([type=hidden])')];
        fields.slice(0, -1).forEach((input, index) => input.addEventListener('keydown', event => {
            if (event.key === 'Enter' && !event.isComposing) {
                event.preventDefault();
                fields[index + 1].focus();
            }
        }));
        const hint = form.querySelector('.password-hint');
        if (hint) {
            const password = form.elements.password;
            const update = () => {
                const length = password.value.length;
                const tooLong = new TextEncoder().encode(password.value).length > 72;
                hint.textContent = tooLong ? 'Mật khẩu quá dài' : length < 8 ? 'Tối thiểu 8 ký tự' : 'Đủ độ dài';
                hint.dataset.level = tooLong ? 'error' : String(Math.min(4, Math.floor(length / 2)));
                password.setCustomValidity(tooLong ? hint.textContent : '');
            };
            password.addEventListener('input', update);
            update();
        }
    }
    for (const period of document.querySelectorAll('.overview > form select[name=periodId], .charge-filter select[name=periodId]')) {
        period.onchange = () => period.form.requestSubmit();
    }
    for (const toggle of document.querySelectorAll('.password-toggle')) {
        const input = toggle.parentElement.querySelector('input');
        toggle.hidden = false;
        toggle.onclick = () => {
            const show = input.type === 'password';
            input.type = show ? 'text' : 'password';
            toggle.setAttribute('aria-pressed', String(show));
            toggle.textContent = show ? 'Ẩn mật khẩu' : 'Hiện mật khẩu';
            toggle.setAttribute('aria-label', toggle.textContent);
        };
    }
    if (location.hash === '#print' && document.querySelector('.invoice')) {
        window.addEventListener('load', () => window.print(), { once: true });
    }
    const payment = document.querySelector('form[action="/payments/record"]');
    if (payment) {
        const { amount, expectedBalance, credit } = payment.elements;
        credit.closest('label').hidden = true;
        payment.addEventListener('submit', event => {
            if (pending.has(payment)) return;
            amount.value = amount.value.trim().replace(',', '.');
            const extra = Number(amount.value) - Number(expectedBalance.value);
            credit.checked = false;
            if (extra > 0) {
                credit.checked = confirm(`Số tiền nhận vượt dư nợ. Lưu ${extra.toLocaleString('vi-VN')} đ làm số dư nộp trước cho kỳ sau?`);
                if (!credit.checked) event.preventDefault();
            }
        });
    }
    const issue = document.querySelector('form[action="/billing/preview"]');
    if (issue && typeof HTMLDialogElement !== 'undefined') {
        const details = issue.closest('details');
        const dialog = document.createElement('dialog');
        const title = document.createElement('h2');
        const open = document.createElement('button');
        const cancel = document.createElement('button');
        title.textContent = open.textContent = details.querySelector('summary').textContent;
        title.id = 'issue-title';
        dialog.setAttribute('aria-labelledby', title.id);
        open.className = 'primary';
        open.onclick = () => dialog.showModal();
        cancel.type = 'button';
        cancel.textContent = 'Hủy';
        cancel.onclick = () => dialog.close();
        issue.append(cancel);
        dialog.append(title, issue);
        details.replaceWith(open, dialog);
    }
    issue?.elements.period.addEventListener('change', event => {
        const month = event.target.value;
        if (!month) return;
        const next = new Date(month + '-01T00:00:00Z');
        next.setUTCMonth(next.getUTCMonth() + 1, 15);
        const fields = event.target.form.elements;
        fields.issueDate.value = month + '-01';
        fields.dueDate.value = next.toISOString().slice(0, 10);
    });
    const bank = document.getElementById('bank-csv-file');
    if (bank) setupStatementImport(bank);
    const paymentAlert = document.getElementById('payment-alert');
    if (paymentAlert) watchNotices(document.getElementById('emergency'), paymentAlert);
    document.querySelector('[name=includeDeparted]')?.addEventListener('change', event => {
        const status = event.target.form?.elements.status;
        if (event.target.checked && status) status.value = '';
    });
    const account = document.querySelector('.user-menu');
    if (account) {
        document.addEventListener('click', event => { if (!account.contains(event.target)) account.open = false; });
        account.addEventListener('keydown', event => {
            if (event.key === 'Escape') { account.open = false; account.querySelector('summary').focus(); }
        });
    }
    for (const form of document.querySelectorAll('form[action="/notices/emergency"], form[action="/transfers/confirm"]:has([name=from][value=bank])')) {
        form.addEventListener('submit', event => {
            const question = form.action.endsWith('/emergency') ? 'Gửi cảnh báo khẩn đến tất cả cư dân đang hoạt động?' : 'Xác nhận giao dịch này khớp với sao kê ngân hàng?';
            if (!confirm(question)) event.preventDefault();
        });
    }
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
    let collapsed = false;
    try { collapsed = localStorage.getItem('bluemoon-sidebar') === 'compact'; } catch { /* Per-page fallback. */ }
    function expand(open) {
        toggle.setAttribute('aria-expanded', String(open));
        toggle.setAttribute('aria-label', open ? 'Thu gọn menu' : 'Mở rộng menu');
        menu.hidden = compact.matches && !open;
        root.classList.toggle('collapsed', !compact.matches && !open);
    }
    toggle.hidden = false;
    expand(!compact.matches && !collapsed);
    compact.addEventListener('change', () => expand(!compact.matches && !collapsed));
    toggle.onclick = () => {
        const open = toggle.getAttribute('aria-expanded') !== 'true';
        expand(open);
        if (compact.matches) return;
        collapsed = !open;
        try { localStorage.setItem('bluemoon-sidebar', open ? 'wide' : 'compact'); } catch { /* Per-page fallback. */ }
    };
    if (!compact.matches) menu.querySelector('[aria-current]')?.scrollIntoView({block: 'nearest'});
});
