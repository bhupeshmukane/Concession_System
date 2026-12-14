# Post-Hardening Fixes (applied when assembling this build)

This build started from `rcs-phase1-final-hardening-completed.zip` (the
backend JWT/security rewrite) reconciled against `RCS.zip` (the original
tree, used to recover a few files the hardening zip didn't carry over).
While comparing the two and validating the result, a few loose ends from
the JWT migration were found and fixed here:

## Fixed

1. **`.mvn/wrapper/` was missing.** `mvnw` requires
   `.mvn/wrapper/maven-wrapper.properties` to run; the hardening zip didn't
   include it. Restored from the original tree.

2. **Staff document viewers were silently broken by the JWT migration.**
   `ApplicationsManagement.jsx` opened Aadhaar cards / caste certificates
   and fetched the "last certificate" info via raw `fetch()`/`window.open()`
   calls to a hardcoded LAN IP, using cookie-based `credentials: "include"`.
   Since `SecurityConfig` now requires a Bearer token for both `/api/**` and
   `/uploads/**`, and the JWT lives in `localStorage` (not a cookie), these
   calls would 401 with no visible error. Added `services/fileService.js`
   (fetches the file through the authenticated axios instance / a manually
   attached Bearer header, then opens a local blob URL) and
   `applicationService.getLastCertificate()`, and rewired both viewers and
   the application-detail modal to use them.

3. **Staff Excel report download was broken the same way.**
   `ReportsPage.jsx`'s `handleGenerateReport` used a raw
   `fetch(..., { credentials: "include" })` against a relative `/api/...`
   URL - no Authorization header, so it would 401 outside of (and even
   inside) the Vite dev proxy. Rewired to use the shared `api` axios
   instance (which attaches the Bearer token) with `responseType: 'blob'`.
   Also removed a stale, fully commented-out duplicate of this function.

4. **Dead, broken print helpers removed.** `printSingle`/`printBatch` in
   `ApplicationsManagement.jsx` and `printForm`/`printBatch` in
   `StaffDashboard.jsx` were unused (never wired to any button), hardcoded
   to a LAN IP, and sent no auth token. Removed rather than fixed, since
   nothing in the UI calls them; reintroduce properly (via `fileService`)
   if a print button is added back.

5. **Two stale `withCredentials: true` remnants** removed from
   `applicationService.js` - meaningless now that auth is Bearer-token
   based (`SecurityConfig` sets `allowCredentials(false)`).

6. **Frontend error messages silently dropped backend detail.** Every
   `services/*.js` file read only `error.response?.data?.error`, but
   `GlobalExceptionHandler`'s `ErrorResponseDTO` puts the human-readable
   detail in `.message` (`.error` is just the HTTP reason phrase, e.g.
   "Not Found"). Updated all service files to check `.message` first,
   falling back to `.error`, then the generic default.

7. **Orphaned dead code removed.** `hooks/useAuth.js` duplicated
   `contexts/AuthContext.jsx`'s `useAuth` but was never imported anywhere
   (all 13 call sites use the context version). Removed to avoid two
   diverging implementations of the same hook.

## Known pre-existing issue (not fixed here - needs a product decision)

`ApplicationController.getPreviousPasses()` calls
`applicationRepository.findByStudent_IdAndConcessionType(studentId, "PASS")`,
but `ConcessionType` only defines `MONTHLY` and `QUARTERLY` - there is no
`PASS` value. Since the `concessionType` column is `@Enumerated(STRING)`,
this call will throw at runtime (`IllegalArgumentException: No enum
constant ConcessionType.PASS`) every time a student's "previous passes" are
requested. This predates the JWT hardening work (present in the original
`RCS.zip` too), so it was left alone rather than guessed at - it's not
clear whether `ConcessionType` should gain a `PASS` value, whether this
should query a different field, or whether the endpoint is legacy/unused.
