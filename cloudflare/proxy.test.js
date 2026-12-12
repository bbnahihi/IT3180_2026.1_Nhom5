import test from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { serve } from './proxy.js';

const origin = 'https://preview.example.test';
const env = {
  BLUEMOON_WEB_ORIGIN: origin, WEB_ACCESS_KEY: randomUUID(),
  BLUEMOON_DB_URL: 'jdbc:mysql://db.example.test/demo?sslMode=VERIFY_IDENTITY',
  BLUEMOON_DB_USER: 'demo', BLUEMOON_DB_PASSWORD: randomUUID()
};
const authorization = 'Basic ' + btoa('preview:' + env.WEB_ACCESS_KEY);

test('rejects missing or unsafe settings, wrong origins and unauthenticated requests before waking Java', async () => {
  const request = new Request(origin);
  assert.equal((await serve(request, {})).status, 503);
  assert.equal((await serve(request, {...env, BLUEMOON_DB_URL:'jdbc:mysql://db.example.test/demo'})).status, 503);
  assert.equal((await serve(new Request('https://other.example.test'), env)).status, 403);
  assert.equal((await serve(request, env)).status, 401);
  assert.equal((await serve(new Request(origin, {headers:{authorization:'Basic invalid'}}), env)).status, 401);
});

test('preserves the original form, origin, cookie and redirect but strips the preview key', async () => {
  const req = new Request(origin + '/login', {method:'POST', body:'field=demo', headers:{authorization, origin, cookie:'session=sample', 'x-forwarded-proto':'http'}});
  const app = {async fetch(r) {
    assert.equal(r.url, req.url);
    assert.equal(await r.text(), 'field=demo');
    assert.equal(r.headers.get('authorization'), null);
    assert.equal(r.headers.get('origin'), origin);
    assert.equal(r.headers.get('cookie'), 'session=sample');
    assert.equal(r.headers.get('x-forwarded-proto'), 'https');
    return new Response(null, {status:303, headers:{location:'/dashboard'}});
  }};
  const res = await serve(req, {...env, APP:{getByName:()=>app}});
  assert.equal(res.status, 303);
  assert.equal(res.headers.get('location'), '/dashboard');
});
