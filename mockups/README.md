# Mockups

Every new or reworked screen gets a clickable mockup first, and is built only once the mockup is
approved. Each one lives in its own folder:

```
mockups/<name>/
  index.html       the clickable mockup (open it in a browser)
  *.css, app.js    its stylesheet and script
  screenshots/     what it looks like
  mockup.json      where it's published, whether it's approved, and what code it stands for
```

`mockup.json`:

| Field | Meaning |
| --- | --- |
| `artifact` | Link to the published mockup (empty if it has none) |
| `status` | `draft`, `approved` or `superseded` |
| `approved` | Date it was approved (YYYY-MM-DD) |
| `version`, `commit` | The release and commit the approval applies to |
| `sources` | The app files that build these screens |
| `notes` | Decisions taken while reviewing it |

`./scripts/mockup-status.sh` checks them all:

- **current**: approved, and none of its `sources` changed since `commit`
- **stale**: approved, but its sources changed since; look at the mockup again, then update `commit`
  (or make a new version)
- **superseded**: replaced by a newer mockup
- **draft**: not approved yet; don't build it
- **missing link**: no `artifact` link

`--json` prints the same as JSON. The script exits with 1 if an approved mockup is stale; CI shows
that as a warning, and `./scripts/status.sh` shows the summary.

| Mockup | What it covers |
| --- | --- |
| [tv-launcher](tv-launcher/) | Every TV screen up to 0.2.3: home modes, settings, setup, profiles, files, network, browser, phone, backups and sync |
