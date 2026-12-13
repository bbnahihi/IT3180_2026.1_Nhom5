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
    await page.fill('[name=identifier]', identifier);
    await page.fill('[name=password]', password);
    const [login] = await Promise.all([page.waitForResponse(r => r.request().method() === 'POST'),
        page.click('button[type=submit]')]);
    assert.equal(login.request().headers().origin, origin);
    assert.equal(login.status(), 303);
    await page.waitForURL(origin + '/dashboard');
    assert.ok((await context.cookies()).some(c => c.name === 'BlueMoonWeb' && c.secure && c.httpOnly && c.sameSite === 'Strict'));
    const routes = await page.locator('nav a').evaluateAll(links => links.map(a => a.pathname));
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
