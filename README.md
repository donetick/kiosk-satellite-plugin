# Donetick Tasks for Kiosk Satellite

A family task board for [Kiosk Satellite](https://github.com/jxlarrea/kiosk-satellite), backed by [Donetick](https://github.com/donetick/donetick).

Choose **Donetick Tasks** for the household board or [**My Space**](#my-space) for the signed-in member’s tasks, points and rewards. Use [Add Task](#quick-add-optional) on the kiosk or [Home Assistant Assist](#voice-task-creation) by voice.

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
- Follow the active Kiosk profile or use optional face recognition to select a person's tasks.

## Requirements

- Kiosk Satellite 2026.12.29+ (first release with plugin views), Android 7 / API 24+.
- A reachable Donetick server and an API token for the circle you want to display. On servers with [scoped tokens](https://github.com/donetick/donetick/blob/develop/internal/auth/scopes.go), grant `chores:read` and `circle:read` for the board. Complete and Skip also need `chores:execute` and permission to act for the chosen member. Grant `chores:write` only if you want Quick Add. See [My Space](#my-space) for optional reward permissions.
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

Open either view with Compass, Quick Controls, a gesture or its view link. The plugin commands below target the family board.

```text
ks://view/donetick/tasks
ks://view/donetick/space
ks://plugin/donetick/show
ks://plugin/donetick/hide
ks://plugin/donetick/toggle
ks://plugin/donetick/refresh
```

Access is controlled per role under **Settings → Users & Roles → Plugin views**. Opening the board wakes the display and dismisses the screensaver (requires `host.control`).

### Open a specific list or chore

Use a [Kiosk view link](https://github.com/jxlarrea/kiosk-satellite-plugins/blob/main/docs/views.md#links-commands-and-permissions) in a gesture or Home Assistant dashboard action. Replace the example numbers with Donetick IDs.

| Link | Destination |
| --- | --- |
| `ks://view/donetick/tasks/family` | Family with the current filter. The other tabs are `today`, `agenda` and `week`. |
| `ks://view/donetick/tasks/member/7` | Member 7 in the current tab |
| `ks://view/donetick/tasks/member/7/week` | Member 7 in Week |
| `ks://view/donetick/tasks/task/42` | Read-only details for open task 42. Use Back to return to the board. |

Links only navigate. A missing member or task leaves the current filter in place.

## Dashboard card

In Kiosk's native dashboard editor, choose **Add card → Information → Donetick Tasks**. Tap the card to open the board. The [native card](https://github.com/jxlarrea/kiosk-satellite-plugins/blob/main/docs/dashboard-cards.md) uses the `dashboard.card` capability to show the open count and up to three chores in due order. Turn off **Show task names** to replace names with numbered labels on that card.

The preview requires a non-guest profile and an enabled board that Kiosk reports as available. Other users see a shortcut without chore data. By default the preview covers all tasks visible to the token owner. With profile filtering enabled, the card shows only the mapped member's chores and hides the preview for unmapped profiles. A manual filter or face match on the board leaves the card unchanged.

**Show task names** affects display only. The plugin still sends the preview titles to the local Kiosk host. The preview clears after a failed refresh or 30 seconds beyond the configured refresh interval.

## Screensaver (optional)

Enable **Offer Today’s tasks screensaver** in the plugin, then select **Today’s tasks (Donetick Tasks)** under **Screensaver → Screensaver mode** or in a schedule. The [native screensaver](https://github.com/jxlarrea/kiosk-satellite-plugins/blob/main/docs/screensavers.md) uses the `screensaver` capability. Kiosk controls when it starts and wakes.

Anyone at the display, including guests, can see the counts for all chores visible to the token owner. The large number includes overdue chores and everything else due before local midnight. The amber arc shows the overdue share. The screensaver ignores the board's person filter, hides names and titles, and replaces stale counts with a sync status.

## Quick Add (optional)

Enable **Allow Quick Add** for non-guest profiles with board access. After a successful refresh, tap **Add Task** in the header or **+** on a narrow display. Enter a name, check the assignee, and tap **Add**. A selected active member is suggested automatically. Tap their avatar to change the assignment or choose **Anyone**. Switching profiles discards the draft.

- **Today** and **Tomorrow** open a time picker. **Custom** lets you choose the date first. Find undated tasks in **Agenda → No due date**.
- **More options** includes a description, priority and daily, weekly or monthly repeats. Repeating tasks need a first due date and time.
- **Allow points in Quick Add** is a separate opt-in. Everyone who can create tasks can then award up to 1,000 points per completion, including on their own tasks. Leave this off on shared kiosks where points unlock rewards.

If the board can’t confirm creation, check **Everyone → Agenda** before adding the task again. Refreshing never resubmits a chore.

## Voice task creation

Import the [Assist blueprint](blueprints/donetick_assist.yaml) into Home Assistant and follow the [setup guide](blueprints/README.md). The automation calls the [Donetick integration](https://github.com/donetick/donetick-hass-integration) directly, so the kiosk can be asleep. Try “Add water the plants to Donetick” or, after mapping a spoken name, “Add feed the cat for Maya due tomorrow to Donetick.” Voice points and kiosk points have separate settings.

## My Space

1. Link each Kiosk profile to its Home Assistant person. In plugin settings, map that person to an active Donetick member using **Home Assistant person to Donetick user**. My Space always follows this mapping, even if board filtering is off.
2. Grant the appropriate Kiosk roles access to **My Space** under **Settings → Users & Roles → Plugin views**. You can grant this independently of the family board. Add My Space to Compass or Quick Controls, or open `ks://view/donetick/space`.
3. Grant `rewards:read` to show the store and individual request history. Tasks work without reward access. Use Donetick 0.1.91 or later for rewards.
4. To accept requests, protect profile switching on the shared display, grant `rewards:redeem` and enable **Allow redemption in My Space**. The token owner must be a Donetick circle admin or manager to request for another member. No approval permission is needed on the kiosk.

Guests and unmapped profiles see setup guidance. Selecting a board filter or opening a link cannot change whose balance is used. Anyone able to switch Kiosk profiles can act as the selected profile. For shared displays, consider keeping approvals enabled in Donetick.

**Available points** are lifetime points less points already redeemed. **Today** counts confirmed completions since local midnight, including shared tasks completed by this member. A pending reward request leaves the balance unchanged until approval. The store asks for confirmation before submitting a request. **My redemptions** shows the latest 10 requests with their status. A pending request prevents a second request for the same reward. If a request times out, check **My redemptions** in Donetick before trying again.

## Complete or skip a chore

For a shared chore like “Water lemon tree”, tap **Complete** in **Everyone** or **Anyone**. Choose an active circle member and tap **Complete as Maya** to confirm for Maya. **Skip** uses the same flow. Choosing a person here keeps the board on the current filter and sends no reassignment request.

In **Everyone** and **Anyone**, the board suggests the mapped profile or a stably recognized member, depending on the filtering mode. It falls back to the current assignee. If no suggestion is available, choose someone before confirming. In a person's own view, confirmation always uses that person.

Only active members returned by Donetick can act. An unknown owner can still appear as “User 42” in the filters. Older cached lists must refresh once before the board can tell which people are active members.

The board shows a checkmark when Donetick confirms completion. If the chore needs approval, the board shows **Awaiting approval** and waits for a completed history entry before crediting points. Skipping a chore leaves daily totals unchanged. The board respects Android's setting to disable animations.

If the person, account, member list or task changes while you choose, the board closes the confirmation. A routine refresh with the same task and members preserves your choice.

## When a refresh fails

If the board can't reach Donetick, it shows **Offline** and keeps the last saved list visible when available. **Sync failed** means the board couldn't load an update. Check the message for details, then tap **Retry**. On a small screen, scroll to the top for the full message.

If a write times out or the response is unclear, the board checks Donetick again. **Retry** and **Refresh** only read data. Check the task's current state before completing or skipping it again.

## Active profile filtering (optional)

1. Link each [Kiosk profile](https://github.com/jxlarrea/kiosk-satellite-plugins/blob/main/docs/ks-api.md#active-user) to a Home Assistant `person` entity.
2. In Donetick plugin settings, map each **Home Assistant person to Donetick user** and enable **Filter board by active Kiosk profile**.

The board follows the mapped member until you select another filter. Your choice lasts through refreshes until the profile changes. Guest and unmapped profiles start on **Everyone**. Switching profiles closes open task details and confirmations. Profile filtering pauses the plugin's own recognition filtering.

Filters are for convenience. A person with board access can select Everyone. Use [Kiosk role permissions](https://github.com/jxlarrea/kiosk-satellite-plugins/blob/main/docs/views.md#links-commands-and-permissions) to control who can open the board.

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

Quick Add uses [`POST /api/v1/chores/`](https://github.com/donetick/donetick/blob/develop/internal/chore/handler.go) as the token owner, without impersonation. The chore is shared with the circle. Selecting a member sets the assignee and leaves the author unchanged.

Daily totals use [`GET /api/v1/chores/history?limit=2&members=true`](https://github.com/donetick/donetick/blob/develop/internal/chore/handler.go). The server [filters recent updates](https://github.com/donetick/donetick/blob/develop/internal/chore/repo/repository.go). The board checks the actual completion time in the display’s time zone and counts each [completed history entry](https://github.com/donetick/donetick/blob/develop/internal/chore/model/model.go) once. Repeated completions count separately. Skips and pending approvals earn no credit here. If history is unavailable, the board hides the totals and keeps the task list usable.

My Space uses the [reward API](https://github.com/donetick/donetick/blob/v0.1.91/internal/reward/handler.go) to read `GET /api/v1/rewards` and `GET /api/v1/rewards/redemptions` while open. It filters history by member, rechecks the catalog, pending requests and member balance before a confirmed request, and sends the mapped `userId` to `POST /api/v1/rewards/{id}/redeem`. Donetick checks affordability and handles approvals. Balances, reward data and redemption history stay out of the disk cache.

Auth uses Donetick's `secretkey` header. Use HTTPS when possible. The plugin validates TLS certificates and caches the last successful task list in the host's private plugin data directory. It clears the cache when the server or credentials change. Tokens, photos, instructions and subtasks stay out of the cache. Extra task details appear after a successful refresh.

## Development

See the [roadmap](roadmap.md) for the changes in this release and verification steps.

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

Commit the version bump and push the release commit and matching tag (for example, `v0.4.0`). Publish a GitHub release for that tag to trigger [the release workflow](.github/workflows/build.yml). It runs the tests, builds the plugin and attaches the ZIP, checksum and manifest.

## License

Apache-2.0. `sdk/` and the packaging tools come from the [Kiosk Satellite Community SDK](https://github.com/jxlarrea/kiosk-satellite-plugins).
