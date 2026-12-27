# Donetick Tasks for Kiosk Satellite

A family task board for [Kiosk Satellite](https://github.com/jxlarrea/kiosk-satellite), backed by [Donetick](https://github.com/donetick/donetick).

## What it does

- **Today** opens by default with overdue chores and the rest of the day's tasks. **Agenda** also shows Tomorrow, Later and No due date. Tap a heading to collapse or expand it.
- Choose a person from the sidebar on roomy tablets or the horizontal strip on short and narrow screens. Photos or initials identify each person. The selection carries across tabs and counts reflect the current tab.
- **Everyone** shows all visible chores. **Anyone** shows shared chores without an owner. Complete or skip a chore from either view and choose who gets credit.
- Auto-refreshes every 60 seconds (configurable), with cached-first startup so last-known tasks show instantly while refreshing.
- Kiosk Satellite provides the header, tabs, Refresh action and navigation. The board follows the kiosk's light or dark theme.
- Optional: auto-select a user's tasks from Kiosk's face recognition, with a confirmation prompt before switching.

## Requirements

- Kiosk Satellite 2026.12.29+ (first release with plugin views), Android 7 / API 24+.
- A reachable Donetick server and an API token for the circle you want to display. Grant `chores:read` and `circle:read` if your server supports scoped tokens.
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

If the person, account, member list or task changes while you choose, the board closes the confirmation. A routine refresh with the same task and members preserves your choice. If the server times out, the plugin refreshes the list without repeating the action. Check the task before trying again. **Refresh** only reads data.

## Face recognition filtering (optional)

Off by default. When enabled, Kiosk's face recognition can auto-select a user's tasks.

1. Set up Kiosk Face Recognition via Ground Control + Vision Match, and link each person to a Home Assistant `person` entity.
2. Enable the plugin's automatic-filter toggle.
3. Map each Home Assistant person to a Donetick user in the plugin settings.
4. Optionally adjust **Return to Everyone after person leaves** (default 30s).

A person must be recognized as primary for 3 seconds before anything happens, and switching away from an already-selected user requires a confirmation tap ("Switch tasks?") that expires after 5 seconds. Manual taps always override automatic selection.

This feature only reads identity events already produced by Kiosk. The plugin never touches the camera or stores biometric data. Recognition alone never completes or skips a chore.

## API and security

Reads use `GET /eapi/v1/circle/members` and `GET /eapi/v1/chore`. Complete/Skip use `POST /api/v1/chores/{id}/do` and `/skip` with `X-Impersonate-User-ID`, which requires the token owner to have impersonation rights in the circle.

Auth uses Donetick's `secretkey` header. HTTPS is recommended; TLS certs are validated normally. The last successful snapshot is cached in the host's private plugin data directory (no token, no photos) and is cleared when the server or credentials change.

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
