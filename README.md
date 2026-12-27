# Donetick Tasks for Kiosk Satellite

A family task board for [Kiosk Satellite](https://github.com/jxlarrea/kiosk-satellite), backed by [Donetick](https://github.com/donetick/donetick).

## What it does

| Tab | What you'll see |
| --- | --- |
| **Today** | Overdue chores and everything else due before local midnight. The board opens here. |
| **Agenda** | All open chores, including Tomorrow, Later and No due date. Tap a heading to collapse or expand it. |
| **Family** | Today's list grouped by current owner. In **Everyone**, shared chores come first, then each person with work left. Swipe across the columns on a tablet or scroll through the groups on a smaller display. |
| **Week** | The next seven days starting today. Tap a date to see its chores. Each recurring chore appears only on its next confirmed due date. |

- Select a person by photo or initials in the sidebar or horizontal strip. The selection carries across tabs. **Everyone** shows all visible chores in that tab. **Anyone** shows shared chores without an owner.
- Tasks due within the next hour today show a countdown. Rows show one extra detail when available, prioritizing subtask progress, then points, then the repeat schedule.
- Tap a task name to see the full title, exact local due time and any instructions, subtasks, repeat schedule or point value. Subtasks are read-only. Use **Back** to return to your place in the list.
- **Today** and **Family** show completions since local midnight and any points recorded for them. Select a person to see what they completed, even if someone else owned the chore. **Anyone** has no personal total.
- The board opens with the last saved list and refreshes quietly every 60 seconds by default. **Saved** shows the age of the cached list. **Updated** shows when the last successful refresh finished.
- Kiosk Satellite provides the header, tabs, Refresh action and navigation. The board follows the kiosk's light or dark theme.
- Kiosk's optional face recognition can select a person's tasks and ask before switching to another person.

## Requirements

- Kiosk Satellite 2026.12.29+ (first release with plugin views), Android 7 / API 24+.
- A reachable Donetick server and an API token for the circle you want to display. On servers with [scoped tokens](https://github.com/donetick/donetick/blob/develop/internal/auth/scopes.go), grant `chores:read` and `circle:read` for the board. Complete and Skip also need `chores:execute` and permission to act for the chosen member.
- Donetick's circle-members endpoint currently requires Plus access. A 403 usually means missing Plus, missing scopes, or the wrong circle.

Only chores visible to the token's owner are returned — a token doesn't bypass Donetick's privacy rules.

## Install

**Recommended:** search **Donetick Tasks** in **Settings → Plugin Manager → Browse plugins**, or use the button below.

[![Install in Kiosk Satellite](https://kiosksatellite.com/img/badges/plugin-add.svg)](https://kiosksatellite.com/redirect/plugin/?repository=donetick/kiosk-satellite-plugin)

**Manual:** Settings → Plugin Manager → enable **Enable Plugins** → **Add plugin** → paste `https://github.com/donetick/kiosk-satellite-plugin` → **Preview** → **Trust and install**.

For local builds, see [Development](#development), then use **Plugin Manager → Developer Tools → Install from ZIP**.

### Configure

1. Open plugin settings: set the **Donetick URL** (defaults to `https://api.donetick.com`; for self-hosting, your server origin without `/eapi/v1`), paste your **API token**, and set a **refresh interval** (30–3600s).
2. Enable the plugin. Use **Show Donetick tasks** to reopen the board.

The board is a full-screen plugin view, accessible via the Compass, a Quick Controls tile, a gesture, or:

```text
ks://view/donetick/tasks
ks://plugin/donetick/show
ks://plugin/donetick/hide
ks://plugin/donetick/toggle
ks://plugin/donetick/refresh
```

Access is controlled per role under **Settings → Users & Roles → Plugin views**. Opening the board wakes the display and dismisses the screensaver (requires `host.control`).

## Complete or skip a chore

For a shared chore like “Water lemon tree”, tap **Complete** in **Everyone** or **Anyone**. Choose an active circle member and tap **Complete as Maya** to confirm for Maya. **Skip** uses the same flow. Choosing a person here keeps the board on the current filter and sends no reassignment request.

In **Everyone** and **Anyone**, the board suggests a recognized member when recognition is enabled and stable, then falls back to the current assignee. If neither is available, choose someone before confirming. In a person's own view, confirmation always uses that person.

Only active members returned by Donetick can act. An unknown owner can still appear as “User 42” in the filters. Older cached lists must refresh once before the board can tell which people are active members.

The board shows a checkmark when Donetick confirms completion. If the chore needs approval, the board shows **Awaiting approval** and waits for a completed history entry before crediting points. Skipping a chore leaves daily totals unchanged. The board respects Android's setting to disable animations.

If the person, account, member list or task changes while you choose, the board closes the confirmation. A routine refresh with the same task and members preserves your choice.

## When a refresh fails

If the board can't reach Donetick, it shows **Offline** and keeps the last saved list visible when available. **Sync failed** means the board couldn't load an update. Check the message for details, then tap **Retry**. On a small screen, scroll to the top for the full message.

If a write times out or the response is unclear, the board checks Donetick again. **Retry** and **Refresh** only read data. Check the task's current state before completing or skipping it again.

## Face recognition filtering (optional)

Off by default. When enabled, Kiosk's face recognition can auto-select a user's tasks.

1. Set up Kiosk Face Recognition via Ground Control + Vision Match, and link each person to a Home Assistant `person` entity.
2. Enable the plugin's automatic-filter toggle.
3. Map each Home Assistant person to a Donetick user in the plugin settings.
4. Optionally adjust **Return to Everyone after person leaves** (default 30s).

A person must be recognized as primary for 3 seconds before anything happens, and switching away from an already-selected user requires a confirmation tap ("Switch tasks?") that expires after 5 seconds. Manual taps always override automatic selection.

This feature only reads identity events already produced by Kiosk. The plugin never touches the camera or stores biometric data. Recognition alone never completes or skips a chore.

## API and security

The board reads `GET /eapi/v1/circle/members` and [`GET /eapi/v1/chore?includeSubtasks=true`](https://github.com/donetick/donetick/blob/develop/internal/chore/api.go). Complete and Skip use `POST /api/v1/chores/{id}/do` and `/skip` with `X-Impersonate-User-ID`, which requires the token owner to have impersonation rights in the circle.

Daily totals use [`GET /api/v1/chores/history?limit=2&members=true`](https://github.com/donetick/donetick/blob/develop/internal/chore/handler.go). The server [filters recent updates](https://github.com/donetick/donetick/blob/develop/internal/chore/repo/repository.go). The board checks the actual completion time in the display’s time zone and counts each [completed history entry](https://github.com/donetick/donetick/blob/develop/internal/chore/model/model.go) once. Repeated completions count separately. Skips and pending approvals earn no credit here. If history is unavailable, the board hides the totals and keeps the task list usable.

Auth uses Donetick's `secretkey` header. Use HTTPS when possible. The plugin validates TLS certificates and caches the last successful task list in the host's private plugin data directory. It clears the cache when the server or credentials change. Tokens, photos, instructions and subtasks stay out of the cache. Extra task details appear after a successful refresh.

## Development

See the [roadmap](roadmap.md) for the planned changes and verification steps.

Requires Python 3, JDK 17+, and the Android SDK (platform 35 + build-tools). No Gradle install needed.

```sh
export ANDROID_HOME="$HOME/Library/Android/sdk"
python3 tools/test.py
python3 tools/build.py --android-platform 35
```

Output lands in `dist/`: the installable ZIP, release manifest, and checksum.

### Releases

```sh
python3 tools/bump_version.py patch   # 0.1.2 -> 0.1.3
python3 tools/bump_version.py minor   # 0.1.2 -> 0.2.0
python3 tools/bump_version.py major   # 0.1.2 -> 1.0.0
```

Push a version tag (`v0.1.0`) to trigger `.github/workflows/build.yml`, which tests, builds, and attaches release assets automatically.

## License

Apache-2.0. `sdk/` and the packaging tools come from the [Kiosk Satellite Community SDK](https://github.com/jxlarrea/kiosk-satellite-plugins).
