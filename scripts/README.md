# Dev-only scripts

Everything in this folder is a local-development convenience tool for
running on a Windows dev machine. **None of these should be copied to a
production server.**

- `server_manager.py` - starts/stops the backend + Vite dev server locally.
- `delete_old_uploads.py` - a manual cleanup script for a developer's local
  `uploads/` folder. In production, document and schedule this (or an
  equivalent retention job) deliberately as an ops task instead of running
  it ad hoc - it permanently deletes files older than 45 days with no
  confirmation step, which is fine for a personal dev environment and
  risky for a production one without a backup/retention policy behind it.
