import { z } from 'zod';

/**
 * Rates are integers in 1/10000 peso. Electric: [per kWh]. Water, the usual water-district schedule:
 * [minimum charge (first 10 m³), then per m³ for 11-20, 21-30, 31-40, 41+].
 */
export type Kind = 'electric' | 'water';
export type Rate = { perKwh: string } | { minimum: string; tiers: string[] };

const UNIT = 10_000;
const money = (min: number, max: number) =>
  z.string().trim().regex(/^\d{1,4}(\.\d{1,4})?$/, 'Use a number like 13.48')
    .transform((s) => { const [whole = '0', frac = ''] = s.split('.'); return Number(whole) * UNIT + Number(frac.padEnd(4, '0')); })
    .refine((v) => v >= min * UNIT && v <= max * UNIT, `Must be between ₱${min} and ₱${max}`);

const Electric = z.strictObject({ perKwh: money(1, 60) }).transform((r) => [r.perKwh]);
const Water = z.strictObject({ minimum: money(20, 2000), tiers: z.array(money(1, 500)).length(4) })
  .refine((r) => r.tiers.every((t, i) => i === 0 || t >= r.tiers[i - 1]!), { path: ['tiers'], message: 'Each bracket must cost the same or more than the one before it' })
  .transform((r) => [r.minimum, ...r.tiers]);

export const parseRate = (kind: Kind, input: unknown): number[] => (kind === 'electric' ? Electric : Water).parse(input);

/** At least 2 decimals, up to 4: 13.48, 13.4812. */
export function format(units: number): string {
  const [whole, frac] = (units / UNIT).toFixed(4).split('.') as [string, string];
  return `${whole}.${frac.slice(0, 2)}${frac.slice(2).replace(/0+$/, '')}`;
}

export function toRate(kind: Kind, amounts: number[]): Rate {
  const [first = 0, ...rest] = amounts;
  return kind === 'electric' ? { perKwh: format(first) } : { minimum: format(first), tiers: rest.map(format) };
}

const within = (a: number[], b: number[], ratio: number) =>
  a.length === b.length && a.every((v, i) => Math.abs(v - b[i]!) <= b[i]! * ratio);

/** Water tariffs are fixed, so must be equal. "Bill total ÷ kWh" shifts slightly with fixed fees: 2% is the same rate. */
export const sameRate = (kind: Kind, a: number[], b: number[]) => within(a, b, kind === 'electric' ? 0.02 : 0);

/** More than 30% away from the last verified rate: a typo or abuse until a moderator says otherwise. */
export const isOutlier = (value: number[], lastVerified: number[] | undefined) => !!lastVerified && !within(value, lastVerified, 0.3);

/** Current YYYY-MM in the Philippines (UTC+8, no DST), moved by whole months. */
export function month(offset = 0, now = new Date()): string {
  const d = new Date(now.getTime() + 8 * 3_600_000);
  return new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth() + offset, 1)).toISOString().slice(0, 7);
}

export const MAX_AGE_MONTHS = 24;
export const Period = z.string().regex(/^\d{4}-(0[1-9]|1[0-2])$/, 'Use YYYY-MM')
  .refine((p) => p <= month(), 'That month has not started yet')
  .refine((p) => p >= month(-MAX_AGE_MONTHS), `Only the last ${MAX_AGE_MONTHS} months are accepted`);
