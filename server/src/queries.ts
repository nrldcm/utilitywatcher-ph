import type { Queryable } from './db.ts';
import { type Kind, toRate } from './rates.ts';

const VERIFIED_BY = `(1 + c.confirms)`; // the submitter plus everyone who confirmed

export async function listUtilities(db: Queryable) {
  const { rows } = await db.query<{ id: string; kind: Kind; code: string | null; name: string; region: string; area: string; period: string | null; amounts: number[] | null; people: number | null; pending: number }>(
    `SELECT u.*, l.period, l.amounts, l.people, coalesce(p.n, 0) AS pending
     FROM utilities u
     LEFT JOIN (SELECT DISTINCT ON (c.utility_id) c.utility_id, c.period, c.amounts, ${VERIFIED_BY} AS people
                FROM contributions c WHERE c.status = 'verified' ORDER BY c.utility_id, c.period DESC) l ON l.utility_id = u.id
     LEFT JOIN (SELECT utility_id, count(*)::int AS n FROM contributions WHERE status = 'pending' GROUP BY 1) p ON p.utility_id = u.id
     ORDER BY u.kind, u.name`);
  return rows.map(({ period, amounts, people, ...u }) => ({ ...u, latest: amounts ? { period, rate: toRate(u.kind, amounts), people } : null }));
}

export async function history(db: Queryable, utilityId: string) {
  const { rows } = await db.query<{ kind: Kind; period: string; amounts: number[]; people: number }>(
    `SELECT u.kind, c.period, c.amounts, ${VERIFIED_BY} AS people FROM contributions c JOIN utilities u ON u.id = c.utility_id
     WHERE c.utility_id = $1 AND c.status = 'verified' ORDER BY c.period DESC LIMIT 60`, [utilityId]);
  return rows.map((r) => ({ period: r.period, rate: toRate(r.kind, r.amounts), people: r.people }));
}

type ContributionRow = { id: number; utilityId: string; utilityName: string; kind: Kind; period: string; amounts: number[]; source: string; sourceUrl: string | null; status: string; needsReview: boolean; confirms: number; disputes: number; by: string; createdAt: Date };
const CONTRIBUTION = `SELECT c.id, c.utility_id AS "utilityId", u.name AS "utilityName", u.kind, c.period, c.amounts, c.source, c.source_url AS "sourceUrl",
    c.status, c.needs_review AS "needsReview", c.confirms, c.disputes, b.display_name AS "by", c.created_at AS "createdAt"
  FROM contributions c JOIN utilities u ON u.id = c.utility_id JOIN contributors b ON b.id = c.contributor_id`;
const shape = ({ amounts, ...c }: ContributionRow) => ({ ...c, rate: toRate(c.kind, amounts) });

/** Oldest first, without the caller's own rates and the ones they already checked. */
export async function reviewQueue(db: Queryable, userId: number, after: number, limit: number) {
  const { rows } = await db.query<ContributionRow>(
    `${CONTRIBUTION} WHERE c.status = 'pending' AND c.id > $2 AND c.contributor_id <> $1
       AND NOT EXISTS (SELECT 1 FROM votes v WHERE v.contribution_id = c.id AND v.contributor_id = $1)
     ORDER BY c.id LIMIT $3`, [userId, after, limit]);
  return { items: rows.map(shape), next: rows.length === limit ? rows.at(-1)!.id : null };
}

export async function myContributions(db: Queryable, userId: number, before: number | undefined, limit: number) {
  const { rows } = await db.query<ContributionRow>(
    `${CONTRIBUTION} WHERE c.contributor_id = $1 AND ($2::bigint IS NULL OR c.id < $2) ORDER BY c.id DESC LIMIT $3`, [userId, before ?? null, limit]);
  return { items: rows.map(shape), next: rows.length === limit ? rows.at(-1)!.id : null };
}

export type Leader = { rank: number; id: number; name: string; points: number; verified: number };

export async function leaderboard(db: Queryable, span: 'month' | 'all', meId: number | undefined) {
  // Only people with points are ranked; ties share a rank.
  const scores = span === 'all'
    ? 'SELECT id, points FROM contributors WHERE deleted_at IS NULL AND points > 0'
    : `SELECT l.contributor_id AS id, sum(l.delta)::int AS points FROM points_ledger l JOIN contributors c ON c.id = l.contributor_id AND c.deleted_at IS NULL
       WHERE l.created_at >= date_trunc('month', now() AT TIME ZONE 'Asia/Manila') AT TIME ZONE 'Asia/Manila'
       GROUP BY 1 HAVING sum(l.delta) > 0`;
  const { rows } = await db.query<Leader>(
    `WITH ranked AS (SELECT id, points, rank() OVER (ORDER BY points DESC)::int AS rank, row_number() OVER (ORDER BY points DESC, id) AS n FROM (${scores}) s)
     SELECT r.rank, r.id, c.display_name AS name, r.points,
       (SELECT count(*)::int FROM contributions x WHERE x.contributor_id = r.id AND x.status = 'verified') AS verified
     FROM ranked r JOIN contributors c ON c.id = r.id WHERE r.n <= 50 OR r.id = $1 ORDER BY r.n`, [meId ?? null]);
  return { top: rows.slice(0, 50), me: rows.find((r) => r.id === meId) ?? null };
}
