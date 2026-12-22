import assert from 'node:assert/strict';
import { after, before, beforeEach, test } from 'node:test';
import type { FastifyInstance } from 'fastify';
import { buildApp } from '../src/app.ts';
import { emailKey } from '../src/auth.ts';
import { loadConfig } from '../src/config.ts';
import { createDb, type Db, migrate, parseCsv } from '../src/db.ts';
import { buildFiles, createExporter, GithubPublisher } from '../src/export.ts';
import { format, month, parseRate, sameRate } from '../src/rates.ts';

const url = process.env.TEST_DATABASE_URL;
if (!url || !/test/.test(new URL(url).pathname)) throw new Error('TEST_DATABASE_URL must point to a disposable database with "test" in its name');
const cfg = loadConfig({ NODE_ENV: 'test', DATABASE_URL: url, CODE_PEPPER: 'x'.repeat(32), MODERATOR_EMAILS: 'mod@example.com', DAILY_SUBMISSIONS: '4' });
const codes = new Map<string, string>();
let db: Db, app: FastifyInstance;
let ip = 0;

before(async () => {
  db = createDb(url);
  await db.query('DROP SCHEMA public CASCADE; CREATE SCHEMA public');
  await migrate(db); await migrate(db); // idempotent
  ({ app } = await buildApp(db, cfg, { sendCode: async (to, code) => { codes.set(to, code); } }));
});
after(async () => { await app.close(); await db.end(); });
beforeEach(() => db.query('TRUNCATE contributors, login_codes, sessions, contributions, votes, points_ledger, utility_suggestions RESTART IDENTITY'));

async function call(method: 'GET' | 'POST' | 'DELETE', path: string, body?: object, token?: string, headers: Record<string, string> = {}) {
  const res = await app.inject({ method, url: path, remoteAddress: `10.0.${(++ip >> 8) & 255}.${ip & 255}`,
    headers: { ...headers, ...(token ? { authorization: `Bearer ${token}` } : {}) }, ...(body ? { payload: body } : {}) });
  return { status: res.statusCode, body: res.body ? res.json() : null, headers: res.headers };
}
async function join(name: string, { old = true, email = `${name.toLowerCase().replace(' ', '')}@example.com` } = {}): Promise<string> {
  assert.equal((await call('POST', '/v1/auth/start', { email })).status, 202);
  const r = await call('POST', '/v1/auth/verify', { email, code: codes.get(email), displayName: name });
  assert.equal(r.status, 200, JSON.stringify(r.body));
  if (old) await db.query(`UPDATE contributors SET created_at = now() - interval '2 days' WHERE id = $1`, [r.body.me.id]);
  return r.body.token;
}
const daneco = (perKwh: string, period = month()) => ({ utilityId: 'daneco', period, rate: { perKwh }, source: 'bill' });
const tagum = { utilityId: 'tagum-water-district', period: month(), rate: { minimum: '230', tiers: ['25', '27', '30', '34.50'] }, source: 'official_post' };
const points = async (token: string) => (await call('GET', '/v1/me', undefined, token)).body.points;
const add = (token: string, s: object) => call('POST', '/v1/contributions', s, token);
const vote = (token: string, id: number, agrees: boolean) => call('POST', `/v1/contributions/${id}/votes`, { agrees }, token);
const ledgerMatches = async () => assert.equal((await db.query('SELECT 1 FROM contributors c WHERE points <> (SELECT coalesce(sum(delta), 0) FROM points_ledger l WHERE l.contributor_id = c.id)')).rowCount, 0);

test('rates: exact parsing, formatting and matching', () => {
  assert.deepEqual(parseRate('electric', { perKwh: '13.4812' }), [134812]);
  assert.equal(format(134812), '13.4812'); assert.equal(format(134800), '13.48'); assert.equal(format(2300000), '230.00');
  for (const bad of ['', '-1', '1e1', '0.5', '61', '13.48123', 'NaN']) assert.throws(() => parseRate('electric', { perKwh: bad }), bad);
  assert.throws(() => parseRate('water', { minimum: '230', tiers: ['30', '27', '30', '34'] }));
  assert.ok(sameRate('electric', [135000], [134800])); assert.ok(!sameRate('electric', [140000], [134800]));
  assert.ok(!sameRate('water', [2300000, 1, 1, 1, 1], [2300001, 1, 1, 1, 1]));
  assert.equal(month(0, new Date('2026-12-31T16:30:00Z')), '2027-01'); // already January in Manila
  assert.equal(month(-1, new Date('2026-01-15T00:00:00Z')), '2025-12');
  assert.deepEqual(parseCsv('a,"b, ""c""",,d'), [['a', 'b, "c"', '', 'd']]);
  assert.equal(emailKey('ju.an+x@gmail.com'), 'juan@gmail.com');
});

test('sign-up: name on first use, single-use code, aliases are one account', async () => {
  const email = 'juan@gmail.com';
  await call('POST', '/v1/auth/start', { email });
  assert.equal((await call('POST', '/v1/auth/start', { email })).status, 429);
  const code = codes.get(email)!;
  assert.equal((await call('POST', '/v1/auth/verify', { email, code })).body.error.code, 'name_required');
  const ok = await call('POST', '/v1/auth/verify', { email, code, displayName: 'Juan' });
  assert.equal(ok.body.created, true); assert.equal(ok.body.me.role, 'contributor'); assert.equal(ok.body.me.email, undefined);
  assert.equal((await call('POST', '/v1/auth/verify', { email, code })).status, 401);
  const alias = 'ju.an+2@gmail.com';
  await call('POST', '/v1/auth/start', { email: alias });
  const again = await call('POST', '/v1/auth/verify', { email: alias, code: codes.get(alias) });
  assert.equal(again.body.created, false); assert.equal(again.body.me.id, ok.body.me.id);
  await call('POST', '/v1/auth/start', { email: 'b@example.com' });
  const taken = await call('POST', '/v1/auth/verify', { email: 'b@example.com', code: codes.get('b@example.com'), displayName: 'JUAN' });
  assert.equal(taken.body.error.code, 'name_taken');
  assert.equal((await call('POST', '/v1/auth/verify', { email: 'b@example.com', code: codes.get('b@example.com'), displayName: 'Bea' })).status, 200);
});

test('login codes: five guesses, even in parallel', async () => {
  const email = 'x@example.com';
  await call('POST', '/v1/auth/start', { email });
  const code = codes.get(email)!, wrong = code === '000000' ? '111111' : '000000';
  await Promise.all(Array.from({ length: 8 }, () => call('POST', '/v1/auth/verify', { email, code: wrong })));
  assert.equal((await call('POST', '/v1/auth/verify', { email, code, displayName: 'Xe' })).status, 401);
});

test('a brand-new contributor can add a rate and earns points at once', async () => {
  const a = await join('Ana', { old: false });
  assert.equal((await add(a, daneco('13.48'))).status, 201); assert.equal(await points(a), 2);
  const b = await join('Ben', { old: false });
  const merged = await add(b, daneco('13.50')); // same rate within 2%: also welcome on day one
  assert.deepEqual([merged.body.merged, merged.body.status, await points(b)], [true, 'pending', 2]);
  const c = await join('Cy', { old: false });
  assert.equal((await vote(c, merged.body.id, true)).body.error.code, 'account_too_new');
});

test('two confirmations verify a rate and pay everyone', async () => {
  const [a, b, c, d] = [await join('Ana'), await join('Ben'), await join('Cy'), await join('Dee')];
  const id = (await add(a, tagum)).body.id;
  const other = (await add(d, { ...tagum, rate: { minimum: '231', tiers: ['25', '27', '30', '35'] } })).body.id;
  assert.equal((await vote(a, id, true)).body.error.code, 'own_contribution');
  assert.equal((await vote(d, id, true)).body.error.code, 'backed_another');
  assert.equal((await vote(d, id, false)).body.status, 'pending');
  assert.equal((await vote(b, id, true)).body.status, 'pending');
  assert.equal((await vote(b, id, true)).body.error.code, 'already_voted');
  const queue = await call('GET', '/v1/contributions/review', undefined, b);
  assert.deepEqual(queue.body.items.map((i: { id: number }) => i.id), [other]);
  assert.equal((await vote(c, id, true)).body.status, 'verified');
  assert.deepEqual([await points(a), await points(b), await points(c), await points(d)], [12, 3, 3, 1]);
  assert.equal((await call('GET', '/v1/me/contributions', undefined, d)).body.items[0].status, 'superseded');
  const u = (await call('GET', '/v1/utilities')).body.items.find((x: { id: string }) => x.id === 'tagum-water-district');
  assert.deepEqual(u.latest, { period: month(), people: 3, rate: { minimum: '230.00', tiers: ['25.00', '27.00', '30.00', '34.50'] } });
  assert.equal((await add(d, tagum)).body.error.code, 'already_verified');
  const board = (await call('GET', '/v1/leaderboard?span=month', undefined, c)).body;
  assert.deepEqual(board.top.map((l: { rank: number; name: string; points: number; verified: number }) => [l.rank, l.name, l.points, l.verified]), [[1, 'Ana', 12, 1], [2, 'Ben', 3, 0], [2, 'Cy', 3, 0], [4, 'Dee', 1, 0]]);
  assert.equal(board.me.name, 'Cy');
  assert.deepEqual((await call('GET', '/v1/leaderboard?span=all')).body.top, board.top);
  await ledgerMatches();
});

test('disputes reject; unusual values wait for a moderator, who can also take a rate back', async () => {
  const [a, b, c, d, mod] = [await join('Ana'), await join('Ben'), await join('Cy'), await join('Dee'), await join('Mo', { email: 'mod@example.com' })];
  const bad = (await add(a, daneco('19'))).body.id;
  for (const t of [b, c, d]) await vote(t, bad, false);
  assert.deepEqual([await points(a), await points(b)], [-3, 3]);
  const good = (await add(a, daneco('13.48', month(-1)))).body.id; // may try again
  assert.equal((await call('POST', `/v1/contributions/${good}/decision`, { verdict: 'verified' }, b)).status, 403);
  await vote(b, good, true); await vote(c, good, true);
  const odd = (await add(d, daneco('31.48'))).body.id;
  await vote(b, odd, true); assert.equal((await vote(c, odd, true)).body.status, 'pending');
  assert.equal((await call('POST', `/v1/contributions/${odd}/decision`, { verdict: 'rejected' }, mod)).body.status, 'rejected');
  const before = [await points(a), await points(b)];
  assert.equal((await call('POST', `/v1/contributions/${good}/decision`, { verdict: 'rejected' }, mod)).body.status, 'rejected');
  assert.deepEqual([await points(a), await points(b)], [before[0] - 15, before[1] - 3]);
  await ledgerMatches();
});

test('races: parallel votes and submissions settle exactly once', async () => {
  const users: string[] = [];
  for (let i = 0; i < 8; i++) users.push(await join(`User ${i}`));
  const added = await Promise.all(users.map((u) => add(u, daneco('13.48'))));
  assert.equal(added.filter((r) => r.body.merged === false).length, 1);
  assert.equal(added.filter((r) => r.body.status === 'verified').length, 1);
  assert.ok(added.every((r) => r.status === 201 || r.body.error.code === 'already_verified'));
  const spam = await Promise.all([1, 2, 3, 4, 5, 6].map((m) => add(users[0]!, daneco('13.48', month(-m)))));
  assert.ok(spam.filter((r) => r.status === 429).length >= 2);
  await ledgerMatches();
});

test('input is checked', async () => {
  const a = await join('Ana');
  for (const s of [daneco('13.48', month(1)), daneco('13.48', '2020-01'), daneco('999'), { ...daneco('13.48'), rate: null }, { ...daneco('13.48'), points: 99 },
    { ...daneco('13.48'), sourceUrl: 'javascript:alert(1)' }, { ...tagum, rate: { perKwh: '13' } }]) assert.equal((await add(a, s)).status, 400, JSON.stringify(s));
  assert.equal((await add(a, { ...daneco('13'), utilityId: "x' OR 1=1" })).status, 404);
  assert.equal((await call('POST', '/v1/contributions', daneco('13'))).status, 401);
  assert.equal((await vote(a, 999, true)).status, 404);
  assert.equal((await call('GET', '/v1/contributions/review?cursor=abc', undefined, a)).status, 400);
  const s = { kind: 'water', name: 'Asuncion Water District', area: 'Asuncion, Davao del Norte' };
  assert.equal((await call('POST', '/v1/utility-suggestions', s, a)).status, 201);
  assert.equal((await call('POST', '/v1/utility-suggestions', s, a)).status, 201);
  const list = await call('GET', '/v1/utilities');
  assert.equal((await call('GET', '/v1/utilities', undefined, undefined, { 'if-none-match': String(list.headers.etag) })).status, 304);
});

test('deleting an account removes personal data and keeps the rate', async () => {
  const a = await join('Ana'), b = await join('Ben');
  await add(a, daneco('13.48'));
  assert.equal((await call('DELETE', '/v1/me', undefined, a)).status, 204);
  assert.equal((await call('GET', '/v1/me', undefined, a)).status, 401);
  assert.equal((await db.query("SELECT 1 FROM contributors WHERE email LIKE 'ana%' OR email_key LIKE 'ana%' OR display_name = 'Ana'")).rowCount, 0);
  assert.equal((await call('GET', '/v1/contributions/review', undefined, b)).body.items[0].by, 'Deleted user');
  assert.deepEqual((await call('GET', '/v1/leaderboard?span=all')).body.top, []);
  await join('Ana'); // free to come back
});

test('export: verified rates only, no names, one commit per real change', async () => {
  const [a, mod] = [await join('Secret Name'), await join('Mo', { email: 'mod@example.com' })];
  const id = (await add(a, daneco('13.4812'))).body.id;
  assert.equal(JSON.parse((await buildFiles(db)).get('v1/electric.json')!).rates.length, 0);
  await call('POST', `/v1/contributions/${id}/decision`, { verdict: 'verified' }, mod);
  const files = await buildFiles(db);
  assert.deepEqual([...await buildFiles(db)], [...files]);
  assert.ok(![...files.values()].join().includes('Secret'));
  assert.deepEqual(JSON.parse(files.get('rates.json')!).rates, [{ code: 'DANECO', period: month(), perKwh: '13.4812', source: 'UtilityWatcher PH community (1 contributor)' }]);

  const calls: string[] = []; const trees: any[] = []; let exists = false;
  const fake = (async (u: string, init: RequestInit) => {
    const path = `${init.method} ${u.split('/repos/o/r/')[1]}`; calls.push(path);
    const reply = (status: number, data: unknown) => new Response(JSON.stringify(data), { status });
    if (path.startsWith('GET git/ref/')) return exists ? reply(200, { object: { sha: 'c0' } }) : reply(409, {});
    if (path.startsWith('PUT contents/')) { exists = true; return reply(201, {}); }
    if (path.startsWith('GET git/commits/')) return reply(200, { tree: { sha: 't0' } });
    if (path.startsWith('GET git/trees/')) return reply(200, { tree: [{ path: 'LICENSE', type: 'blob' }, { path: 'v1/history/old.json', type: 'blob' }] });
    if (path === 'POST git/trees') { trees.push(JSON.parse(String(init.body))); return reply(201, { sha: 't1' }); }
    return reply(200, { sha: 'c1' });
  }) as typeof fetch;
  const run = createExporter(db, new GithubPublisher({ GITHUB_DATA_REPO: 'o/r', GITHUB_DATA_BRANCH: 'main', GITHUB_DATA_TOKEN: 't' }, fake));
  assert.equal(await run(), 'committed'); assert.equal(calls.at(-1), 'PATCH git/refs/heads/main');
  assert.deepEqual(trees[0].tree.filter((t: { sha?: null }) => t.sha === null).map((t: { path: string }) => t.path), ['v1/history/old.json']);
  const n = calls.length; assert.equal(await run(), 'unchanged'); assert.equal(calls.length, n);
});
