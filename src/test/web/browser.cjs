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
    for (let n = 0; n < 3; n++) await page.keyboard.press('Tab');
    assert.equal(await page.evaluate(() => document.activeElement.name), 'identifier');
    assert.equal(await page.evaluate(() => getComputedStyle(document.activeElement).outlineWidth), '2px');
    await page.evaluate(() => document.fonts.ready);
    assert.ok(await page.locator('.brand img').evaluateAll(images => images.some(i => i.naturalWidth > 0)), 'BlueMoon logo loaded');
    assert.ok(await page.evaluate(() => [...document.fonts].some(f => f.family.includes('Be Vietnam Pro') && f.status === 'loaded')));
    if (i === 0) await page.screenshot({ path: path.join(output, `${channel}-login.png`) });
    await page.fill('[name=identifier]', identifier);
    await page.fill('[name=password]', password);
    const [login] = await Promise.all([page.waitForResponse(r => r.request().method() === 'POST'),
        page.click('button[type=submit]')]);
    assert.equal(login.request().headers().origin, origin);
    assert.equal(login.status(), 303);
    await page.waitForURL(origin + '/dashboard');
    assert.ok((await context.cookies()).some(c => c.name === 'BlueMoonWeb' && c.secure && c.httpOnly && c.sameSite === 'Strict'));
    const routes = await page.locator('nav a').evaluateAll(links => links.map(a => a.pathname));
    assert.equal(routes.length, [20, 18, 14][i]);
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
    await scope.locator('form button').click();
    await page.waitForURL(url => url.searchParams.get('periodId') === period);
    if (role === 'accountant') {
        await page.getByRole('link', { name: 'Ghi nhận thanh toán' }).click();
        await page.waitForURL(url => url.pathname === '/billing' && url.searchParams.get('periodId') === period);
        assert.ok(await page.getByRole('link', { name: 'Ghi nhận thu' }).count() > 0);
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
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
    await page.locator('.nav-toggle').click();
    await page.locator('nav a[href="/profile"]').click();
    await page.waitForURL(origin + '/profile');
    await page.setViewportSize({ width: 1080, height: 700 });
    assert.equal(routes.includes('/community'), role !== 'accountant');
    assert.equal(routes.includes('/cards'), role === 'admin');
    assert.equal(routes.includes('/late-fees'), role !== 'resident');
    for (const route of routes) {
        const response = await page.goto(origin + route);
        assert.equal(response.status(), 200, route);
        assert.equal(new URL(page.url()).pathname, route);
        assert.equal(await page.locator('nav [aria-current=page]').count(), 1, route);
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
            const ledger = await page.locator('a[href^="/billing?periodId="]').first().getAttribute('href');
            if (role === 'accountant') {
                await page.getByText('Phát hành kỳ thu', { exact: true }).first().click();
                const draft = page.locator('form[action="/billing/preview"]');
                await draft.locator('[name=period]').fill('2026-12');
                await draft.locator('[name=issueDate]').fill('2026-12-01');
                await draft.locator('[name=dueDate]').fill('2026-12-31');
                await draft.locator('button').click();
                await page.waitForURL(url => url.pathname === '/billing/preview');
                const body = await page.locator('body').innerText();
                assert.match(body, /Sẽ tạo 44 khoản/);
                assert.match(body, /Tổng phải thu trước bù trừ 16\.042\.500/);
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
        if (['/dashboard', '/community', '/late-fees'].includes(route)) {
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
    await page.click('[action="/logout"] button');
    await page.waitForURL(origin + '/login');
    assert.deepEqual(errors, []);
    console.log(channel, role, routes.length, 'routes passed');
    await context.close();
}

(async () => {
    for (const channel of ['chrome', 'msedge']) {
        const browser = await chromium.launch({ channel });
        try {
            const guest = await browser.newContext({ ignoreHTTPSErrors: true });
            assert.equal((await guest.request.get(origin + '/login')).status(), 401);
            await guest.close();
            for (const i of accounts.keys()) await check(browser, channel, i);
        } finally {
            await browser.close();
        }
    }
})().catch(error => { console.error(error.message.split('Call log')[0]); process.exitCode = 1; });
