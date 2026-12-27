# Working on Donetick Tasks

Read [README.md](README.md) for current behavior and [roadmap.md](roadmap.md) for prior testing and open device checks. This is a native Android plugin for Kiosk Satellite. Keep Java 8 source compatibility and Android API 24 support. Check host APIs against the bundled `sdk/src/`.

## Where to make changes

Plugin code lives in `src/com/donetick/kiosk/`.

| Change | Start here |
| --- | --- |
| Settings, capabilities, tabs, commands | `kiosk-satellite-plugin.json` and `DonetickPlugin.java` |
| Board layout, filters, dates, totals | `TaskBoard.java`, `AgendaGroups.java`, `DailyProgress.java` |
| API, parsing, offline data | `DonetickClient.java`, `TaskData.java`, `TaskCache.java` |
| Complete, skip, create | `TaskAction.java`, `TaskConfirmation.java`, `QuickAdd.java`, `QuickAddDialog.java` |
| Personal tasks and rewards | `SpaceController.java`, `SpaceState.java`, `MySpaceView.java`, `Rewards.java`, `RewardStore.java`, `RewardConfirmation.java` |
| Voice commands | `blueprints/donetick_assist.yaml` and `blueprints/test_assist.py` |
| Profiles, recognition, deep links | `FaceFocus.java`, `FaceSwitch.java`, `BoardLink.java` |
| Dashboard and screensaver | `DashboardCard.java`, `assets/cards/chores.json`, `TaskScreensaver.java` |

## Adding or removing a feature

- Keep manifest keys and runtime handlers in sync. Preserve saved settings and existing links where possible. On removal, check for unused capabilities, assets, subscriptions and callbacks. Clean up on reconfiguration and shutdown.
- Keep network work off the UI thread. Discard results from old sessions. Kiosk owns the header, navigation and role permissions. Person filters only change what the board displays.
- My Space follows only the active profile mapping. Never let a board filter, link or recognition suggestion choose who spends points. Test with `tests/RewardsTest.java`.
- Require explicit confirmation for writes. Links and recognition only navigate or filter. After an uncertain write, refresh without repeating it. Keep tokens out of logs and caches.
- Update the README and relevant tests in `tests/DonetickTest.java` and `tests/test_manifest.py`.

## Verification

Use Python 3, JDK 17+ and the Android SDK with platform 35 and build tools. Set `ANDROID_HOME` to the SDK directory. Run from the repo root.

```sh
python3 tools/test.py
python3 tools/build.py --android-platform 35
git diff --check
```

For voice changes, run `uv run blueprints/test_assist.py`. For UI changes, check narrow and wide layouts, both themes and profile switches with sample data. Report emulator and live-device coverage separately. Keep generated `dist/` files out of commits. Follow [the release steps](README.md#releases) only when a release is requested.
