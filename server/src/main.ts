import { buildApp } from './app.ts';
import { loadConfig } from './config.ts';
import { createDb, migrate } from './db.ts';
import { createExporter, GithubPublisher } from './export.ts';
import { createMailer } from './mail.ts';

const cfg = loadConfig();
const db = createDb(cfg.DATABASE_URL);
await migrate(db);
const { app, auth } = await buildApp(db, cfg, createMailer(cfg));

const runExport = cfg.GITHUB_DATA_REPO ? createExporter(db, new GithubPublisher(cfg)) : undefined;
let running: Promise<void> | undefined;
const tick = () => {
  running ??= (async () => {
    await auth.sweep();
    if (runExport) app.log.info({ export: await runExport() }, 'data export');
  })().catch((e) => app.log.error(e, 'background job failed')).finally(() => { running = undefined; });
};
tick();
const timer = setInterval(tick, cfg.EXPORT_INTERVAL_MIN * 60_000);

for (const signal of ['SIGINT', 'SIGTERM'] as const) process.once(signal, async () => {
  clearInterval(timer);
  await app.close();
  await running;
  await db.end();
});
await app.listen({ port: cfg.PORT, host: cfg.HOST });
