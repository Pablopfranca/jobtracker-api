export function onRequest({ request, env }) {
  if (!env.BACKEND_URL?.trim()) {
    return Response.json(
      { error: 'BACKEND_URL não está definida no Cloudflare Pages.' },
      { status: 500 },
    );
  }

  const url = new URL(request.url);
  const upstream = new URL(env.BACKEND_URL);
  upstream.pathname = url.pathname;
  upstream.search = url.search;

  const headers = new Headers(request.headers);
  headers.delete('host');
  const options = { method: request.method, headers, redirect: 'manual' };
  if (request.method !== 'GET' && request.method !== 'HEAD') {
    options.body = request.body;
  }
  return fetch(upstream, options);
}
