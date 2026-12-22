import type { Tx } from './db.ts';

/** Being right pays far more than being active; being wrong costs. */
export const POINTS = {
  submitted: 2,        // immediately, for every contribution
  submission_verified: 10,
  submission_rejected: -5,
  vote_correct: 3,
  vote_wrong: -1,
} as const;

export type Award = { contributorId: number; contributionId: number; reason: keyof typeof POINTS | `undo_${string}`; delta: number };

export const award = (contributorId: number, contributionId: number, reason: keyof typeof POINTS): Award =>
  ({ contributorId, contributionId, reason, delta: POINTS[reason] });

/**
 * Writes the ledger and the running totals together. Call once per transaction: totals are locked in id
 * order, so two transactions paying the same people cannot deadlock.
 */
export async function pay(tx: Tx, awards: Award[]): Promise<void> {
  if (!awards.length) return;
  const { rows } = await tx.query<{ contributor_id: number; delta: number }>(
    `INSERT INTO points_ledger (contributor_id, contribution_id, reason, delta)
     SELECT * FROM unnest($1::bigint[], $2::bigint[], $3::text[], $4::int[])
     ON CONFLICT DO NOTHING RETURNING contributor_id, delta`,
    [awards.map((a) => a.contributorId), awards.map((a) => a.contributionId), awards.map((a) => a.reason), awards.map((a) => a.delta)],
  );
  const totals = new Map<number, number>();
  for (const r of rows) totals.set(r.contributor_id, (totals.get(r.contributor_id) ?? 0) + r.delta);
  const ids = [...totals.keys()].sort((a, b) => a - b);
  await tx.query('SELECT 1 FROM contributors WHERE id = ANY($1::bigint[]) ORDER BY id FOR NO KEY UPDATE', [ids]);
  await tx.query(
    `UPDATE contributors c SET points = c.points + t.delta
     FROM unnest($1::bigint[], $2::int[]) AS t(id, delta) WHERE c.id = t.id`,
    [ids, ids.map((id) => totals.get(id))],
  );
}
