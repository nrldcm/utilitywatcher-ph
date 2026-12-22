import type { Config } from './config.ts';
import { type Db, inTx, isUniqueViolation, lock, type Tx } from './db.ts';
import { ApiError } from './errors.ts';
import { type Award, award, pay } from './points.ts';
import { isOutlier, type Kind, parseRate, sameRate } from './rates.ts';
import type { User } from './auth.ts';

export type Submission = { utilityId: string; period: string; rate: unknown; source: 'bill' | 'official_post' | 'office'; sourceUrl?: string | undefined };
type Row = { id: number; utility_id: string; contributor_id: number; period: string; status: string; needs_review: boolean; confirms: number; disputes: number };

/**
 * Lifecycle: pending -> verified | rejected | superseded (another value won that month).
 * Everything about one utility + month runs under one advisory lock, so counts and winners cannot race.
 */
export class Contributions {
  readonly #db: Db;
  readonly #cfg: Config;
  constructor(db: Db, cfg: Config) { this.#db = db; this.#cfg = cfg; }

  /** A value that matches one already waiting counts as a confirmation of it instead of a duplicate. */
  async submit(user: User, s: Submission): Promise<{ id: number; merged: boolean; status: string }> {
    const { rows: [utility] } = await this.#db.query<{ kind: Kind }>('SELECT kind FROM utilities WHERE id = $1', [s.utilityId]);
    if (!utility) throw new ApiError(404, 'unknown_utility', 'That utility is not on the list.');
    const amounts = parseRate(utility.kind, s.rate);

    try {
      return await inTx(this.#db, async (tx) => {
        await lock(tx, `contributor:${user.id}`); // makes the daily limit exact
        await lock(tx, `rate:${s.utilityId}:${s.period}`);
        const { rows: [today] } = await tx.query<{ n: number }>(
          `SELECT count(*)::int AS n FROM points_ledger WHERE contributor_id = $1 AND reason = 'submitted' AND created_at > now() - interval '1 day'`, [user.id]);
        if (today!.n >= this.#cfg.DAILY_SUBMISSIONS)
          throw new ApiError(429, 'daily_limit', `You can add ${this.#cfg.DAILY_SUBMISSIONS} rates a day. Thank you! Come back tomorrow.`);

        const { rows: live } = await tx.query<Row & { amounts: number[] }>(
          `SELECT * FROM contributions WHERE utility_id = $1 AND period = $2 AND status IN ('pending', 'verified') ORDER BY id`, [s.utilityId, s.period]);
        if (live.some((c) => c.status === 'verified'))
          throw new ApiError(409, 'already_verified', 'The community already verified a rate for that month.');
        if (live.some((c) => c.contributor_id === user.id))
          throw new ApiError(409, 'already_submitted', 'You already added a rate for that month.');

        const match = live.find((c) => sameRate(utility.kind, amounts, c.amounts));
        if (match) return { id: match.id, merged: true, status: await this.#vote(tx, user, match, true, [award(user.id, match.id, 'submitted')]) };

        const { rows: [last] } = await tx.query<{ amounts: number[] }>(
          `SELECT amounts FROM contributions WHERE utility_id = $1 AND status = 'verified' ORDER BY period DESC LIMIT 1`, [s.utilityId]);
        const { rows: [made] } = await tx.query<{ id: number }>(
          `INSERT INTO contributions (utility_id, contributor_id, period, amounts, source, source_url, needs_review)
           VALUES ($1, $2, $3, $4, $5, $6, $7) RETURNING id`,
          [s.utilityId, user.id, s.period, amounts, s.source, s.sourceUrl ?? null, isOutlier(amounts, last?.amounts)]);
        await pay(tx, [award(user.id, made!.id, 'submitted')]);
        return { id: made!.id, merged: false, status: 'pending' };
      });
    } catch (e) {
      if (isUniqueViolation(e, 'contributions_one_each')) throw new ApiError(409, 'already_submitted', 'You already added a rate for that month.');
      throw e;
    }
  }

  async vote(user: User, id: number, agrees: boolean): Promise<{ status: string }> {
    return this.#locked(id, async (tx, c) => {
      const ageHours = (Date.now() - user.createdAt.getTime()) / 3_600_000;
      if (ageHours < this.#cfg.VOTE_MIN_AGE_HOURS)
        throw new ApiError(403, 'account_too_new', 'New accounts can check rates after one day. You can add rates from your own bill right away.');
      return { status: await this.#vote(tx, user, c, agrees) };
    });
  }

  async #vote(tx: Tx, user: User, c: Row, agrees: boolean, awards: Award[] = []): Promise<string> {
    if (c.status !== 'pending') throw new ApiError(409, 'already_settled', 'This one is already settled.');
    if (c.contributor_id === user.id) throw new ApiError(403, 'own_contribution', 'Someone else has to check your own rate.');
    if (agrees) {
      const { rowCount } = await tx.query(
        `SELECT 1 FROM contributions o LEFT JOIN votes v ON v.contribution_id = o.id AND v.contributor_id = $1 AND v.agrees
         WHERE o.utility_id = $2 AND o.period = $3 AND o.id <> $4 AND o.status = 'pending' AND (o.contributor_id = $1 OR v.contributor_id IS NOT NULL) LIMIT 1`,
        [user.id, c.utility_id, c.period, c.id]);
      if (rowCount) throw new ApiError(409, 'backed_another', 'You already backed a different rate for that month.');
    }
    const added = await tx.query('INSERT INTO votes (contribution_id, contributor_id, agrees) VALUES ($1, $2, $3) ON CONFLICT DO NOTHING', [c.id, user.id, agrees]);
    if (!added.rowCount) throw new ApiError(409, 'already_voted', 'You already checked this one.');
    const { rows: [n] } = await tx.query<{ confirms: number; disputes: number }>(
      'UPDATE contributions SET confirms = confirms + $2::int, disputes = disputes + $3::int WHERE id = $1 RETURNING confirms, disputes',
      [c.id, agrees ? 1 : 0, agrees ? 0 : 1]);
    const { confirms, disputes } = n!;
    if (!c.needs_review && confirms >= this.#cfg.VERIFY_CONFIRMS && confirms > disputes) return this.#settle(tx, c, 'verified', awards);
    if (disputes >= this.#cfg.REJECT_DISPUTES && disputes > confirms) return this.#settle(tx, c, 'rejected', awards);
    await pay(tx, awards);
    return 'pending';
  }

  /** Moderators can settle anything pending, and take back a rate that turned out wrong. */
  async decide(id: number, verdict: 'verified' | 'rejected'): Promise<{ status: string }> {
    return this.#locked(id, async (tx, c) => {
      if (c.status === 'pending') return { status: await this.#settle(tx, c, verdict) };
      if (c.status === 'verified' && verdict === 'rejected') {
        const { rows: paid } = await tx.query<{ contributor_id: number; reason: string; delta: number }>(
          `SELECT contributor_id, reason, delta FROM points_ledger WHERE contribution_id = $1 AND reason IN ('submission_verified', 'vote_correct', 'vote_wrong')`, [id]);
        const undo = paid.map((p): Award =>
          ({ contributorId: p.contributor_id, contributionId: id, reason: `undo_${p.reason}`, delta: -p.delta }));
        // Voters judged in good faith: their pay is undone, only the submitter is penalised.
        return { status: await this.#settle(tx, c, 'rejected', undo, false) };
      }
      throw new ApiError(409, 'already_settled', 'This one is already settled.');
    });
  }

  async #settle(tx: Tx, c: Row, status: 'verified' | 'rejected', extra: Award[] = [], payVoters = true): Promise<string> {
    await tx.query('UPDATE contributions SET status = $2, settled_at = now() WHERE id = $1', [c.id, status]);
    if (status === 'verified')
      await tx.query(`UPDATE contributions SET status = 'superseded', settled_at = now() WHERE utility_id = $1 AND period = $2 AND status = 'pending'`, [c.utility_id, c.period]);
    const { rows: votes } = !payVoters ? { rows: [] } : await tx.query<{ contributor_id: number; agrees: boolean }>('SELECT contributor_id, agrees FROM votes WHERE contribution_id = $1', [c.id]);
    await pay(tx, [
      ...extra,
      award(c.contributor_id, c.id, status === 'verified' ? 'submission_verified' : 'submission_rejected'),
      ...votes.map((v) => award(v.contributor_id, c.id, v.agrees === (status === 'verified') ? 'vote_correct' : 'vote_wrong')),
    ]);
    return status;
  }

  async #locked<T>(id: number, fn: (tx: Tx, c: Row) => Promise<T>): Promise<T> {
    return inTx(this.#db, async (tx) => {
      const { rows: [key] } = await tx.query<Row>('SELECT utility_id, period FROM contributions WHERE id = $1', [id]);
      if (!key) throw new ApiError(404, 'not_found', 'That contribution does not exist.');
      await lock(tx, `rate:${key.utility_id}:${key.period}`);
      const { rows: [c] } = await tx.query<Row>('SELECT * FROM contributions WHERE id = $1', [id]); // re-read under the lock
      return fn(tx, c!);
    });
  }
}

