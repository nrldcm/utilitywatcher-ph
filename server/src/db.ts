import pg from 'pg';
import { readdir, readFile } from 'node:fs/promises';

pg.types.setTypeParser(pg.types.builtins.INT8, Number); // ids stay far below 2^53

export type Db = pg.Pool;
export type Tx = pg.PoolClient;
export type Queryable = Pick<pg.Pool, 'query'>;

export const createDb = (url: string): Db => {
  const db = new pg.Pool({ connectionString: url, max: 10, statement_timeout: 10_000 });
  db.on('error', (e) => console.error('idle database connection failed:', e.message));
  return db;
};

export async function inTx<T>(db: Db, fn: (tx: Tx) => Promise<T>): Promise<T> {
  const tx = await db.connect();
  let broken: Error | undefined;
  try {
    await tx.query('BEGIN');
    const out = await fn(tx);
    await tx.query('COMMIT');
    return out;
  } catch (e) {
    await tx.query('ROLLBACK').catch((r: Error) => (broken = r));
    throw e;
  } finally {
    tx.release(broken);
  }
}

/** Serialises transactions on the same key until they end. */
export const lock = (tx: Tx, key: string) => tx.query('SELECT pg_advisory_xact_lock(hashtextextended($1, 0))', [key]);

export const isUniqueViolation = (e: unknown, constraint?: string): boolean =>
  e instanceof pg.DatabaseError && e.code === '23505' && (!constraint || e.constraint === constraint);

const root = new URL('../', import.meta.url);

/** Applies new migrations in order, then upserts the bundled utility list. Safe to run on every start. */
export async function migrate(db: Db): Promise<void> {
  await inTx(db, async (tx) => {
    await lock(tx, 'migrate');
    await tx.query('CREATE TABLE IF NOT EXISTS schema_migrations (name text PRIMARY KEY, applied_at timestamptz NOT NULL DEFAULT now())');
    const done = new Set((await tx.query<{ name: string }>('SELECT name FROM schema_migrations')).rows.map((r) => r.name));
    for (const name of (await readdir(new URL('migrations/', root))).filter((f) => f.endsWith('.sql')).sort()) {
      if (done.has(name)) continue;
      await tx.query(await readFile(new URL(`migrations/${name}`, root), 'utf8'));
      await tx.query('INSERT INTO schema_migrations (name) VALUES ($1)', [name]);
    }
    const rows = parseCsv(await readFile(new URL('seed/utilities.csv', root), 'utf8')).slice(1);
    const col = (i: number) => rows.map((r) => r[i] || null);
    await tx.query(
      `INSERT INTO utilities (kind, id, code, name, region, area)
       SELECT * FROM unnest($1::text[], $2::text[], $3::text[], $4::text[], $5::text[], $6::text[])
       ON CONFLICT (id) DO UPDATE SET code = excluded.code, name = excluded.name, region = excluded.region, area = excluded.area`,
      [0, 1, 2, 3, 4, 5].map(col),
    );
  });
}

/** Minimal RFC 4180 reader for our own seed file (quoted fields, no embedded newlines). */
export function parseCsv(text: string): string[][] {
  return text.split(/\r?\n/).filter(Boolean).map((line) =>
    [...line.matchAll(/(?:^|,)(?:"((?:[^"]|"")*)"|([^,]*))/g)].map((m) => m[1]?.replaceAll('""', '"') ?? m[2] ?? ''));
}
