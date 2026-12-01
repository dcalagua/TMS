# Rollback

**The service can be rolled back. The schema cannot.** Everything on this page follows from that
sentence: Render keeps every previous image and can put one back in a minute; Flyway is forward-only,
there are no down-migrations anywhere in this project, and an applied migration is immutable
(CLAUDE.md, ADR-002). So a release is safe to roll back exactly when the *previous* build can run on
the *new* schema — and that is decided when the migration is written, not when the incident happens.

| What went wrong | What you do | Section |
|---|---|---|
| A bad build, no migration in the release | Roll the service back | §1 |
| A bad build that shipped an **additive** migration | Roll the service back; the migration stays | §1, §2 |
| A migration that is wrong (bad constraint, slow index, wrong grant) | Ship a **neutralising** migration forward | §3 |
| A migration that destroyed or corrupted data | Restore (PITR) — not a rollback | `BACKUP_AND_RESTORE.md` §11 |
| A feature misbehaving (messages, AI, GPS) | Turn its switch off — no deploy | `FEATURE_FLAGS.md` §3 |
| The frontend | Amplify → the branch → a previous build → *Redeploy this version* | §4 |

---

## 1. Rolling the backend back (Render)

**Console** (fastest, what to do under pressure): Render → `tms-api-prd` → *Events* (or *Deploys*) →
the last good deploy → **Rollback**. Render builds nothing: it starts the stored image of that deploy,
waits for `/actuator/health/readiness` to answer 200, moves traffic, stops the bad instance.

**Script** (the same action, with the migration check first):

    RENDER_API_KEY=<key> scripts/ops/rollback-render.sh --service <srv-id>                 # dry run
    RENDER_API_KEY=<key> scripts/ops/rollback-render.sh --service <srv-id> --to <dep-id|sha> --execute

The dry run lists the recent deploys, picks the previous one (or `--to`), and prints **the migrations
the target build does not know about** — the list §2 asks you to judge. It never calls the rollback
without `--execute`. *Not run against Render from this repository (no API key here).*

Then, every time:

1. `scripts/ops/verify-deployment.sh --api https://<prd-api-host> --web https://<prd-web-host> --commit <target sha>`
   — fails closed on a wrong commit, a wrong profile, readiness not UP.
2. **Auto-deploy.** The bad commit is still the head of `main`. The next push — or a re-run of its
   checks — deploys it again. Revert the commit on `main` (a `git revert` through a PR, never a force
   push) before re-enabling anything you paused.
3. Record it in the incident log: from which deploy/commit to which, why, who, when.

What Flyway does when the older build starts: it finds migrations in the history that it does not
have, and by default ignores them (*future* migrations; `ignore-migration-patterns` is not set in
`application.yml`). `validate-on-migrate` still verifies every migration the old build **does** have,
so it starts — `BACKUP_AND_RESTORE.md` §9 has the full reasoning for V49/V50. **Starting is not the
same as working**: that is §2.

## 2. Writing migrations that keep rollback possible (expand / contract)

The previous build must be able to run on the new schema for at least one release. Concretely, a
migration in release *N*:

| Allowed in release N | Must wait for release N+1 (once N's code is the floor) |
|---|---|
| `CREATE TABLE`, new nullable column, new column `NOT NULL DEFAULT <x>` | `DROP COLUMN` / `DROP TABLE` of something release N-1 reads or writes |
| New index (`CREATE INDEX` — or `CONCURRENTLY` in its own migration) | `RENAME` of a column or table (do: add new, dual-write, backfill, then drop old) |
| New `CHECK` that every existing *and every N-1-written* row satisfies | A `CHECK`/`NOT NULL` the N-1 code can violate when it writes |
| New enum value in a `CHECK (status IN (...))` | Removing a value N-1 still writes |
| `GRANT` to `tms_app` | `REVOKE` of a verb N-1 uses (V50 did this only after auditing that no build used it) |
| New policy that is *more* permissive for the runtime role than before | A policy that filters rows N-1 expects to see |

Two traps specific to this code base:

- **A new `NOT NULL` column without a default** breaks every `INSERT` of the previous build: its JPA
  entity does not know the column. Rollback then *starts* (Flyway is happy) and fails on the first
  write. Always `DEFAULT`, even if the new code always sets it.
- **A tightened `CHECK`** on a status column (e.g. narrowing `ck_..._status`) does the same for the
  old code's writes. `PersistedEnumConstraintTest` keeps the code and the CHECK aligned for the
  *current* build only.

`scripts/ops/new-migration.sh <name>` writes the next `V<n>__<name>.sql` with these rules in its
header.

## 3. Neutralising a bad migration — forward, never backward

Never edit an applied migration, never delete one, never `flyway repair` in QAS or PRD
(`QAS_DEPLOYMENT_AND_RECOVERY.md` §3). Instead:

    scripts/ops/new-migration.sh --neutralise V<bad> <what_it_undoes>

writes `V<next>__<name>.sql` with the bad migration's statements listed as a checklist, and the usual
inverses:

| The bad migration did | The neutralising migration does |
|---|---|
| `ADD CONSTRAINT ck_x CHECK (...)` too strict | `ALTER TABLE ... DROP CONSTRAINT IF EXISTS ck_x;` then, if needed, the corrected one `NOT VALID` + `VALIDATE` |
| `CREATE INDEX` that locks/slows writes | `DROP INDEX IF EXISTS tms.ix_x;` (and recreate `CONCURRENTLY` in its own migration later) |
| `ADD COLUMN c ... NOT NULL` without default | `ALTER TABLE ... ALTER COLUMN c DROP NOT NULL;` (or `SET DEFAULT`) — never `DROP COLUMN` in the same release |
| `REVOKE` a verb the code needs | `GRANT <verb> ON tms.<t> TO tms_app;` |
| `CREATE POLICY` that hides rows | `DROP POLICY IF EXISTS p_x ON tms.<t>;` + the previous policy |
| A data `UPDATE` that was wrong | An `UPDATE` from the values a backup table kept — **so any data-changing migration must keep the old values** (e.g. `CREATE TABLE tms.<t>_v<n>_backup AS SELECT id, col FROM ...`) — or a PITR restore (§table at the top) |

Ship it like any release: PR into `dev` (CI), promote to `qas`, observe, then `main`. If PRD is down
*because* of the migration, the order is: (1) roll the service back (§1) if the previous build runs on
the new schema, (2) ship the neutralising migration through the normal path, fast-tracked but with CI.

### When a migration fails half-way

PostgreSQL runs DDL inside the migration's transaction, so a failed migration normally leaves **no
change and no history row**: Flyway rolls it back, the new instance never becomes ready, Render keeps
the old one serving. The fix is then a corrected migration with the **same version** — legitimate
only because it never applied anywhere. Check `tms.flyway_schema_history` in **every** environment
first: if QAS applied it successfully and only PRD failed, the version is taken and the fix is a new
version. The exceptions are statements PostgreSQL cannot run in a transaction (`CREATE INDEX
CONCURRENTLY`, `ALTER TYPE ... ADD VALUE` before PG 12): keep each in a migration of its own so that a
failure leaves at most one object to clean up by hand.

## 4. Frontend (Amplify)

Amplify → the app → branch `main` → the list of builds → a previous build → **Redeploy this version**.
It republishes the stored artefact — same `release.json`, same compiled `VITE_*` values. Then
`verify-deployment.sh` (it reads `release.json`). Backend and frontend roll back independently; the
frontend only calls `/api/v1`, which keeps backwards compatibility within a release (`EndpointContractTest`).

## 5. What has and has not been exercised

- **Exercised locally** (`scripts/ops/rehearse-restore.sh`, 2026-11-30): a build booting on a database
  whose schema it did not migrate (restored from a dump) validates, migrates nothing and serves.
- **Not exercised**: a Render rollback, a rollback with `rollback-render.sh --execute`, an Amplify
  redeploy of an older build, a neutralising migration in QAS. The first real one should be done on
  purpose, in QAS, before go-live (roadmap H0-9: "un rollback ensayado").
