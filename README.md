# UtilityWatcher PH

Community app for electricity and water rates in the Philippines. Anyone can become a contributor, add the rate from their bill, check other people's rates, and earn points for the Top contributors list. Verified rates are published to a public GitHub repository that any app or API can read.

![Screens](docs/screens-1.png)
![Screens](docs/screens-2.png)

```mermaid
flowchart LR
  A[Android app] -->|HTTPS| S[API]
  S --> DB[(PostgreSQL)]
  S -->|verified rates only, every 10 min| G[Public GitHub data repo]
  G --> R[Meter Reader app, other apps and APIs]
```

| Folder | What it is |
|---|---|
| `android/` | Kotlin + Jetpack Compose app. `core` is pure Kotlin (money math, API models). |
| `server/` | TypeScript API: Fastify + PostgreSQL, plus the GitHub export. |

## How a rate gets verified

1. A contributor adds a rate for one company and month (+2).
2. Two other people confirm it, by voting or by adding the same rate from their own bill. It becomes **verified**: +10 for the author, +3 for each correct vote.
3. Three disagreements turn it down: −5 for the author. A wrong vote is −1.
4. A value more than 30% away from the last verified rate waits for a moderator, who can also take back a verified rate.

Anyone can add rates on day one. Voting on others opens after 24 hours, which slows down fake accounts. These numbers are settings in `server/.env.example`.

**Electricity** is the bill total ÷ kWh used (within 2% counts as the same rate). **Water** is the standard water-district table: minimum bill for the first 10 m³, then the price per m³ for 11–20, 21–30, 31–40 and 41+.

## Run it on your computer

Needs Node 22.18+ and PostgreSQL. Fill in `DATABASE_URL` and `CODE_PEPPER` in `.env`; without `SMTP_URL`, login codes are printed in the terminal.

```bash
cd server && npm ci && cp .env.example .env
```
```bash
npm run dev
```

The debug app talks to `http://10.0.2.2:3000`, which is your computer as seen from the Android emulator:

```bash
cd android && ./gradlew :app:installDebug
```

## Go live

1. Create an **empty public repository** for the data, for example `utilitywatcher-ph-data`.
2. Create a fine-grained GitHub token for **only that repository** with **Contents: read and write**.
3. Deploy `server/` with its Dockerfile. Set `DATABASE_URL`, `CODE_PEPPER`, `SMTP_URL`, `MAIL_FROM`, `MODERATOR_EMAILS`, `GITHUB_DATA_REPO` and `GITHUB_DATA_TOKEN`; behind Dokploy or Traefik also `TRUST_PROXY=1`. Tables are created on start.
4. Build the app with your API address:

```bash
cd android && ./gradlew :app:assembleRelease -PapiBaseUrl=https://your-api-address
```

The release is signed when `RELEASE_KEYSTORE`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD` are set.

## Use the data

`https://raw.githubusercontent.com/<owner>/<data repo>/main/` followed by `v1/electric.json`, `v1/water.json`, `v1/history/<id>.json` or `csv/rates.csv`. `rates.json` has the same format as the feed the Meter Reader app already reads.

Contributor names are never exported: git history is permanent, so a deleted account could not be removed from it. The ranking is available from the API at `/v1/leaderboard`.

## Good to know

- The water list is a starter set of 51 companies compiled by hand; check names and add more in `server/seed/utilities.csv`. Suggestions from the app are listed for moderators at `GET /v1/utility-suggestions` and are added to that file by hand.
- Rates are residential only. Water companies with different brackets do not fit the form yet.
- Several people working together with old accounts can still verify a wrong rate. Moderators are the backstop.
