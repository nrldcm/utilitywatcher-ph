import { z } from 'zod';

const flag = z.string().trim().min(1);
const Env = z
  .object({
    NODE_ENV: z.string().default('development'),
    PORT: z.coerce.number().int().default(3000),
    HOST: z.string().default('0.0.0.0'),
    DATABASE_URL: flag,
    /** Keys the HMAC of login codes: 6 digits are brute-forceable from a leaked database without it. */
    CODE_PEPPER: z.string().min(32),
    /** Number of reverse proxies in front (Dokploy/Traefik = 1). 0 when exposed directly. */
    TRUST_PROXY: z.coerce.number().int().min(0).default(0),
    MODERATOR_EMAILS: z.string().default(''),
    SMTP_URL: z.string().optional(),
    MAIL_FROM: z.string().default('UtilityWatcher PH <no-reply@localhost>'),
    VERIFY_CONFIRMS: z.coerce.number().int().min(1).default(2),
    REJECT_DISPUTES: z.coerce.number().int().min(1).default(3),
    VOTE_MIN_AGE_HOURS: z.coerce.number().min(0).default(24),
    DAILY_SUBMISSIONS: z.coerce.number().int().min(1).default(10),
    GITHUB_DATA_REPO: z.string().regex(/^[\w.-]+\/[\w.-]+$/).optional(),
    GITHUB_DATA_BRANCH: z.string().default('main'),
    GITHUB_DATA_TOKEN: z.string().optional(),
    EXPORT_INTERVAL_MIN: z.coerce.number().min(1).default(10),
  })
  .refine((e) => e.NODE_ENV !== 'production' || e.SMTP_URL, 'SMTP_URL is required in production (login codes are emailed)')
  .refine((e) => !e.GITHUB_DATA_REPO === !e.GITHUB_DATA_TOKEN, 'Set both GITHUB_DATA_REPO and GITHUB_DATA_TOKEN, or neither');

export type Config = z.infer<typeof Env>;

export function loadConfig(env: NodeJS.ProcessEnv = process.env): Config {
  // An empty value in a .env file means "not set".
  const parsed = Env.safeParse(Object.fromEntries(Object.entries(env).filter(([, v]) => v !== '')));
  if (!parsed.success) throw new Error('Invalid configuration:\n' + z.prettifyError(parsed.error));
  return parsed.data;
}
