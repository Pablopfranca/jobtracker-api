import assert from 'node:assert/strict';
import test from 'node:test';
import { onRequest } from '../functions/api/[[path]].js';

const path = '/api/arquivos/curr%C3%ADculo?tag=a%2Bb&tag=c';
const env = { BACKEND_URL: 'https://backend.example/' };

for (const method of ['GET', 'HEAD', 'POST', 'PUT', 'PATCH', 'DELETE', 'OPTIONS']) {
  test(`proxy preserva ${method}, URL, cabeçalhos, corpo e resposta`, async (t) => {
    const hasBody = method !== 'GET' && method !== 'HEAD';
    const bytes = Uint8Array.of(0, 255, 13, 10);
    const request = new Request(`https://frontend.example${path}`, {
      method,
      headers: {
        host: 'frontend.example',
        authorization: 'Bearer teste',
        'content-type': 'application/octet-stream',
        'x-id': '123',
      },
      ...(hasBody && { body: bytes }),
    });
    const response = new Response(null, { status: 401, headers: { 'cache-control': 'no-store' } });
    const mock = t.mock.method(globalThis, 'fetch', async (url, options) => {
      assert.equal(String(url), `https://backend.example${path}`);
      assert.equal(options.method, method);
      assert.equal(options.redirect, 'manual');
      const expected = new Headers(request.headers);
      expected.delete('host');
      assert.deepEqual([...options.headers], [...expected]);
      assert.equal(Object.hasOwn(options, 'body'), hasBody);
      if (hasBody)
        assert.deepEqual(new Uint8Array(await new Response(options.body).arrayBuffer()), bytes);
      return response;
    });
    assert.equal(await onRequest({ request, env }), response);
    assert.equal(mock.mock.callCount(), 1);
  });
}

test('proxy sem BACKEND_URL responde 500 sem contatar o backend', async (t) => {
  const mock = t.mock.method(globalThis, 'fetch', () => assert.fail('fetch inesperado'));
  const response = await onRequest({
    request: new Request('https://frontend.example/api/me'),
    env: {},
  });
  assert.equal(response.status, 500);
  assert.match((await response.json()).error, /BACKEND_URL/);
  assert.equal(mock.mock.callCount(), 0);
});
