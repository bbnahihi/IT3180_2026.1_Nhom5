const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');

const origin = 'https://localhost:18443';
const root = path.resolve(__dirname, '../../..');
const output = path.join(root, 'target', 'web-review');
const httpCredentials = { username: 'preview', password: process.env.WEB_ACCESS_KEY, origin };
// Exercise the demo accounts the README actually gives users, without duplicating their passwords.
const accounts = [...fs.readFileSync(path.join(root, 'README.md'), 'utf8')
    .matchAll(/\| `([^`]+@[^`]+)` \| `\d+` \| `([^`]+)` \|/g)];
assert.equal(accounts.length, 3);
assert.equal(process.env.WEB_ORIGIN, origin);

async function checkPagination(browser) {
    const page = await browser.newPage({ viewport: { width: 360, height: 700 } });
    try {
        const asset = ext => fs.readFileSync(path.join(root, `src/main/resources/web/bluemoon.${ext}`), 'utf8');
        const rows = Array.from({ length: 51 }, (_, i) => `<tr><td><input type="checkbox" form="receipts" name="receipt_${i + 1}"></td></tr>`);
        const floor = n => `<div><h3>Tầng ${n}</h3><ul class="floor">${'<li>Căn hộ</li>'.repeat(14)}</ul></div>`;
        await page.setContent(`<!doctype html><style>${asset('css')}</style><script>${asset('js')}</script>
            <form id="receipts"></form>
            <div data-paginate="25" class="table-wrap" aria-label="Phiếu thu" tabindex="0"><table class="stack"><tbody>${rows.join('')}</tbody></table></div>
            <div data-paginate="25" class="floor-plan" aria-label="Sơ đồ">${floor(1)}${floor(2)}</div>
            <div class="table-wrap"><table><tbody>${'<tr><td>Đã phân trang</td></tr>'.repeat(25)}</tbody></table></div>
            <ul data-paginate="25">${'<li>Đủ một trang</li>'.repeat(25)}</ul>`);
        const pager = page.getByRole('navigation', { name: 'Phân trang Phiếu thu' });
        const visible = page.locator('table.stack tr:visible');
        assert.equal(await page.locator('.list-pager').count(), 3);
        assert.equal(await page.locator('.list-pager').last().innerText(), 'Trang 1/1, 25 kết quả');
        assert.equal(await visible.count(), 25);
        assert.ok(await pager.getByText('Trang trước').isHidden());
        await page.locator('[name=receipt_1]').check();
        await pager.getByText('Trang sau').click();
        assert.equal(await pager.getByRole('status').innerText(), 'Trang 2/3, 51 kết quả');
        await pager.getByText('Trang sau').click();
        assert.equal(await visible.count(), 1);
        assert.ok(await pager.getByText('Trang sau').isHidden());
        await page.locator('[name=receipt_51]').check();
        assert.deepEqual(await page.locator('#receipts').evaluate(form => [...new FormData(form).keys()]), ['receipt_1', 'receipt_51']);
        await pager.getByText('Trang trước').click();
        await page.getByRole('navigation', { name: 'Phân trang Sơ đồ' }).getByText('Trang sau').click();
        assert.equal(await page.locator('.floor li:visible').count(), 3);
        assert.equal(await page.locator('h3:visible').innerText(), 'Tầng 2');
        assert.equal(await visible.count(), 25);
        assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
        await page.emulateMedia({ media: 'print' });
        assert.equal(await visible.count(), 51);
        assert.equal(await page.locator('.floor li:visible').count(), 28);
        assert.equal(await page.locator('.list-pager:visible').count(), 0);
    } finally { await page.close(); }
}

async function checkAlertDuringDraft(browser, page, channel) {
    await page.goto(origin + '/requests?new=1#request-editor');
    const draft = page.locator('#request-editor input[name=subject]');
    await draft.fill('Yêu cầu đang soạn');
    const admin = await browser.newContext({ httpCredentials, ignoreHTTPSErrors: true });
    try {
        const sender = await admin.newPage();
        await sender.goto(origin + '/login');
        await sender.fill('[name=identifier]', accounts[0][1]);
        await sender.fill('[name=password]', accounts[0][2]);
        await sender.click('button[type=submit]');
        await sender.waitForURL(origin + '/dashboard');
        await sender.goto(origin + '/notices?tab=emergency');
        const form = sender.locator('form[action="/notices/emergency"]');
        await form.locator('xpath=ancestor::details/summary').click();
        await form.locator('[name=message]').fill('Diễn tập <QA>');
        sender.once('dialog', dialog => dialog.accept());
        await form.locator('button[type=submit]').click();
        const alert = page.locator('#emergency');
        await alert.waitFor({ state: 'visible', timeout: 15000 });
        assert.match(await alert.innerText(), /Diễn tập <QA>/);
        await page.screenshot({ path: path.join(output, `${channel}-emergency.png`) });
        await alert.getByRole('button', { name: 'Xác nhận đã đọc' }).click();
        await alert.waitFor({ state: 'hidden' });
        assert.equal(new URL(page.url()).pathname, '/requests');
        assert.equal(await draft.inputValue(), 'Yêu cầu đang soạn');
        assert.equal(await (await page.request.get(origin + '/notices/pending')).text(), '');
        await page.goto(origin + '/notices');
        await form.locator('xpath=ancestor::details/summary').click();
        await form.locator('[name=message]').fill('Diễn tập tại hộp thư');
        sender.once('dialog', dialog => dialog.accept());
        await form.locator('button[type=submit]').click();
        await alert.waitFor({ state: 'visible', timeout: 15000 });
        assert.match(await alert.innerText(), /Diễn tập tại hộp thư/);
        await alert.getByRole('button', { name: 'Xác nhận đã đọc' }).click();
        await page.getByRole('row').filter({ hasText: 'Diễn tập tại hộp thư' }).getByText('Đã đọc').first().waitFor();
        await alert.waitFor({ state: 'hidden' });
        assert.equal(await (await page.request.get(origin + '/notices/pending')).text(), '');
    } finally { await admin.close(); }
}

async function checkPaymentPopup(browser, channel) {
    const contexts = [];
    try {
        const [resident, staff] = await Promise.all([2, 1].map(async i => {
            const ctx = await browser.newContext({ httpCredentials, ignoreHTTPSErrors: true });
            contexts.push(ctx);
            const page = await ctx.newPage();
            page.setDefaultTimeout(12000);
            await page.goto(origin + '/login');
            await page.fill('[name=identifier]', accounts[i][1]);
            await page.fill('[name=password]', accounts[i][2]);
            await page.click('button[type=submit]');
            await page.waitForURL(origin + '/dashboard');
            return page;
        }));
        await resident.goto(origin + '/requests?new=1#request-editor');
        const draft = resident.locator('#request-editor input[name=subject]');
        await draft.fill('Đang soạn khi nhận tiền');
        assert.equal(await (await resident.request.get(origin + '/notices/pending')).text(), '');
        await staff.goto(origin + '/collection?q=A101');
        await staff.getByRole('button', {name: /^Thao tác cho căn A101/}).first().click();
        await staff.getByRole('link', {name: 'Ghi nhận thanh toán'}).click();
        const payment = staff.locator('form[action="/payments/record"]');
        await payment.locator('[name=amount]').fill('1000');
        await payment.locator('[name=reference]').fill('QA-POPUP-' + channel);
        await payment.getByRole('button', {name:'Lưu phiếu thu'}).click();
        const popup = resident.getByRole('dialog', {name:'Đã nhận tiền'});
        await popup.waitFor();
        assert.match(await popup.innerText(), /1\.000 đ/);
        const id = (await popup.innerText()).match(/PT-(\d+)/)[1];
        const link = popup.getByRole('link', {name:'Tải biên lai PDF'});
        assert.equal(await link.getAttribute('href'), `/payments/receipt?paymentId=${id}&format=pdf`);
        const [download] = await Promise.all([resident.waitForEvent('download'), link.click()]);
        assert.equal(download.suggestedFilename(), `bien-lai-PT-${id}.pdf`);
        assert.equal(fs.readFileSync(await download.path()).subarray(0, 4).toString(), '%PDF');
        await popup.getByRole('button', {name:'Đã xem'}).click();
        await popup.waitFor({state:'hidden'});
        assert.equal(await draft.inputValue(), 'Đang soạn khi nhận tiền');
        assert.equal(await (await resident.request.get(origin + '/notices/pending')).text(), '');
        await resident.goto(origin + '/notices');
        assert.ok((await resident.locator('main').innerText()).includes(`Đã nhận tiền · PT-${id}`));
        console.log(channel, 'payment popup, PDF, draft and acknowledgement passed');
    } finally { await Promise.all(contexts.map(ctx => ctx.close())); }
}

async function check(browser, channel, i) {
    const [, identifier, password] = accounts[i];
    const role = ['admin', 'accountant', 'resident'][i];
    const context = await browser.newContext({ httpCredentials, ignoreHTTPSErrors: true,
        colorScheme: channel === 'chrome' ? 'light' : 'dark', viewport: { width: 1080, height: 700 } });
    const page = await context.newPage();
    page.setDefaultTimeout(10000);
    const errors = [];
    page.on('console', m => { if (m.type() === 'error' && !m.text().includes('401')) errors.push(m.type()); });
    assert.equal((await context.request.get(origin + '/healthz')).status(), 200, 'authenticated proxy readiness');
    assert.equal((await page.goto(origin + '/login')).status(), 200);
    await page.locator('[name=identifier]').evaluate(input => input.matches(':focus') || input.focus());
    await page.keyboard.press('Tab');
    assert.equal(await page.evaluate(() => document.activeElement.name), 'password');
    await page.keyboard.press('Shift+Tab');
    assert.equal(await page.evaluate(() => document.activeElement.name), 'identifier');
    assert.equal(await page.evaluate(() => getComputedStyle(document.activeElement).outlineWidth), '2px');
    await page.evaluate(() => document.fonts.ready);
    assert.ok(await page.locator('.brand img').evaluateAll(images => images.some(i => i.naturalWidth > 0)), 'BlueMoon logo loaded');
    assert.ok(await page.evaluate(() => [...document.fonts].some(f => f.family.includes('Be Vietnam Pro') && f.status === 'loaded')));
    if (i === 0) {
        await page.screenshot({ path: path.join(output, `${channel}-login.png`) });
        const toggle = page.locator('.password-toggle').first();
        await toggle.click();
        assert.equal(await page.locator('[name=password]').getAttribute('type'), 'text');
        await toggle.click();
        assert.equal(await page.locator('[name=password]').getAttribute('type'), 'password');
        await page.locator('a[href="/forgot"]').click();
        await page.locator('form[action="/forgot/request"]').waitFor();
        await page.screenshot({ path: path.join(output, `${channel}-forgot.png`) });
        await page.locator('[name=nationalId]').press('Enter');
        assert.equal(await page.evaluate(() => document.activeElement.name), 'phone');
        await page.getByRole('link', { name: 'Quay lại đăng nhập' }).click();
        await page.waitForURL(origin + '/login');
    }
    await page.fill('[name=identifier]', identifier);
    await page.keyboard.press('Enter');
    assert.equal(await page.evaluate(() => document.activeElement.name), 'password');
    await page.fill('[name=password]', password);
    const [login] = await Promise.all([page.waitForResponse(r => r.request().method() === 'POST'),
        page.click('button[type=submit]')]);
    assert.equal(login.request().headers().origin, origin);
    assert.equal(login.status(), 303);
    await page.waitForURL(origin + '/dashboard');
    assert.ok((await context.cookies()).some(c => c.name === 'BlueMoonWeb' && c.secure && c.httpOnly && c.sameSite === 'Strict'));
    const routes = await page.locator('#menu a').evaluateAll(links => links.map(a => a.pathname));
    assert.equal(routes.length, [20, 20, 11][i]);
    assert.equal(routes.includes('/charges'), role !== 'resident');
    assert.equal(routes.includes('/collection'), role !== 'admin');
    await page.locator('.nav-toggle').click();
    await page.reload();
    assert.equal(await page.locator('.nav-toggle').getAttribute('aria-expanded'), 'false');
    assert.ok(await page.locator('#menu a[href="/dashboard"]').isVisible());
    await page.locator('.nav-toggle').click();
    assert.equal(await page.locator('nav h2').first().innerText().then(t => t.toLowerCase()), role === 'resident' ? 'căn hộ của tôi' : 'tổng quan');
    const feed = page.locator('.overview a[href^="/payments/receipt?"]');
    if (role === 'accountant') {
        assert.equal(await page.getByText('Thu hôm nay', { exact: true }).count(), 1);
        assert.equal(await page.getByText('Giao dịch hôm nay', { exact: true }).count(), 1);
        assert.equal(await page.getByRole('link', { name: 'Ghi nhận thanh toán' }).count(), 1);
    } else {
        assert.equal(await feed.count(), role === 'resident' ? 2 : 4);
        assert.equal(await page.getByRole('link', { name: 'Ghi nhận thanh toán' }).count(), 0);
    }
    const scope = page.locator('.overview');
    if (role === 'resident') {
        assert.match(await scope.locator('.balance').innerText(), /^380\.000\s₫$/);
        assert.equal(await scope.locator('a[href^="/transfers"]').count(), 1);
        assert.equal(await scope.getByText('10.905.500 ₫', { exact: true }).count(), 0);
        assert.equal(await scope.locator('a[href^="/debts?"]').count(), 0);
    } else {
        assert.equal(await scope.locator('progress').getAttribute('title'), '41,4%');
        assert.equal(await scope.locator('tbody tr').count(), 4);
    }
    const period = await scope.locator('select[name=periodId]').inputValue();
    if (role === 'resident') {
        assert.equal(await scope.locator('a[href*="request-editor"]').count(), 1);
        assert.equal((await context.request.get(origin + '/notices/pending')).status(), 200);
        assert.match(await scope.locator('tbody').innerText(), /48 m² × 10\.000/);
        assert.match(await scope.innerText(), /Tổng cộng\s+816\.000/);
        await checkAlertDuringDraft(browser, page, channel);
        await page.goto(origin + '/dashboard');
    } else {
        const search = scope.getByRole('searchbox');
        await search.fill('A101');
        await page.waitForURL(url => url.searchParams.get('q') === 'A101');
        assert.ok(await search.evaluate(input => input === document.activeElement));
        assert.equal(await scope.locator('tbody tr').count(), 1);
        assert.ok((await scope.locator('tbody').innerText()).includes('A101'));
        if (role === 'admin') assert.ok(await scope.locator('a[href^="/billing/print?"]').isVisible());
        else assert.match((await context.request.get(origin + '/dashboard/today')).headers()['content-disposition'], /phieu-thu-.*\.csv/);
    }
    await scope.locator('form[action="/dashboard"] button').first().click();
    await page.waitForURL(url => url.searchParams.get('periodId') === period);
    if (role === 'accountant') {
        await page.getByRole('link', { name: 'Ghi nhận thanh toán' }).click();
        await page.waitForURL(url => url.pathname === '/collection' && url.searchParams.get('periodId') === period);
        await page.getByRole('button', {name: /^Thao tác cho căn/}).first().click();
        await page.getByRole('link', {name: 'Ghi nhận thanh toán'}).click();
        const payment = page.locator('form[action="/payments/record"]');
        const balance = Number(await payment.locator('[name=expectedBalance]').inputValue());
        await payment.locator('[name=amount]').fill(String(balance + 12345));
        const prompt = page.waitForEvent('dialog').then(async dialog => {
            const message = dialog.message();
            await dialog.dismiss();
            return message;
        });
        await payment.getByRole('button', {name: 'Lưu phiếu thu'}).click();
        assert.match(await prompt, /12\.345 đ/);
        assert.equal(await payment.locator('[name=amount]').inputValue(), String(balance + 12345));
        assert.equal(await payment.locator('[name=credit]').isChecked(), false);
    } else {
        await feed.first().click();
        await page.waitForURL(url => url.pathname === '/payments/receipt');
        assert.equal(await page.locator('nav a[aria-current]').getAttribute('href'), '/payments');
    }
    await page.goto(origin + '/dashboard');
    const scheme = () => page.evaluate(() => getComputedStyle(document.documentElement).colorScheme);
    const initial = channel === 'chrome' ? 'light' : 'dark';
    assert.equal(await scheme(), initial);
    await page.locator('.theme').click();
    await page.reload();
    assert.equal(await scheme(), initial === 'light' ? 'dark' : 'light');
    await page.locator('.theme').click();
    await page.setViewportSize({ width: 390, height: 800 });
    await page.screenshot({ path: path.join(output, `${channel}-${role}-narrow.png`) });
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
    await page.locator('.nav-toggle').click();
    await page.locator('nav a[href="/profile"]').click();
    await page.waitForURL(origin + '/profile');
    const next = page.locator('[name=password]');
    const hint = page.locator('.password-hint');
    await next.fill('a'.repeat(8));
    assert.match(await hint.innerText(), /Đủ độ dài/);
    await next.fill('ề'.repeat(25));
    assert.match(await hint.innerText(), /Mật khẩu quá dài/);
    await next.fill('');
    await page.setViewportSize({ width: 1080, height: 700 });
    assert.equal(routes.includes('/community'), role !== 'accountant');
    assert.equal(routes.includes('/cards'), role === 'admin');
    assert.equal(routes.includes('/late-fees'), role !== 'resident');
    for (const route of routes) {
        const response = await page.goto(origin + route);
        assert.equal(response.status(), 200, route);
        assert.equal(new URL(page.url()).pathname, route);
        assert.equal(await page.locator('#menu [aria-current=page]').count(), 1, route);
        const tabs = page.locator('.group-tabs');
        if (await tabs.count()) {
            assert.equal(await tabs.getAttribute('aria-label'), await page.locator('h1').innerText());
            for (const url of await tabs.locator('a').evaluateAll(a => a.map(link => link.pathname))) {
                if (!routes.includes(url)) routes.push(url);
            }
        }
        if (route === '/accounts') {
            const create = page.locator('form[action="/accounts/create"]');
            await create.locator('xpath=ancestor::details/summary').click();
            const rolePicker = create.locator('select[name=role]');
            const unit = create.locator('select[name=apartment]');
            await rolePicker.selectOption('RESIDENT');
            assert.ok(await unit.isVisible() && await unit.evaluate(element => element.required));
            await rolePicker.selectOption('ACCOUNTANT');
            assert.ok(await unit.isHidden() && await unit.isDisabled());
        }
        if (role === 'admin' && ['/cards', '/facilities'].includes(route)) {
            assert.equal(await page.locator('.tabs a[aria-current=page]').getAttribute('href'), route);
            assert.equal(await page.locator('h1').innerText(), 'Thẻ & nhà thầu');
        }
        if (route === '/late-fees') {
            assert.ok(await page.locator('.late-fees th').first().isVisible());
            assert.equal(await page.locator('.late-fees button:disabled').count(), role === 'accountant' ? 2 : 0);
            await page.locator('.tabs a[href="/late-fees?tab=history"]').click();
            await page.locator('.tabs a[aria-current=page][href="/late-fees?tab=history"]').waitFor();
            await page.locator('.tabs a[href="/late-fees"]').click();
        }
        if (route === '/charges' || route === '/collection') {
            if (role !== 'resident') {
                const rows = await page.locator('tbody tr').count();
                assert.ok(rows > 6 && rows <= 25);
                assert.ok((await page.locator('.list-pager').innerText()).startsWith('Trang 1/1,'));
            }
            await page.evaluate(() => document.fonts.ready);
            assert.ok(await page.locator('.table-wrap:has(th .sort)').evaluate(w => w.scrollWidth <= w.clientWidth + 1), route);
            await page.getByRole('button', {name: /^Thao tác cho căn/}).first().click();
            const menu = page.locator('.row-actions:popover-open');
            assert.ok(await menu.getByText('Xem bảng kê').isVisible());
            assert.equal(await menu.getByText('In thông báo').count(), route === '/charges' ? 1 : 0);
            if (role === 'resident') assert.ok(await menu.locator('a[href^="/transfers?chargeId="]').isVisible());
            if (route === '/charges') {
                await page.addInitScript(() => { window.print = () => { window.printRequested = true; }; });
                await menu.getByText('In thông báo').click();
                await page.waitForFunction(() => window.printRequested);
                assert.equal(await page.locator('.invoice').count(), 1);
                await page.goto(origin + route);
                const period = page.locator('.charge-filter select');
                const [id] = await period.selectOption({ index: 1 });
                await page.waitForURL(url => url.searchParams.get('periodId') === id);
                assert.ok(await page.locator(`a[href="/billing/print?periodId=${id}"]`).isVisible());
            } else {
                await page.keyboard.press('Escape');
                await menu.waitFor({state: 'hidden'});
            }
            const sort = page.locator('th a.sort', { hasText: 'Căn hộ' });
            await sort.click();
            await page.locator('th[aria-sort=ascending]').waitFor();
            await sort.click();
            await page.locator('th[aria-sort=descending]').waitFor();
            const codes = await page.locator('tbody tr td:first-child strong').allTextContents();
            assert.ok(codes.length > 0);
            assert.deepEqual(codes, [...codes].sort().reverse());
            await page.goto(origin + route);
        }
        if (route === '/bank') {
            const csv = 'reference,date,amount,payer,description\r\nDEMO,2026-11-03,12000,Hộ thử,BM1';
            const picker = page.locator('#bank-csv-file');
            await picker.setInputFiles({ name: 'demo.csv', mimeType: 'text/csv', buffer: Buffer.from('\uFEFF' + csv) });
            await page.waitForFunction(() => document.querySelector('textarea[name=csv]').value.includes('Hộ thử'));
            assert.equal(await page.locator('textarea[name=csv]').inputValue(), csv.replace('\r\n', '\n'));
            await picker.setInputFiles({ name: 'bad.csv', mimeType: 'text/csv', buffer: Buffer.from([255]) });
            await page.waitForFunction(() => document.querySelector('#bank-csv-status').textContent.includes('UTF-8'));
            assert.equal(await page.locator('textarea[name=csv]').inputValue(), '');
            await picker.setInputFiles({ name: 'oversized.csv', mimeType: 'text/csv', buffer: Buffer.alloc(5 * 1024 * 1024 + 1) });
            assert.match(await page.locator('#bank-csv-status').innerText(), /5 MiB/);
            const largeCsv = `reference,date,amount,payer,description\nQA-${channel},2026-11-03,`
                + ' '.repeat(1024 * 1024) + '12000,Hộ thử,Đợi đối chiếu';
            await picker.setInputFiles({ name: 'large.csv', mimeType: 'text/csv', buffer: Buffer.from(largeCsv) });
            await page.waitForFunction(() => document.querySelector('textarea[name=csv]').value.length > 1024 * 1024);
            page.once('dialog', dialog => dialog.accept());
            await page.locator('form[action="/bank/import"] button[type=submit]').click();
            await page.getByText('Đã nhập 1 giao dịch mới.').waitFor();
            assert.ok((await page.locator('tbody').innerText()).includes(`QA-${channel}`));
        }
        assert.equal(await page.locator('table:not([aria-label]),[aria-label="Bảng dữ liệu"]').count(), 0, route);
        assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), route);
        if (route === '/apartments') {
            await page.getByText('Sơ đồ theo tầng', { exact: true }).click();
            const units = page.locator('ul.floor li');
            assert.equal(await units.count(), await page.locator('table tbody tr').count());
            assert.equal(await units.locator('a').count(), role === 'admin' ? await units.count() : 0);
            if (role === 'resident') assert.equal(await units.count(), 1);
            assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
            await page.screenshot({ path: path.join(output, `${channel}-${role}-floors.png`) });
        }
        if (route === '/billing' && role !== 'resident') {
            await page.evaluate(() => document.fonts.ready);
            assert.ok(await page.locator('.table-wrap:has(table[aria-label="Các kỳ đã phát hành"])')
                .evaluate(w => w.scrollWidth <= w.clientWidth + 1), route);
            const ledger = await page.locator('a[href^="/billing?periodId="]').first().getAttribute('href');
            if (role === 'accountant') {
                await page.getByText('Phát hành kỳ thu', { exact: true }).first().click();
                const draft = page.locator('form[action="/billing/preview"]');
                await draft.locator('[name=period]').fill('2027-01');
                await draft.locator('[name=period]').fill('2026-12');
                assert.equal(await draft.locator('[name=issueDate]').inputValue(), '2026-12-01');
                assert.equal(await draft.locator('[name=dueDate]').inputValue(), '2027-01-15');
                await draft.locator('[name=issueDate]').fill('2026-12-01');
                await draft.locator('[name=dueDate]').fill('2026-12-31');
                assert.ok(await page.getByRole('dialog', {name: 'Phát hành kỳ thu'}).isVisible());
                await draft.getByRole('button', {name: 'Xem trước'}).click();
                await page.waitForURL(url => url.pathname === '/billing/preview');
                const body = await page.locator('body').innerText();
                assert.match(body, /Sẽ tạo 44 khoản/);
                assert.match(body, /Tổng phải thu trước bù trừ 16\.044\.758/); // Includes 2,258 for B809 on Dec 31.
                const submission = await page.locator('form[action="/billing/issue"]').evaluate(form => {
                    const button = form.querySelector('button');
                    let accepted = 0;
                    window.addEventListener('submit', event => { if (!event.defaultPrevented) accepted++; });
                    button.click();
                    form.requestSubmit();
                    return [accepted, button.disabled, form.getAttribute('aria-busy')];
                });
                assert.deepEqual(submission, [1, true, 'true']);
                await page.waitForURL(url => url.pathname === '/billing' && url.searchParams.has('periodId'));
                const issued = new URL(page.url()).searchParams.get('periodId');
                assert.match(issued, /^\d+$/);
                const issuedLink = page.locator(`a[href="/billing?periodId=${issued}"]`);
                assert.equal(await issuedLink.textContent(), 'Xem sổ 12/2026');
                const statements = await page.context().newPage();
                await statements.goto(`${origin}/billing/print?periodId=${issued}`);
                const b809 = await statements.locator('.invoice').filter({ hasText: 'Căn hộ B809' }).innerText();
                assert.ok(b809.includes('1 ngày gửi xe máy × 70.000 / 31 ngày = 2.258 VND'));
                assert.ok(b809.includes('31 ngày gửi ô tô × 1.200.000 / 31 ngày = 1.200.000 VND'));
                console.log(channel, 'B809 December statement verified for one motorcycle day and 31 car days');
                await statements.close();
                await page.getByText('Xóa kỳ thu', { exact: true }).click();
                const cleanup = page.locator('form[action="/billing/delete"]');
                assert.equal(await cleanup.locator('[name=periodId]').inputValue(), issued);
                assert.equal(await cleanup.locator('[name=chargeCount]').inputValue(), '44');
                await cleanup.locator('[name=confirm]').check();
                await cleanup.locator('button').click();
                await page.waitForURL(origin + '/billing');
                assert.equal(await issuedLink.count(), 0);
            }
            await page.goto(origin + ledger);
            assert.equal(await page.getByRole('link', { name: 'Phát hành bổ sung' }).count(), role === 'accountant' ? 1 : 0);
            await page.getByRole('link', { name: 'In thông báo cả kỳ' }).click();
            const households = await page.locator('.invoice').count();
            assert.ok(households > 1);
            const pdf = await page.pdf({ format: 'A4' });
            assert.equal((pdf.toString('latin1').match(/\/Type\s*\/Page\b/g) || []).length, households, 'one A4 page per demo household');
            console.log(channel, role, households, 'household notices printed to PDF');
        }
        if (route === '/transfers' && role === 'resident') {
            await page.selectOption('select[name=chargeId]', { index: 1 });
            await page.locator('form[action="/transfers"] button').click();
            const qr = page.getByRole('img', { name: /^VietQR chuyển khoản BM\d+$/ });
            await qr.waitFor();
            assert.match(await page.locator('#transfer-demo').innerText(), /DEMO.*Không chuyển tiền thật/);
            assert.equal(await qr.getAttribute('aria-describedby'), 'transfer-demo');
            await page.screenshot({ path: path.join(output, `${channel}-transfer.png`) });
            assert.equal(await qr.evaluate(async img => { await img.decode(); return img.naturalWidth; }), 240);
        }
        if (route === '/expenses') {
            const day = channel === 'chrome' ? '2025-02-03' : '2025-02-04';
            const description = `QA ${channel} cleaning`;
            const entry = page.locator('form[action="/expenses/save"]');
            await entry.locator('[name=date]').fill(day);
            await entry.locator('[name=category]').fill('Vệ sinh');
            await entry.locator('[name=description]').fill(description);
            await entry.locator('[name=amount]').fill('350');
            await entry.locator('button').click();
            await page.getByText(description, { exact: true }).waitFor();
            const filter = page.locator('form[action="/expenses"]');
            await filter.locator('[name=from]').fill(day);
            await filter.locator('[name=to]').fill(day);
            await filter.locator('button').click();
            await page.waitForURL(url => url.searchParams.get('from') === day && url.searchParams.get('to') === day);
            assert.equal(await page.locator('tbody tr').count(), 1);
            assert.equal(await page.getByText(description, { exact: true }).count(), 1);
            assert.equal(await page.getByText('Tổng chi: 350 ₫', { exact: true }).count(), 1);
            await page.getByRole('link', { name: /^Lịch sử sửa #/ }).click();
            await page.getByText('Chưa có lần chỉnh sửa nào.').waitFor();
        }
        if (route === '/payments' && role === 'accountant') {
            const selection = page.locator('input[form=receipts]');
            await selection.nth(0).check();
            await selection.nth(1).check();
            const [download] = await Promise.all([page.waitForEvent('download'), page.locator('#receipts button').click()]);
            assert.equal(await download.failure(), null);
            assert.equal(fs.readFileSync(await download.path()).subarray(0, 5).toString(), '%PDF-');
        }
        if (route === '/community' || role === 'resident' && ['/apartments', '/residents', '/collection', '/debts', '/billing', '/transfers'].includes(route)) {
            assert.equal(await page.locator('.tabs [aria-current=page]').count(), 1, route);
        }
        if (['/dashboard', '/community', '/late-fees', '/reports', '/charges', '/collection', '/bank'].includes(route)) {
            const file = path.join(output, `${channel}-${role}-${route.slice(1)}`);
            await page.screenshot({ path: file + '.png' });
            fs.writeFileSync(file + '.txt', await page.locator('main').ariaSnapshot());
        }
    }
    if (role === 'admin') for (const format of ['pdf', 'xlsx', 'annual']) {
        const res = await context.request.get(origin + '/reports?month=2026-11&format=' + format);
        assert.equal(res.status(), 200, format);
        const body = await res.body();
        assert.ok(body.length > 1000 && body.subarray(0, 2).toString() === (format === 'xlsx' ? 'PK' : '%P'), format);
    }
    await page.locator('.user-menu > summary').click();
    await page.click('[action="/logout"] button');
    await page.waitForURL(origin + '/login');
    assert.deepEqual(errors, []);
    assert.equal(new Set(routes).size, [21, 20, 15][i]);
    console.log(channel, role, routes.length, 'routes passed');
    await context.close();
}

(async () => {
    for (const channel of ['chrome', 'msedge']) {
        const browser = await chromium.launch({ channel });
        try {
            await checkPagination(browser);
            const guest = await browser.newContext({ ignoreHTTPSErrors: true });
            assert.equal((await guest.request.get(origin + '/login')).status(), 401);
            await guest.close();
            for (const i of accounts.keys()) await check(browser, channel, i);
        } finally {
            await browser.close();
        }
    }
    // Posting changes the shared QA balance, so verify both baseline dashboards first.
    for (const channel of ['chrome', 'msedge']) {
        const browser = await chromium.launch({ channel });
        try { await checkPaymentPopup(browser, channel); }
        finally { await browser.close(); }
    }
})().catch(error => {
    console.error(error.message.split('Call log')[0], error.stack.match(/browser\.cjs:\d+:\d+/)?.[0]);
    process.exitCode = 1;
});
