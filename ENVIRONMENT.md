# Environment Variables & Deployment Setup

Phase 1 (Final Production Hardening) removed every hardcoded secret
fallback from `application.properties`. The app now **fails fast at
startup** if a required secret is missing, in every profile - this is
intentional.

## How profiles work

- `SPRING_PROFILES_ACTIVE` selects `application-dev.properties` (default,
  if unset) or `application-prod.properties`.
- Production **must** set `SPRING_PROFILES_ACTIVE=prod` explicitly.

## Required in every environment (no fallback, ever)

| Variable | Used for | Notes |
|---|---|---|
| `JWT_SECRET` | Signing key for access/refresh tokens | Must be ≥32 characters. Generate with e.g. `openssl rand -base64 48`. Rotating it invalidates every existing token immediately. |
| `MAIL_USERNAME` | SMTP auth (OTP emails) | Gmail address sending OTPs. |
| `MAIL_PASSWORD` | SMTP auth (OTP emails) | A Gmail **app password**, not the account password. |
| `DB_PASSWORD` | MySQL connection | |

## Required in production only (`application-prod.properties` has no fallback)

| Variable | Used for | Notes |
|---|---|---|
| `DB_URL` | MySQL JDBC URL | e.g. `jdbc:mysql://<host>:3306/railway_concession_system?useSSL=true&serverTimezone=UTC` |
| `DB_USERNAME` | MySQL user | Use a dedicated app user, not `root`. |

## Optional (sensible defaults everywhere)

| Variable | Default | Notes |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `dev` | Set to `prod` for production. |
| `SERVER_PORT` | `8181` | |
| `JWT_EXPIRATION` | `86400000` (24h, ms) | Access token lifetime. |
| `APP_LOG_LEVEL` | `DEBUG` (dev) / `WARN` (prod) | Application logger level. |
| `MAIL_DEBUG` | `false` | Never enable in production - logs the full SMTP conversation, including the OTP email body. |
| `DB_URL` (dev only) | `jdbc:mysql://localhost:3306/railway_concession_system...` | |
| `DB_USERNAME` (dev only) | `root` | |

## ⚠️ Rotate these immediately

The zip audited in the previous phase had real-looking secrets committed
as fallback defaults in `application.properties`:
- A MySQL password
- A Gmail app password

**If this file (or its git history) was ever pushed anywhere, both
credentials must be rotated** - removing the fallback in this phase does
not undo a prior exposure.

## One-time database migration required by this phase

`Staff` gained a new `role` column (`VARCHAR(20) NOT NULL DEFAULT 'STAFF'`)
to support real ADMIN vs STAFF permissions.

- **Dev** (`ddl-auto=update`): Hibernate adds the column automatically on
  next startup. Nothing to do.
- **Prod** (`ddl-auto=validate`): validate mode never alters the schema, so
  you **must** run this manually against the production database *before*
  deploying this build:

  ```sql
  ALTER TABLE staff ADD COLUMN role VARCHAR(20) NOT NULL DEFAULT 'STAFF';
  ```

  If the column already exists (e.g. you ran this once already), skip it -
  running it twice will error, which is fine, it just means you're already
  migrated.

## Promoting the first ADMIN

There is deliberately no API endpoint or seed data that creates an admin
account - that would itself be a way to smuggle in a privileged account.
Promote an existing staff member directly in the database:

```sql
UPDATE staff SET role = 'ADMIN' WHERE email = 'the-admin-email@example.com';
```

That staff member must log out and back in (or wait for their current
token to be re-validated on the next request - the role is re-checked from
the database on every request, not cached in the token, so this takes
effect immediately without waiting for token expiry).

## Actuator

Only `/actuator/health` and `/actuator/info` exist (every other endpoint is
disabled via `management.endpoints.web.exposure.include`). `/actuator/health`
is reachable without a token and always returns a bare `UP`/`DOWN` for load
balancer / uptime-monitor use; full component detail requires an
authenticated ADMIN token. Everything else under `/actuator/**` requires
ADMIN.
