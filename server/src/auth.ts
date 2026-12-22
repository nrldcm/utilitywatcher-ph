import { createHash, createHmac, randomBytes, randomInt, timingSafeEqual } from 'node:crypto';
import { z } from 'zod';
import type { Config } from './config.ts';
import { type Db, inTx, isUniqueViolation } from './db.ts';
import { ApiError } from './errors.ts';
import type { Mailer } from './mail.ts';

export type User = { id: number; displayName: string; role: 'contributor' | 'moderator'; points: number; createdAt: Date };

export const Email = z.string().trim().toLowerCase().max(254).pipe(z.email('Enter a valid email address'));
export const DisplayName = z.string().trim().transform((s) => s.normalize('NFKC').replace(/\s+/g, ' '))
  .pipe(z.string().min(2, 'At least 2 characters').max(30, 'At most 30 characters')
    .regex(/^[\p{L}\p{N}][\p{L}\p{M}\p{N} ._-]*$/u, 'Letters, numbers, spaces, dots and dashes only')
    .refine((s) => !/(admin|moderator|utilitywatcher|deleted user)/i.test(s), 'That name is reserved'));

const CODE_TTL_MIN = 10, MAX_ATTEMPTS = 5, RESEND_SEC = 60, SESSION_DAYS = 90;
const sha256 = (s: string) => createHash('sha256').update(s).digest();

/** One mailbox = one account: ignores "+tag" and Gmail dots, so aliases cannot vote for each other. */
export function emailKey(email: string): string {
  const at = email.lastIndexOf('@');
  let local = email.slice(0, at).split('+')[0]!;
  let domain = email.slice(at + 1);
  if (domain === 'googlemail.com') domain = 'gmail.com';
  if (domain === 'gmail.com') local = local.replaceAll('.', '');
  return `${local}@${domain}`;
}

export class Auth {
  readonly #db: Db;
  readonly #cfg: Config;
  readonly #mail: Mailer;
  readonly #moderators: Set<string>;

  constructor(db: Db, cfg: Config, mail: Mailer) {
    this.#db = db; this.#cfg = cfg; this.#mail = mail;
    this.#moderators = new Set(cfg.MODERATOR_EMAILS.split(',').map((e) => e.trim().toLowerCase()).filter(Boolean).map(emailKey));
  }

  #codeHash(key: string, code: string) {
    return createHmac('sha256', this.#cfg.CODE_PEPPER).update(`${key}:${code}`).digest();
  }

  /** Same answer whether or not the address has an account (no enumeration). */
  async start(email: string): Promise<void> {
    const key = emailKey(email);
    const code = String(randomInt(1_000_000)).padStart(6, '0');
    const { rowCount } = await this.#db.query(
      `INSERT INTO login_codes (email_key, code_hash, expires_at) VALUES ($1, $2, now() + make_interval(mins => $3))
       ON CONFLICT (email_key) DO UPDATE SET code_hash = excluded.code_hash, attempts = 0, sent_at = now(), expires_at = excluded.expires_at
       WHERE login_codes.sent_at < now() - make_interval(secs => $4)`,
      [key, this.#codeHash(key, code), CODE_TTL_MIN, RESEND_SEC],
    );
    if (!rowCount) throw new ApiError(429, 'code_recently_sent', 'We just sent you a code. Wait a minute before asking for another.');
    try {
      await this.#mail.sendCode(email, code, CODE_TTL_MIN);
    } catch (e) {
      await this.#db.query('DELETE FROM login_codes WHERE email_key = $1', [key]); // let them retry at once
      throw e;
    }
  }

  /** Exchanges a code for a session; creates the contributor on first use. */
  async verify(email: string, code: string, displayName: string | undefined): Promise<{ token: string; created: boolean }> {
    const key = emailKey(email);
    // Counted in its own committed statement, so parallel guesses cannot share one attempt.
    const { rows: [row] } = await this.#db.query<{ code_hash: Buffer }>(
      `UPDATE login_codes SET attempts = attempts + 1
       WHERE email_key = $1 AND expires_at > now() AND attempts < $2 RETURNING code_hash`, [key, MAX_ATTEMPTS]);
    if (!row || !timingSafeEqual(row.code_hash, this.#codeHash(key, code)))
      throw new ApiError(401, 'wrong_code', 'That code is wrong or has expired.');

    try {
      return await inTx(this.#db, async (tx) => {
        const found = await tx.query<{ id: number }>('SELECT id FROM contributors WHERE email_key = $1', [key]);
        let id = found.rows[0]?.id;
        const created = id === undefined;
        if (id === undefined) {
          // The code stays valid, so the app can ask for a name and send the same code again.
          if (!displayName) throw new ApiError(422, 'name_required', 'You are new here. Choose a display name.');
          id = (await tx.query<{ id: number }>('INSERT INTO contributors (email, email_key, display_name) VALUES ($1, $2, $3) RETURNING id',
            [email, key, displayName])).rows[0]!.id;
        }
        const used = await tx.query('DELETE FROM login_codes WHERE email_key = $1 AND code_hash = $2', [key, row.code_hash]);
        if (!used.rowCount) throw new ApiError(401, 'wrong_code', 'That code is wrong or has expired.');
        await tx.query('UPDATE contributors SET role = $2 WHERE id = $1 AND role <> $2', [id, this.#moderators.has(key) ? 'moderator' : 'contributor']);
        const token = randomBytes(32).toString('base64url');
        await tx.query('INSERT INTO sessions (token_hash, contributor_id, expires_at) VALUES ($1, $2, now() + make_interval(days => $3))', [sha256(token), id, SESSION_DAYS]);
        return { token, created };
      });
    } catch (e) {
      if (isUniqueViolation(e, 'contributors_name')) {
        // Correct code, taken name: give the attempt back.
        await this.#db.query('UPDATE login_codes SET attempts = greatest(attempts - 1, 0) WHERE email_key = $1', [key]);
        throw new ApiError(409, 'name_taken', 'Someone already uses that name. Try another.');
      }
      throw e;
    }
  }

  async user(token: string): Promise<User | null> {
    const { rows: [r] } = await this.#db.query<User>(
      `SELECT c.id, c.display_name AS "displayName", c.role, c.points, c.created_at AS "createdAt"
       FROM sessions s JOIN contributors c ON c.id = s.contributor_id
       WHERE s.token_hash = $1 AND s.expires_at > now() AND c.deleted_at IS NULL`, [sha256(token)]);
    return r ?? null;
  }

  async signOut(token: string): Promise<void> {
    await this.#db.query('DELETE FROM sessions WHERE token_hash = $1', [sha256(token)]);
  }

  /** Personal data goes; the anonymous rates stay because the public data depends on them. */
  async deleteAccount(id: number): Promise<void> {
    await inTx(this.#db, async (tx) => {
      await tx.query('DELETE FROM login_codes WHERE email_key = (SELECT email_key FROM contributors WHERE id = $1)', [id]);
      await tx.query('DELETE FROM sessions WHERE contributor_id = $1', [id]);
      await tx.query('UPDATE contributions SET source_url = NULL WHERE contributor_id = $1', [id]);
      await tx.query(`UPDATE contributors SET email = NULL, email_key = NULL, display_name = 'Deleted user', role = 'contributor', deleted_at = now() WHERE id = $1`, [id]);
    });
  }

  async sweep(): Promise<void> {
    await this.#db.query('DELETE FROM sessions WHERE expires_at < now()');
    await this.#db.query('DELETE FROM login_codes WHERE expires_at < now()');
  }
}
