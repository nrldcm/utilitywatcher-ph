import { createHash } from 'node:crypto';
import rateLimit from '@fastify/rate-limit';
import Fastify, { type FastifyInstance, type FastifyRequest } from 'fastify';
import { z, ZodError } from 'zod';
import { Auth, DisplayName, Email, type User } from './auth.ts';
import type { Config } from './config.ts';
import { Contributions } from './contributions.ts';
import { type Db, isUniqueViolation } from './db.ts';
import { ApiError } from './errors.ts';
import type { Mailer } from './mail.ts';
import { history, leaderboard, listUtilities, myContributions, reviewQueue } from './queries.ts';
import { Period } from './rates.ts';

const Id = z.object({ id: z.coerce.number().int().positive().max(Number.MAX_SAFE_INTEGER) });
const Page = z.object({ cursor: z.coerce.number().int().min(0).optional(), limit: z.coerce.number().int().min(1).max(50).default(20) });
const text = (min: number, max: number) => z.string().trim().min(min).max(max).regex(/^[^\p{C}<>]*$/u, 'Contains characters that are not allowed');
const Submission = z.strictObject({
  utilityId: z.string().max(80), period: Period, rate: z.unknown(),
  source: z.enum(['bill', 'official_post', 'office']),
  sourceUrl: z.url({ protocol: /^https$/, error: 'Use a full https:// link' }).max(300).optional(),
});

export async function buildApp(db: Db, cfg: Config, mail: Mailer): Promise<{ app: FastifyInstance; auth: Auth }> {
  const auth = new Auth(db, cfg, mail);
  const contributions = new Contributions(db, cfg);
  const app = Fastify({
    logger: cfg.NODE_ENV === 'test' ? false : { redact: ['req.headers.authorization'] },
    trustProxy: (_address: string, hop: number) => hop < cfg.TRUST_PROXY,
    bodyLimit: 16 * 1024,
  });
  await app.register(rateLimit, {
    max: 120, timeWindow: '1 minute',
    errorResponseBuilder: () => new ApiError(429, 'too_many_requests', 'Too many requests. Wait a moment and try again.'),
  });

  app.setErrorHandler((e: Error & { statusCode?: number }, req, reply) => {
    if (e instanceof ApiError) return reply.code(e.status).send({ error: { code: e.code, message: e.message } });
    if (e instanceof ZodError) {
      const first = e.issues[0];
      return reply.code(400).send({ error: { code: 'invalid', message: first?.message ?? 'Invalid request', field: first?.path.join('.') } });
    }
    if (e.statusCode && e.statusCode < 500) return reply.code(e.statusCode).send({ error: { code: 'bad_request', message: 'Invalid request' } });
    req.log.error(e);
    return reply.code(500).send({ error: { code: 'internal', message: 'Something went wrong on our side. Try again.' } });
  });
  app.setNotFoundHandler((_req, reply) => reply.code(404).send({ error: { code: 'not_found', message: 'Not found' } }));
  app.addHook('onSend', async (_req, reply) => { reply.header('X-Content-Type-Options', 'nosniff'); });

  const bearer = (req: FastifyRequest) => /^Bearer ([\w-]{43})$/.exec(req.headers.authorization ?? '')?.[1];
  const optionalUser = async (req: FastifyRequest): Promise<User | null> => { const t = bearer(req); return t ? auth.user(t) : null; };
  const requireUser = async (req: FastifyRequest): Promise<User> => {
    const user = await optionalUser(req);
    if (!user) throw new ApiError(401, 'signed_out', 'Sign in first.');
    return user;
  };
  const requireModerator = async (req: FastifyRequest): Promise<User> => {
    const user = await requireUser(req);
    if (user.role !== 'moderator') throw new ApiError(403, 'forbidden', 'Moderators only.');
    return user;
  };
  const limit = (max: number, timeWindow: string) => ({ config: { rateLimit: { max, timeWindow } } });

  app.get('/health', async () => { await db.query('SELECT 1'); return { ok: true }; });

  // --- Become a contributor / sign in (same two steps) ---
  app.post('/v1/auth/start', limit(5, '10 minutes'), async (req, reply) => {
    const { email } = z.object({ email: Email }).parse(req.body);
    await auth.start(email);
    return reply.code(202).send({ ok: true });
  });
  app.post('/v1/auth/verify', limit(20, '10 minutes'), async (req) => {
    const b = z.object({ email: Email, code: z.string().regex(/^\d{6}$/, 'The code has 6 digits'), displayName: DisplayName.optional() }).parse(req.body);
    const { token, created } = await auth.verify(b.email, b.code, b.displayName);
    return { token, created, me: publicUser((await auth.user(token))!) };
  });
  app.post('/v1/auth/sign-out', async (req, reply) => {
    const t = bearer(req);
    if (t) await auth.signOut(t);
    return reply.code(204).send();
  });

  // --- Me ---
  app.get('/v1/me', async (req) => publicUser(await requireUser(req)));
  app.delete('/v1/me', async (req, reply) => { await auth.deleteAccount((await requireUser(req)).id); return reply.code(204).send(); });
  app.get('/v1/me/contributions', async (req) => {
    const user = await requireUser(req), p = Page.parse(req.query);
    return myContributions(db, user.id, p.cursor, p.limit);
  });

  // --- Public data ---
  app.get('/v1/utilities', async (req, reply) => {
    const body = JSON.stringify({ items: await listUtilities(db) });
    const etag = `"${createHash('sha256').update(body).digest('base64url').slice(0, 22)}"`;
    reply.header('ETag', etag).header('Cache-Control', 'public, max-age=60');
    if (req.headers['if-none-match'] === etag) return reply.code(304).send();
    return reply.type('application/json; charset=utf-8').send(body);
  });
  app.get('/v1/utilities/:id/history', async (req) => {
    const { id } = z.object({ id: z.string().max(80) }).parse(req.params);
    return { items: await history(db, id) };
  });
  app.get('/v1/leaderboard', async (req) => {
    const { span } = z.object({ span: z.enum(['month', 'all']).default('month') }).parse(req.query);
    return leaderboard(db, span, (await optionalUser(req))?.id);
  });

  // --- Contribute and check ---
  app.post('/v1/contributions', limit(30, '1 hour'), async (req, reply) => {
    const user = await requireUser(req);
    return reply.code(201).send(await contributions.submit(user, Submission.parse(req.body)));
  });
  app.get('/v1/contributions/review', async (req) => {
    const user = await requireUser(req), p = Page.parse(req.query);
    return reviewQueue(db, user.id, p.cursor ?? 0, p.limit);
  });
  app.post('/v1/contributions/:id/votes', async (req) => {
    const user = await requireUser(req);
    return contributions.vote(user, Id.parse(req.params).id, z.object({ agrees: z.boolean() }).parse(req.body).agrees);
  });
  app.post('/v1/contributions/:id/decision', async (req) => {
    await requireModerator(req);
    return contributions.decide(Id.parse(req.params).id, z.object({ verdict: z.enum(['verified', 'rejected']) }).parse(req.body).verdict);
  });

  // --- Missing utilities ---
  app.post('/v1/utility-suggestions', limit(5, '1 hour'), async (req, reply) => {
    const user = await requireUser(req);
    const s = z.strictObject({ kind: z.enum(['electric', 'water']), name: text(4, 100), area: text(3, 100) }).parse(req.body);
    try {
      await db.query('INSERT INTO utility_suggestions (contributor_id, kind, name, area) VALUES ($1, $2, $3, $4)', [user.id, s.kind, s.name, s.area]);
    } catch (e) {
      if (!isUniqueViolation(e)) throw e; // already suggested by someone: same good outcome
    }
    return reply.code(201).send({ ok: true });
  });
  app.get('/v1/utility-suggestions', async (req) => {
    await requireModerator(req);
    return { items: (await db.query(`SELECT id, kind, name, area FROM utility_suggestions WHERE status = 'pending' ORDER BY id LIMIT 100`)).rows };
  });

  return { app, auth };
}

const publicUser = (u: User) => ({ id: u.id, displayName: u.displayName, role: u.role, points: u.points, createdAt: u.createdAt });
