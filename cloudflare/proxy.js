import { timingSafeEqual } from 'node:crypto';

export async function serve(request, env) {
  const key = env.WEB_ACCESS_KEY;
  const origin = new URL(request.url).origin;
  if (!env.BLUEMOON_WEB_ORIGIN || !/^[A-Za-z0-9_-]{32,128}$/.test(key ?? '') ||
      !env.BLUEMOON_DB_USER || !env.BLUEMOON_DB_PASSWORD ||
      !/^jdbc:mysql:\/\/[\w.-]+(:\d+)?\/[\w-]+\?sslMode=VERIFY_IDENTITY$/.test(env.BLUEMOON_DB_URL)) {
    return new Response('Preview not configured', { status: 503 });
  }
  if (!origin.startsWith('https://') || origin !== env.BLUEMOON_WEB_ORIGIN) {
    return new Response(null, { status: 403 });
  }
  const encode = new TextEncoder();
  const supplied = encode.encode(request.headers.get('Authorization') ?? '');
  const expected = encode.encode('Basic ' + btoa('preview:' + key));
  if (supplied.length !== expected.length || !timingSafeEqual(supplied, expected)) {
    return new Response(null, { status: 401, headers: { 'WWW-Authenticate': 'Basic realm="Preview"' } });
  }
  const upstream = new Request(request, { redirect: 'manual' });
  upstream.headers.delete('Authorization');
  upstream.headers.set('X-Forwarded-Proto', 'https');
  // Sessions and the reminder scheduler live in a single JVM.
  return env.APP.getByName('web').fetch(upstream);
}
