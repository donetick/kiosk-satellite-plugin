# Donetick for Kiosk Satellite

The wall display should answer three questions at a glance. What needs doing today? Whose turn is it? How do I mark it done?

## How we work

Work through sections 1–5 in order. Give each numbered item to a fresh agent and finish reviewing it before starting the next one. At the end of each section, run the checks below, update this file and pause. The maintainer commits and pushes, then says when to continue. Leave version bumps and tags to the release step.

A checked item means the implementation and automated checks are complete. Record any outstanding device or server checks at the section checkpoint. The proposed release themes are **0.4** for the board and shared actions, **0.5** for family features and **0.6** for home integration. These are planning targets.

## 1. Redesign the board

- [x] **1.1 Native header and task views.** Let Kiosk draw the title, Refresh and Close. Open on Today with overdue tasks and everything due before the next local midnight. Keep all five date groups in Agenda, including undated tasks. Preserve the person filter between tabs and count only tasks in the current tab.
- [x] **1.2 Family filters.** Put photos or initials, names and remaining counts in a scrollable sidebar on roomy tablets. Use a horizontal strip on short and narrow displays. Keep the selected person visible after a tap, recognition, rotation or a theme change.
- [x] **1.3 Task rows.** Give task names the most space. Use neutral Kiosk surfaces, quieter owner and due-time text, and a clear overdue cue. Give Complete one prominent touch target and keep Skip available as a secondary action. Retain confirmation and existing write permissions until section 2.

**Checkpoint reached.** Automated checks cover the manifest, tab counts, empty states, date boundaries and layout selection. An Android 15 emulator with a sample host exercised tablet, short and narrow layouts, long names, a large household, light and dark themes, a simulated recognized user, section folding and both confirmation dialogs. Live Kiosk header and Compass behavior, actual recognition and writes to a Donetick server still need integration testing. Pause for commit and push before section 2.

## 2. Complete tasks from Everyone

- [x] **2.1 Separate the person acting from the filter.** Allow assigned and shared tasks to be completed or skipped from Everyone. Call unassigned tasks Anyone, as in Donetick. Use active circle members for the picker. Exclude placeholder owners synthesized from chore records.
- [x] **2.2 Confirm who did it.** Show the task, member avatars and an explicit “Complete as …” or “Skip as …” confirmation. Suggest the selected person, a recognized member when enabled, or the assignee as appropriate. Require a choice when there is no valid suggestion. Keep the original filter and assignment unchanged.
- [x] **2.3 Handle changes while confirming.** Cancel a stale confirmation when the active person, task or account changes. Prevent duplicate submissions, respect server permissions and refresh after an uncertain result. Show who received credit after success.

**Checkpoint reached.** Tested [issue #2](https://github.com/donetick/kiosk-satellite-plugin/issues/2) with “Water lemon tree” on an Android 15 emulator using a sample Kiosk host and a local HTTP server. Verified completion from Everyone, skipping from Anyone, choosing someone other than the assignee, cancellation, person and task changes, an unchanged refresh, duplicate taps, a 403 and a timeout. The server received one write per confirmed action. Real Kiosk profile and recognition events and production Donetick permissions still need integration testing. Pause for commit and push before section 3.

## 3. Family features

- [x] **3.1 Family board.** Offer a side-by-side view by assignee on large displays, including shared chores. Keep the existing list accessible on smaller screens.
- [x] **3.2 Task details.** Open instructions, subtasks and recurrence from a row. Use the native Back action to return to the same scroll position. Verify what the API returns and omit unavailable fields.
- [x] **3.3 Daily progress and points.** Verify history, recurrence, skipped tasks, points and local-day boundaries before showing totals. A smaller open list alone cannot tell us how many tasks were completed.
- [x] **3.4 Weekly planning.** Explore a compact week view with a day-by-day fallback for narrow layouts. Distinguish confirmed due dates from projected recurrences.

**Checkpoint reached.** An Android 15 emulator with a sample host and local HTTP fixtures showed 21 open chores in Agenda, 9 in Today and Family, and 17 in Week. Week uses only the next confirmed date for each chore, starting today. The fixtures covered shared, rotating, recurring and undated chores. Verified person filters, independent columns, narrow layouts, Back from a scrolled list, a week spanning New Year, an empty day and a denied history request. Completing a shared chore credited the selected actor once. Skipping another left the totals unchanged. Automated checks cover duplicate history, approvals, clock differences and daylight saving transitions. Live Kiosk navigation and a comparison against a real Donetick circle with scoped permissions remain outstanding. Pause for commit and push before section 4.

## 4. Finish the interaction details

- [x] **4.1 Feedback.** Add personalized empty states with the Donetick mascot, subtle completion motion and a reduced-motion alternative. Celebrate only confirmed outcomes.
- [x] **4.2 Time and metadata.** Show relative due times when useful, with exact dates in details. Add recurrence, points or subtask progress only when available and relevant.
- [x] **4.3 Sync and recovery.** Keep background refresh quiet. Show the age of cached data, a clear offline state and an accessible retry action. Preserve scroll position during refresh.
- [x] **4.4 Visual and accessibility pass.** Check Material icons, touch targets, large text, light and dark themes, screen reader labels, short landscape displays and narrow phones.

**Checkpoint reached.** Tested first load, cached startup, an automatic refresh, connection loss, HTTP errors and Retry on an Android 15 emulator with a sample host and local server. Removing a chore above the visible rows preserved the same tasks and pixel offsets in Today and Family. Checked an empty day and the final chore with animations disabled. Only confirmed completions showed a checkmark. Pending approval, skips and a rejected write added no points. Checked light and dark themes, 200% text, short and narrow layouts, accessibility labels and icon fallbacks. Live Kiosk icons, TalkBack navigation and production Donetick responses still need verification. Pause for commit and push before section 5.

## 5. Integrate with Kiosk and Home Assistant

- [x] **5.1 Kiosk profiles.** Map active profiles to Donetick members. Define how manual selection, guest mode and optional recognition interact. Keep confirmation explicit.
- [x] **5.2 Deep links.** Support links to a tab, member or task using view arguments. Handle missing tasks and unknown members gracefully. Opening a link must never submit an action.
- [x] **5.3 Dashboard card.** Show the next chores and open the full board on tap. Respect profile visibility and stale data.
- [x] **5.4 Quick add.** Verify create permissions and API support, then offer a short form with task title, optional assignee and due time.
- [x] **5.5 Optional screensaver.** Explore a glanceable summary with personal details hidden by default. Check host compatibility before requiring newer SDK features.

**Checkpoint reached.** The Android 15 emulator used a sample host and local server. Tested profile changes, manual overrides, Guest, unmapped profiles, links and Back. The dashboard preview cleared on simulated loss of access or connectivity. Quick Add sent one request on a double tap, handled a 403 and refreshed after a simulated server error without repeating the write. Verified screensaver counts, empty and offline states, recovery and wake. After switching profiles or refreshing Family behind the screensaver, both the header and visible chores matched on wake. Checked the view and Quick Controls declarations and documented settings, capabilities and minimum versions in the README.

Live Kiosk testing still needs to cover Compass, Quick Controls, Home Assistant links, role enforcement, dashboard rendering and screensaver selection and activation. Donetick permissions and writes were tested with sample responses only. All five sections are ready for maintainer review. Pause for commit and push.

## Checks and references

Run `python3 tools/test.py`, `python3 tools/build.py --android-platform 35` and `git diff --check` with the [development prerequisites](README.md#development). Use sample data for UI tests. Record the difference between emulator checks, live Kiosk tests and checks against a real Donetick server.

- [Kiosk plugin views](https://github.com/jxlarrea/kiosk-satellite-plugins/blob/main/docs/views.md), [dashboard cards](https://github.com/jxlarrea/kiosk-satellite-plugins/blob/main/docs/dashboard-cards.md) and [screensavers](https://github.com/jxlarrea/kiosk-satellite-plugins/blob/main/docs/screensavers.md)
- Donetick [compact task cards](https://github.com/donetick/frontend/blob/develop/src/views/Chores/CompactChoreCard.jsx), [tasks by assignee](https://github.com/donetick/frontend/blob/develop/src/views/Chores/TasksByAssigneeCard.jsx) and [weekly board](https://github.com/donetick/frontend/blob/develop/src/views/Chores/components/WeekBoard.jsx)
