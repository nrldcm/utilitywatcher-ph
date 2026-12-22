import type { Config } from './config.ts';
import type { Db } from './db.ts';
import { format, type Kind, MAX_AGE_MONTHS, month, toRate } from './rates.ts';

type Row = { id: string; kind: Kind; code: string | null; name: string; region: string; area: string; period: string; amounts: number[]; people: number; settled_at: Date };

/**
 * The public dataset. Verified rates only, and no contributor names: git history is permanent, so a deleted
 * account could never be removed from it. Output is deterministic: same data, same bytes, no commit.
 */
export async function buildFiles(db: Db): Promise<Map<string, string>> {
  const { rows } = await db.query<Row>(
    `SELECT u.*, c.period, c.amounts, 1 + c.confirms AS people, c.settled_at
     FROM contributions c JOIN utilities u ON u.id = c.utility_id WHERE c.status = 'verified' ORDER BY u.kind, u.id, c.period DESC`);
  const updated = rows.reduce<string | null>((m, r) => { const d = r.settled_at.toISOString(); return !m || d > m ? d : m; }, null);
  const files = new Map<string, string>();
  const json = (path: string, v: unknown) => files.set(path, JSON.stringify(v, null, 2) + '\n');

  const byUtility = Map.groupBy(rows, (r) => r.id);
  const entry = (r: Row) => ({ period: r.period, ...toRate(r.kind, r.amounts), contributors: r.people });
  for (const kind of ['electric', 'water'] as const) {
    const latest = [...byUtility.values()].map((h) => h[0]!).filter((r) => r.kind === kind);
    json(`v1/${kind}.json`, { schema: 1, updated, currency: 'PHP', unit: kind === 'electric' ? 'kWh' : 'm3',
      rates: latest.map((r) => ({ id: r.id, code: r.code, name: r.name, region: r.region, area: r.area, ...entry(r) })) });
  }
  for (const [id, h] of byUtility) {
    const u = h[0]!;
    json(`v1/history/${id}.json`, { schema: 1, id, kind: u.kind, code: u.code, name: u.name, region: u.region, area: u.area, rates: h.map(entry) });
  }

  // Same format as meter-reader-releases/rates.json, which only accepts the last 12 months.
  const cutoff = month(-Math.min(12, MAX_AGE_MONTHS));
  json('rates.json', { schema: 1, updated: updated?.slice(0, 10) ?? null,
    rates: [...byUtility.values()].map((h) => h[0]!).filter((r) => r.kind === 'electric' && r.code && r.period >= cutoff)
      .map((r) => ({ code: r.code, period: r.period, perKwh: format(r.amounts[0]!), source: `UtilityWatcher PH community (${r.people} ${r.people === 1 ? 'contributor' : 'contributors'})` })) });

  const q = (s: string | null) => `"${(s ?? '').replaceAll('"', '""')}"`;
  files.set('csv/rates.csv', ['kind,id,name,region,period,per_kwh,water_minimum,water_11_20,water_21_30,water_31_40,water_41_up,contributors',
    ...rows.map((r) => [r.kind, r.id, q(r.name), q(r.region), r.period, ...(r.kind === 'electric' ? [format(r.amounts[0]!), '', '', '', '', ''] : ['', ...r.amounts.map(format)]), r.people].join(','))].join('\n') + '\n');
  return files;
}

const README = `# UtilityWatcher PH: open data

Electricity and water rates in the Philippines, added and checked by the community. Updated automatically; edits here are overwritten.

| File | Contents |
|---|---|
| \`v1/electric.json\` | Latest verified rate per electric utility (PHP per kWh, bill total / kWh) |
| \`v1/water.json\` | Latest verified rate per water utility (minimum charge for the first 10 m3, then per m3 for 11-20, 21-30, 31-40, 41+) |
| \`v1/history/<id>.json\` | All verified months of one utility |
| \`csv/rates.csv\` | Everything, for spreadsheets |
| \`rates.json\` | Feed for the Meter Reader app |

Amounts are strings so no precision is lost. Community data: check your own bill before relying on it.
`;

/** One atomic commit through the Git Data API, only when a file really changed. */
export class GithubPublisher {
  readonly #repo: string; readonly #branch: string; readonly #token: string; readonly #fetch: typeof fetch;
  constructor(cfg: Pick<Config, 'GITHUB_DATA_REPO' | 'GITHUB_DATA_BRANCH' | 'GITHUB_DATA_TOKEN'>, fetcher: typeof fetch = fetch) {
    if (!cfg.GITHUB_DATA_REPO || !cfg.GITHUB_DATA_TOKEN) throw new Error('GitHub export is not configured');
    this.#repo = cfg.GITHUB_DATA_REPO; this.#branch = cfg.GITHUB_DATA_BRANCH; this.#token = cfg.GITHUB_DATA_TOKEN; this.#fetch = fetcher;
  }

  async #api(method: string, path: string, body?: unknown): Promise<{ status: number; data: any }> {
    const res = await this.#fetch(`https://api.github.com/repos/${this.#repo}/${path}`, {
      method, signal: AbortSignal.timeout(30_000),
      headers: { Authorization: `Bearer ${this.#token}`, Accept: 'application/vnd.github+json', 'X-GitHub-Api-Version': '2022-11-28', 'User-Agent': 'utilitywatcher-export', 'Content-Type': 'application/json' },
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    });
    const data: any = await res.json().catch(() => null);
    if (!res.ok && !(method === 'GET' && (res.status === 404 || res.status === 409)))
      throw new Error(`GitHub ${method} ${path}: ${res.status} ${data?.message ?? ''}`);
    return { status: res.status, data };
  }

  async publish(files: Map<string, string>): Promise<'committed' | 'unchanged'> {
    let ref = await this.#api('GET', `git/ref/heads/${this.#branch}`);
    if (ref.status !== 200) { // brand-new empty repository: the Git Data API needs a first commit
      await this.#api('PUT', 'contents/README.md', { message: 'Start the dataset', content: Buffer.from(README).toString('base64'), branch: this.#branch });
      ref = await this.#api('GET', `git/ref/heads/${this.#branch}`);
      if (ref.status !== 200) throw new Error(`Branch ${this.#branch} not found in ${this.#repo}`);
    }
    const parent: string = ref.data.object.sha;
    const baseTree: string = (await this.#api('GET', `git/commits/${parent}`)).data.tree.sha;
    const current = await this.#api('GET', `git/trees/${baseTree}?recursive=1`);
    // A rate taken back by a moderator can empty a history file: remove it, keep files we do not own.
    const stale = (current.data.tree as { path: string; type: string }[])
      .filter((t) => t.type === 'blob' && t.path.startsWith('v1/history/') && !files.has(t.path));
    const tree = await this.#api('POST', 'git/trees', {
      base_tree: baseTree,
      tree: [
        ...[...files].map(([path, content]) => ({ path, mode: '100644', type: 'blob', content })),
        ...stale.map((t) => ({ path: t.path, mode: '100644', type: 'blob', sha: null })),
      ],
    });
    if (tree.data.sha === baseTree) return 'unchanged';
    const commit = await this.#api('POST', 'git/commits', { message: 'Update community rates', tree: tree.data.sha, parents: [parent] });
    await this.#api('PATCH', `git/refs/heads/${this.#branch}`, { sha: commit.data.sha, force: false });
    return 'committed';
  }
}

/** Skips GitHub entirely while the data is the same, and lets only one server instance publish at a time. */
export function createExporter(db: Db, publisher: GithubPublisher) {
  let last = '';
  return async (): Promise<string> => {
    const files = await buildFiles(db);
    const key = JSON.stringify([...files]);
    if (key === last) return 'unchanged';
    const client = await db.connect();
    try {
      const { rows: [l] } = await client.query<{ ok: boolean }>(`SELECT pg_try_advisory_lock(hashtextextended('export', 0)) AS ok`);
      if (!l!.ok) return 'busy';
      try {
        const result = await publisher.publish(files);
        last = key;
        return result;
      } finally {
        await client.query(`SELECT pg_advisory_unlock(hashtextextended('export', 0))`);
      }
    } finally {
      client.release();
    }
  };
}
