// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import com.donetick.kiosk.AgendaGroups.Mode;
import me.jxl.kiosk.plugins.KsTheme;
import me.jxl.kiosk.plugins.KsViewContext;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpExchange;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.nio.file.Files;
import org.json.JSONObject;

public final class DonetickTest {
    private static int checks;
    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
    private static void reply(HttpExchange exchange, int code, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(code, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) { out.write(bytes); }
    }
    private static void fails(Throwing action, String contains) throws Exception {
        try { action.run(); throw new AssertionError("Expected failure: " + contains); }
        catch (IOException error) { check(String.valueOf(error.getMessage()).contains(contains), "Unexpected error: " + error.getMessage()); }
    }
    private interface Throwing { void run() throws Exception; }
    public static void main(String[] args) throws Exception {
        checks += RewardsTest.run();
        model(); actors(); confirmations(); dates(); agendaGroups(); familyLayout(); familyBoard(); details();
        dailyProgress(); weekBoard(); network(); faceFocus(); faceSwitch(); profiles(); links(); dashboard(); screensaver();
        quickAdd(); cache(); sync(); wording();
        System.out.println("Donetick: " + checks + " checks passed");
    }
    private static void familyLayout() {
        KsTheme theme = new KsTheme(false, 2f, Collections.emptyMap(), null);
        int width = theme.px(640), height = theme.px(520);
        int sidebar = TaskBoard.sidebarWidth(theme, KsViewContext.LAYOUT_ROOMY, width, height);
        check(sidebar > 0 && width - sidebar - theme.px(16 + 24) >= theme.px(360),
            "A 640dp tablet fits the sidebar and a usable task column below the host header");
        check(TaskBoard.sidebarWidth(theme, KsViewContext.LAYOUT_SHORT, width, height) == 0
            && TaskBoard.sidebarWidth(theme, KsViewContext.LAYOUT_NARROW, width, height) == 0,
            "Short and narrow layouts keep a horizontal strip");
        check(TaskBoard.sidebarWidth(theme, KsViewContext.LAYOUT_ROOMY, theme.px(540), height) == 0
            && TaskBoard.sidebarWidth(theme, KsViewContext.LAYOUT_ROOMY, width, theme.px(360)) == 0,
            "A constrained body falls back to a strip at the kiosk UI scale");
        check(TaskBoard.fitsColumns(theme, KsViewContext.LAYOUT_ROOMY, width, height)
            && !TaskBoard.fitsColumns(theme, KsViewContext.LAYOUT_SHORT, width, height)
            && !TaskBoard.fitsColumns(theme, KsViewContext.LAYOUT_NARROW, width, height)
            && !TaskBoard.fitsColumns(theme, KsViewContext.LAYOUT_ROOMY, width, theme.px(390)),
            "Only a roomy body fits independent Family columns");
        int available = width - theme.px(40);
        check(2 * TaskBoard.familyColumnWidth(theme, available, 2, 0) + theme.px(12) == available,
            "Two assignees share the full board width");
        int column = TaskBoard.familyColumnWidth(theme, available, 14, 0);
        check(column >= theme.px(240) && column * 2 + theme.px(24) < available && column * 3 > available,
            "Large families get usable touch targets and a glimpse of the next column");
        check(TaskBoard.familyColumnWidth(theme, theme.px(1180), 4, 0) == theme.px(286),
            "Four assignees fit across a large tablet");
        int large = TaskBoard.familyColumnWidth(theme, theme.px(810), 3, theme.px(12));
        check(large * 2 + theme.px(12 + 32) == theme.px(810),
            "Large text gets two wider columns and a glimpse of the third");
    }
    private static void familyBoard() {
        check(Mode.fromTab("family") == Mode.FAMILY, "Restore the native Family tab");
        TimeZone zone = TimeZone.getTimeZone("America/New_York");
        long now = TaskData.parseDue("2026-11-01T01:30:00-04:00");
        long tomorrow = TaskData.parseDue("2026-11-02T00:00:00-05:00");
        String longName = "Alexandra with a very long household display name";
        TaskData data = new TaskData(Arrays.asList(
            new TaskData.Person(3, longName, "alex.jpg", true),
            new TaskData.Person(4, "Bo", "", true),
            new TaskData.Person(2, "Cora", "", true),
            new TaskData.Person(9, "User 9", "", false)), Arrays.asList(
            new TaskData.Task(1, 4, "Yesterday", now - 86400000),
            new TaskData.Task(2, 3, "Water lemon tree", now - 1),
            new TaskData.Task(3, 9, "Now", now),
            new TaskData.Task(4, 0, "Shared", now + 1),
            new TaskData.Task(5, 3, "Tonight", tomorrow - 1),
            new TaskData.Task(6, 2, "Tomorrow", tomorrow),
            new TaskData.Task(7, 0, "Undated", null)));
        AgendaGroups family = new AgendaGroups(data.tasks, Mode.FAMILY, -1, now, zone);
        List<AgendaGroups.Assignee> owners = family.byAssignee(data);
        check(family.count(-1) == 5 && family.overdue == 2 && owners.size() == 4 && family.count(2) == 0,
            "Family includes overdue and due today on a 25-hour day, omitting empty columns");
        check(owners.get(0).name.equals("Anyone") && owners.get(0).tasks.equals(Collections.singletonList(data.task(4))),
            "Shared tasks appear first and exclude undated chores");
        check(owners.get(1).name.equals(longName) && owners.get(1).image.equals("alex.jpg")
            && owners.get(1).tasks.equals(Arrays.asList(data.task(2), data.task(5))) && owners.get(2).id == 4,
            "Use rail order, complete member names and photos, preserving due order per owner");
        check(owners.get(3).id == 9 && data.member(9) == null,
            "Placeholder owners have a column without becoming actors");
        for (AgendaGroups.Assignee owner : owners) {
            check(owner.tasks.size() == family.count(owner.id), "Column count matches the filter chip");
            for (TaskData.Task task : owner.tasks)
                check(data.canAct(task, -1, 4) && !data.canAct(task, -1, 9),
                    "Column tasks use the original snapshot and Everyone permissions");
        }
        AgendaGroups personal = new AgendaGroups(data.tasks, Mode.FAMILY, 3, now, zone);
        check(personal.count(-1) == 5 && personal.count(3) == 2 && personal.overdue == 1
            && personal.byAssignee(data).size() == 1 && !data.canAct(data.task(2), 3, 4),
            "Filtering narrows Family without changing other chip counts or the personal actor");
        AgendaGroups future = new AgendaGroups(data.tasks, Mode.FAMILY, 2, now, zone);
        Format.Empty empty = Format.empty(Mode.FAMILY, 2, data, future, "", null);
        check(future.byAssignee(data).isEmpty() && empty.title.equals("Cora has nothing due today")
            && empty.detail.equals("See 1 task in Agenda.") && empty.showMascot,
            "Family names the person and points to tomorrow’s task in Agenda");
    }
    private static void weekBoard() throws Exception {
        check(Mode.fromTab("week") == Mode.WEEK, "Restore the native Week tab");
        TimeZone zone = TimeZone.getTimeZone("America/New_York");
        long now = TaskData.parseDue("2026-03-07T12:00:00-05:00");
        TaskData data = TaskData.parse("[{\"id\":1},{\"id\":2}]", "["
            + "{\"id\":1,\"assignedTo\":1,\"nextDueDate\":\"2026-03-07T04:59:59Z\"},"
            + "{\"id\":2,\"assignedTo\":1,\"frequencyType\":\"daily\",\"assignees\":[1,2],"
            + "\"nextDueDate\":\"2026-03-07T05:00:00Z\"},"
            + "{\"id\":3,\"assignedTo\":2,\"nextDueDate\":\"2026-03-07T18:00:00Z\"},"
            + "{\"id\":4,\"nextDueDate\":\"2026-03-09T03:59:59Z\"},"
            + "{\"id\":5,\"assignedTo\":1,\"nextDueDate\":\"2026-03-09T04:00:00Z\"},"
            + "{\"id\":6,\"assignedTo\":9,\"nextDueDate\":\"2026-03-14T03:59:59.999Z\"},"
            + "{\"id\":7,\"assignedTo\":1,\"nextDueDate\":\"2026-03-14T04:00:00Z\"},"
            + "{\"id\":8,\"frequencyType\":\"daily\"}]");
        AgendaGroups all = new AgendaGroups(data.tasks, Mode.WEEK, -1, now, zone);
        List<AgendaGroups.Day> days = all.week;
        check(days.size() == 7 && days.get(0).start == all.today
            && days.get(6).end == data.task(7).due && days.get(1).end - days.get(1).start == 23 * 3600000L,
            "Start at local midnight and end at the seventh midnight across spring forward");
        check(all.count(-1) == 5 && all.count(1) == 2 && all.count(2) == 1 && all.count(0) == 1
            && all.count(9) == 1 && all.overdue == 1,
            "Week excludes previous days, next week and undated tasks, including earlier times today");
        check(days.get(0).tasks.equals(Arrays.asList(data.task(2), data.task(3)))
            && days.get(1).tasks.equals(Collections.singletonList(data.task(4)))
            && days.get(2).tasks.equals(Collections.singletonList(data.task(5)))
            && days.get(6).tasks.equals(Collections.singletonList(data.task(6))),
            "Use each chore's confirmed date and current assignee without projecting a daily rotation");
        check(days.get(4).tasks.isEmpty() && all.selectedDay(days.get(4).start) == days.get(4),
            "An empty date is still selectable");
        Format.Empty emptyDay = Format.empty(Mode.WEEK, -1, data, all, "", null);
        check(emptyDay.title.equals("Nothing due on this day") && emptyDay.detail.contains("another day")
            && emptyDay.showMascot, "An empty day does not imply an empty week");
        for (int owner : new int[]{-1, 0, 1, 2, 9}) {
            AgendaGroups personal = new AgendaGroups(data.tasks, Mode.WEEK, owner, now, zone);
            int count = 0;
            for (AgendaGroups.Day day : personal.week) for (TaskData.Task task : day.tasks) {
                count++;
                check((owner == -1 || task.owner == owner) && data.task(task.id) == task,
                    "Week rows keep original tasks and respect the owner filter");
            }
            check(count == all.count(owner) && personal.count(1) == 2 && personal.count(-1) == 5
                && personal.overdue == (owner == 1 || owner == -1 ? 1 : 0),
                "Day counts sum to the person's weekly total without changing other chip counts");
        }
        check(data.canAct(days.get(1).tasks.get(0), 0, 2) && !data.canAct(days.get(0).tasks.get(0), 1, 2)
            && !data.canAct(days.get(6).tasks.get(0), 9, 9), "Week preserves shared, personal and placeholder permissions");
        AgendaGroups next = new AgendaGroups(data.tasks, Mode.WEEK, -1, all.tomorrow, zone);
        check(next.count(-1) == 4 && next.selectedDay(all.today).start == all.tomorrow
            && next.selectedDay(days.get(2).start).tasks.equals(days.get(2).tasks)
            && next.week.get(6).tasks.equals(Collections.singletonList(data.task(7))),
            "Midnight keeps future selections, advances expired selections and admits a new last day");
        long fall = TaskData.parseDue("2026-10-31T12:00:00-04:00");
        AgendaGroups empty = new AgendaGroups(Collections.emptyList(), Mode.WEEK, -1, fall, zone);
        check(empty.week.size() == 7 && empty.count(-1) == 0
            && empty.week.get(1).end - empty.week.get(1).start == 25 * 3600000L,
            "An empty week still shows all seven local dates across fall back");
        check(DailyProgress.parse("{\"res\":[]}", now, zone).label(Mode.WEEK, -1, all.today).isEmpty(),
            "Daily progress stays off the weekly summary");
    }
    private static void agendaGroups() {
        check(Mode.fromTab("today") == Mode.TODAY && Mode.fromTab("") == Mode.TODAY
            && Mode.fromTab(null) == Mode.TODAY && Mode.fromTab("unknown") == Mode.TODAY,
            "Today is the initial and fallback view");
        check(Mode.fromTab("agenda") == Mode.AGENDA, "Honor a restored Agenda tab");

        TimeZone zone = TimeZone.getTimeZone("America/New_York");
        long now = TaskData.parseDue("2026-03-08T01:00:00-05:00");
        long tomorrow = TaskData.parseDue("2026-03-09T00:00:00-04:00");
        long dayAfter = TaskData.parseDue("2026-03-10T00:00:00-04:00");
        List<TaskData.Task> tasks = Arrays.asList(
            new TaskData.Task(1, 1, "Late", now - 86400000L),
            new TaskData.Task(2, 1, "Now", now),
            new TaskData.Task(3, 0, "Tonight", tomorrow - 1),
            new TaskData.Task(4, 2, "Tomorrow", tomorrow),
            new TaskData.Task(5, 1, "Tomorrow night", dayAfter - 1),
            new TaskData.Task(6, 1, "Later", dayAfter),
            new TaskData.Task(7, 0, "Undated", null));
        AgendaGroups agenda = new AgendaGroups(tasks, Mode.AGENDA, -1, now, zone);
        check(agenda.tomorrow == tomorrow && agenda.dayAfter == dayAfter
            && agenda.tomorrow - agenda.today == 23 * 3600000L, "Use local midnights across spring forward");
        check(agenda.count(-1) == 7 && agenda.count(1) == 4 && agenda.count(0) == 2,
            "Agenda chips include future and undated tasks");
        List<AgendaGroups.Section> groups = agenda.sections;
        check(groups.size() == 5, "Agenda has all five nonempty sections");
        for (int i = 0; i < groups.size(); i++)
            check(groups.get(i).name.equals(AgendaGroups.NAMES[i]), "Agenda sections follow due-date order");
        check(groups.get(0).tasks.get(0).id == 1, "Only times before now are overdue");
        check(groups.get(1).tasks.size() == 2 && groups.get(1).tasks.get(0).id == 2,
            "Now is today and task order is preserved");
        check(groups.get(2).tasks.size() == 2 && groups.get(2).tasks.get(0).id == 4,
            "Tomorrow starts at its local midnight boundary");
        check(groups.get(3).tasks.get(0).id == 6, "Later starts at day-after-tomorrow boundary");
        check(groups.get(4).tasks.get(0).id == 7, "Undated chores have their own section");
        SimpleDateFormat date = new SimpleDateFormat("MMM d", Locale.US);
        SimpleDateFormat time = new SimpleDateFormat("HH:mm", Locale.US);
        date.setTimeZone(zone); time.setTimeZone(zone);
        check(Format.taskDetails(now, agenda, date, time, "Mo").equals("Due now · Mo")
            && Format.taskDetails(now + 1, agenda, date, time, "").equals("Due in 1 minute")
            && Format.taskDetails(now + 60001, agenda, date, time, "Anyone").equals("Due in 2 minutes · Anyone"),
            "Upcoming minutes round up without hiding the owner or marking a future task due now");
        check(Format.taskDetails(now - 1, agenda, date, time, "").equals("00:59")
            && Format.taskDetails(now + 3600000, agenda, date, time, "").equals("Due in 1 hour")
            && Format.taskDetails(now + 3600001, agenda, date, time, "").equals("03:00"),
            "Keep the local clock outside the next hour, including across a daylight saving change");
        for (Mode mode : Mode.values()) {
            AgendaGroups evening = new AgendaGroups(tasks, mode, -1, tomorrow - 1800000, zone);
            check(Format.taskDetails(tomorrow - 900000, evening, date, time, "").equals("Due in 15 minutes")
                && Format.taskDetails(tomorrow, evening, date, time, "").equals("00:00"),
                mode + " only counts down to deadlines on today's local date");
        }
        check(Format.taskDetails(tomorrow, agenda, date, time, "").equals("00:00"),
            "Tomorrow in a person's list needs only the time");
        check(Format.taskDetails(dayAfter, agenda, date, time, "Anyone").equals("Mar 10 00:00 · Anyone"),
            "Later shows its local date and time");
        check(Format.taskDetails(agenda.today - 1, agenda, date, time, "").equals("Mar 7 23:59"),
            "An overdue task from a previous day keeps its date");
        check(Format.taskDetails(null, agenda, date, time, "Mo").equals("Mo")
            && Format.taskDetails(null, agenda, date, time, "").isEmpty(),
            "Undated rows omit the repeated date heading and selected name");
        check(new AgendaGroups(Collections.emptyList(), Mode.AGENDA, -1, now, zone).sections.isEmpty(),
            "Empty sections are omitted");
        AgendaGroups today = new AgendaGroups(tasks, Mode.TODAY, -1, now, zone);
        check(today.sections.size() == 2 && today.overdue == 1 && today.sections.get(1).tasks.size() == 2,
            "Today shows overdue and due today, excluding the next midnight");
        check(today.count(-1) == 3 && today.count(1) == 2 && today.count(0) == 1 && today.count(2) == 0,
            "Today chip counts include only tasks in the visible date range");
        AgendaGroups anyone = new AgendaGroups(tasks, Mode.TODAY, 0, now, zone);
        check(anyone.sections.size() == 1 && anyone.sections.get(0).tasks.get(0).id == 3
            && anyone.overdue == 0 && anyone.count(-1) == 3,
            "The owner filter changes rows and overdue count without narrowing the other chips");
        AgendaGroups future = new AgendaGroups(tasks, Mode.AGENDA, 2, now, zone);
        check(future.sections.size() == 1 && future.sections.get(0).tasks.get(0).id == 4
            && new AgendaGroups(tasks, Mode.TODAY, 2, now, zone).sections.isEmpty(),
            "The same owner can have only future tasks in Agenda and an empty Today");
        AgendaGroups rollover = new AgendaGroups(tasks, Mode.TODAY, 2, tomorrow, zone);
        check(rollover.count(-1) == 5 && rollover.count(2) == 1 && rollover.overdue == 0
            && rollover.sections.get(0).name.equals("Today"),
            "At midnight the same snapshot gains the new day's tasks and updates every chip");
        long fall = TaskData.parseDue("2026-11-01T01:30:00-04:00");
        AgendaGroups empty = new AgendaGroups(Collections.emptyList(), Mode.TODAY, -1, fall, zone);
        check(empty.tomorrow - empty.today == 25 * 3600000L && empty.count(-1) == 0 && empty.sections.isEmpty(),
            "Empty Today handles the long day when clocks fall back");
        AgendaGroups skippedMidnight = new AgendaGroups(Collections.emptyList(), Mode.TODAY, -1,
            TaskData.parseDue("2018-11-04T12:00:00-02:00"), TimeZone.getTimeZone("America/Sao_Paulo"));
        check(skippedMidnight.tomorrow == TaskData.parseDue("2018-11-05T00:00:00-02:00"),
            "A clock change at midnight does not shift the next day's cutoff");
    }
    private static Map<String, Object> mapping(String person, String owner) {
        Map<String, Object> row = new HashMap<>();
        row.put("person", person); row.put("owner", owner);
        return row;
    }
    private static void faceFocus() {
        Map<String, Object> settings = new HashMap<>();
        FaceFocus off = new FaceFocus(settings);
        check(!off.enabled && off.resetMillis == 30000, "Face focus defaults off with 30s reset");
        Map<String, Object> state = new HashMap<>();
        Map<String, Object> primary = new HashMap<>();
        primary.put("id", "ground-control-alex");
        primary.put("name", "Alex");
        primary.put("person", "person.alex");
        state.put("enabled", true);
        state.put("atKiosk", primary);
        state.put("present", null); // Presence sensors may be disabled.
        state.put("people", Arrays.asList(primary, Collections.singletonMap("person", "person.sam")));
        check(off.person(state).isEmpty(), "Off ignores recognition");
        settings.put("faceFocus", true);
        settings.put("faceMappings", Arrays.asList(mapping("person.alex", "7"), mapping("person.sam", "8"),
            mapping("Alex", "9"), mapping("person.zero", "0"), mapping("person.bad", "oops"),
            mapping("person.huge", "2147483648"), "not a row"));
        FaceFocus focus = new FaceFocus(settings);
        check(focus.owners.size() == 2 && focus.owners.get("person.alex") == 7, "Only stable valid mappings");
        check(focus.person(state).equals("person.alex"), "Uses primary Home Assistant entity without presence sensors");
        state.put("present", false);
        check(focus.person(state).isEmpty(), "Absent ignores stale person");
        state.put("present", true);
        state.put("enabled", false);
        check(focus.person(state).isEmpty(), "Recognition disabled");
        state.put("enabled", true);
        state.put("person", "person.alex");
        state.put("atKiosk", null);
        check(focus.person(state).isEmpty(), "No primary does not fall back to other people or the old top-level field");
        state.put("atKiosk", "person.alex");
        check(focus.person(state).isEmpty(), "Primary must be a person object");
        state.put("atKiosk", primary);
        primary.put("person", "");
        check(focus.person(state).isEmpty(), "Primary without a linked Home Assistant entity is ignored");
        primary.put("person", 7);
        check(focus.person(state).isEmpty(), "Malformed Home Assistant entity is ignored");
        settings.put("faceMappings", Arrays.asList(mapping("person.alex", "7"), mapping("person.alex", "8")));
        check(new FaceFocus(settings).owners.isEmpty(), "Ambiguous mappings ignored");
        settings.put("faceResetSeconds", Double.NaN);
        check(new FaceFocus(settings).resetMillis == 30000, "Invalid timeout defaults");
        settings.put("faceResetSeconds", 1);
        check(new FaceFocus(settings).resetMillis == 5000, "Timeout minimum");
        settings.put("faceResetSeconds", 999);
        check(new FaceFocus(settings).resetMillis == 300000, "Timeout maximum");
    }
    private static FaceSwitch switchPolicy() throws Exception {
        Map<String, Object> settings = new HashMap<>();
        settings.put("faceFocus", true);
        settings.put("faceMappings", Arrays.asList(mapping("person.alex", "7"), mapping("person.sam", "8"), mapping("person.mo", "9")));
        FaceSwitch policy = new FaceSwitch(new FaceFocus(settings));
        policy.updateMembers(TaskData.parse("[{\"userId\":7},{\"userId\":8},{\"userId\":9}]", "[]"));
        return policy;
    }
    private static void faceSwitch() throws Exception {
        FaceSwitch policy = switchPolicy();
        check(policy.observe("person.alex", 0, true), "A new primary invalidates an open task confirmation");
        check(!policy.observe("person.alex", 100, true), "Repeated recognition preserves the confirmation");
        check(policy.nextDeadline(true) == 3000, "Initial recognition schedules stability deadline");
        policy.advance(2999, true);
        check(policy.selected == -1, "Initial recognition does not select before three seconds");
        check(policy.recognizedMember(2999) == -1, "No actor suggestion during the recognition delay");
        policy.advance(3000, true);
        check(policy.selected == 7 && policy.pending.isEmpty(), "Stable initial recognition selects automatically");
        check(policy.isAutomatic(), "Recognized selection is marked automatic for the board's badge");
        check(policy.promptRemaining(3000) == 0, "No countdown without a prompt");
        check(policy.observe("person.sam", 4000, true) && policy.selected == 7,
            "A changed primary invalidates confirmation before the filter switches");
        policy.advance(6999, true);
        check(policy.selected == 7 && policy.pending.isEmpty(), "Passerby cannot replace active user immediately");
        policy.advance(7000, true);
        check(policy.selected == 7 && policy.pendingOwner() == 8, "Different stable user requires confirmation");
        check(policy.nextDeadline(true) == 12000, "Confirmation expires after five seconds");
        check(policy.promptRemaining(7000) == 5000, "Countdown starts at the full window");
        check(policy.promptRemaining(9500) == 2500, "Countdown runs down with the window");
        check(policy.promptRemaining(13000) == 0, "Countdown never goes negative");
        long firstPrompt = policy.promptVersion;
        policy.observe("person.sam", 8000, true);
        check(policy.nextDeadline(true) == 12000, "Repeated events do not extend prompt lifetime");
        policy.advance(12000, true);
        check(policy.pending.isEmpty() && policy.selected == 7, "Expiration dismisses without switching");
        policy.confirm("person.sam", firstPrompt, 12001, true);
        check(policy.selected == 7, "Late Yes is ignored");
        policy.observe("person.sam", 20000, true);
        check(policy.pending.isEmpty(), "Same person does not cause repeated prompts");
        policy.observe("person.alex", 21000, true);
        policy.observe("person.sam", 22000, true);
        policy.advance(25000, true);
        check(policy.pending.isEmpty(), "Brief primary-person flicker does not re-arm prompts");
        policy.observe("person.alex", 26000, true);
        policy.observe("person.sam", 30000, true);
        policy.advance(33000, true);
        check(policy.pendingOwner() == 8, "Leaving for three seconds and returning re-arms confirmation");
        policy.confirm("person.sam", firstPrompt, 33001, true);
        check(policy.selected == 7, "Stale Yes from an older prompt cannot accept a new prompt");
        policy.confirm("person.sam", policy.promptVersion, 33002, true);
        check(policy.selected == 8 && policy.pending.isEmpty(), "Explicit Yes switches to current candidate");
        policy.observe("person.alex", 45000, true);
        policy.advance(48000, true);
        check(policy.pendingOwner() == 7 && policy.selected == 8, "Switch after ten seconds still requires confirmation");
        long changedPrompt = policy.promptVersion;
        policy.observe("person.mo", 48001, true);
        check(policy.pending.isEmpty(), "Candidate change dismisses previous prompt immediately");
        policy.confirm("person.alex", changedPrompt, 48002, true);
        check(policy.selected == 8, "Yes cannot select someone who is no longer recognized");
        policy.advance(51001, true);
        check(policy.pendingOwner() == 9, "New candidate must pass its own stability delay");
        check(policy.observe("unknown", 52000, true), "A departing member invalidates confirmation immediately");
        check(policy.pending.isEmpty() && policy.selected == 8, "Unknown face dismisses prompt without immediate selection reset");
        check(policy.recognizedMember(52000) == -1, "No recognized actor during the previous user's grace period");
        policy.advance(81999, true);
        check(policy.selected == 8, "Automatic selection survives departure grace period");
        policy.advance(82000, true);
        check(policy.selected == -1, "Automatic selection returns to All after departure delay");

        policy = switchPolicy();
        policy.observe("person.alex", 0, true);
        policy.observe("person.sam", 1000, true);
        policy.observe("person.alex", 2000, true);
        policy.advance(4999, true);
        check(policy.selected == -1, "Recognition flicker restarts initial dwell");
        policy.advance(5000, true);
        check(policy.selected == 7, "Only the stable candidate wins initial selection");
        policy.manual(0);
        policy.advance(6000, true);
        check(policy.selected == 0 && policy.pending.isEmpty(), "Manual Anyone selection cancels automatic override");
        check(policy.recognizedMember(6000) == 7 && policy.selected == 0,
            "Anyone can still suggest a stable member without switching filters");
        check(!policy.isAutomatic(), "A tapped filter is not badged as recognized");
        policy.observe("person.sam", 7000, true);
        check(policy.recognizedMember(9999) == -1 && policy.recognizedMember(10000) == 8
            && policy.pending.isEmpty() && policy.selected == 0, "Reading a suggestion never triggers a filter prompt");
        policy.advance(10000, true);
        check(policy.pendingOwner() == 8 && policy.selected == 0, "Manual selection can only be replaced with confirmation");
        policy.manual(-1);
        check(policy.pending.isEmpty(), "Manual tap dismisses pending prompt");
        policy.advance(12000, true);
        check(policy.selected == -1 && policy.pending.isEmpty(), "Manual All is not treated as initial automatic selection");
        policy.observe("person.mo", 13000, true);
        policy.advance(16000, true);
        check(policy.pendingOwner() == 9 && policy.selected == -1, "Another person needs confirmation after manual All");
        policy.observe("", 17000, true);
        policy.advance(100000, true);
        check(policy.selected == -1 && policy.nextDeadline(true) == Long.MAX_VALUE, "Manual selection has no automatic reset timer");

        policy = switchPolicy();
        policy.observe("person.alex", 0, false);
        policy.advance(3000, false);
        check(policy.selected == 7, "Initial background recognition still prepares selection without opening board");
        policy.observe("person.sam", 4000, false);
        policy.advance(7000, false);
        check(policy.pending.isEmpty() && policy.selected == 7 && policy.nextDeadline(false) == Long.MAX_VALUE,
            "Hidden board neither prompts nor silently switches between users");
        policy.advance(8000, true);
        check(policy.pendingOwner() == 8, "Visible board can offer confirmation for stable candidate");
        long hiddenPrompt = policy.promptVersion;
        policy.advance(8001, false);
        policy.confirm("person.sam", hiddenPrompt, 8002, false);
        check(policy.pending.isEmpty() && policy.selected == 7, "Closing board cancels confirmation and rejects stale Yes");
        policy.advance(9000, true);
        check(policy.pending.isEmpty(), "Reopening board does not repeat a dismissed prompt");
        policy.observe("", 10000, true);
        policy.observe("person.alex", 11000, true);
        policy.advance(50000, true);
        check(policy.selected == 7, "Recognition recovery cancels pending departure reset");
        policy.observe("person.sam", 51000, true);
        policy.advance(54000, true);
        policy.dismiss();
        policy.advance(55000, true);
        check(policy.pending.isEmpty() && policy.selected == 7, "Explicit dismissal never switches or immediately re-prompts");

        TaskData inactive = TaskData.parse("[{\"userId\":7,\"isActive\":false}]",
            "[{\"id\":1,\"assignedTo\":7},{\"id\":2,\"assignedTo\":8}]");
        policy = switchPolicy();
        policy.observe("person.alex", 0, true);
        policy.advance(3000, true);
        policy.observe("person.sam", 4000, true);
        policy.advance(7000, true);
        policy.updateMembers(inactive);
        check(policy.recognizedMember(7000) == -1, "Removed members immediately lose their suggestion");
        policy.confirm("person.sam", policy.promptVersion, 7001, true);
        check(policy.pending.isEmpty() && policy.selected == -1 && !policy.isAutomatic(),
            "Membership removal clears automatic selection and cancels a stale switch");
        policy.observe("person.alex", 8000, true);
        policy.advance(11000, true);
        check(policy.selected == -1 && policy.nextDeadline(true) == Long.MAX_VALUE,
            "Saved mappings to inactive users never switch or reschedule");
        policy.manual(7);
        policy.updateMembers(inactive);
        check(policy.selected == 7 && !policy.isAutomatic(), "A placeholder owner remains a manual filter");

        policy = switchPolicy();
        policy.updateMembers(inactive);
        policy.observe("person.alex", 0, true);
        policy.advance(3000, true);
        check(policy.selected == -1, "Wait for membership before accepting a saved mapping");
        policy.updateMembers(TaskData.parse("[{\"userId\":7}]", "[]"));
        policy.advance(3100, true);
        check(policy.selected == 7, "A refresh can validate an already stable recognition");
        policy.observe("person.sam", 4000, true);
        policy.advance(34000, true);
        check(policy.selected == -1, "An inactive mapping cannot keep the previous automatic filter open");

        FaceSwitch disabled = new FaceSwitch(new FaceFocus(Collections.singletonMap("faceMappings",
            Collections.singletonList(mapping("person.alex", "7")))));
        disabled.updateMembers(TaskData.parse("[{\"userId\":7}]", "[]"));
        disabled.observe("person.alex", 0, true);
        disabled.advance(100000, true);
        check(disabled.selected == -1 && disabled.pending.isEmpty(), "Feature disabled has no recognition behavior");
        check(disabled.recognizedMember(100000) == -1, "Disabled recognition cannot suggest a saved mapping");
    }
    private static Map<String, Object> profile(String id, String person, boolean guest) {
        Map<String, Object> user = new HashMap<>();
        user.put("id", id); user.put("personEntity", person); user.put("isGuest", guest);
        return user;
    }
    private static void profiles() throws Exception {
        Map<String, Object> settings = new HashMap<>();
        settings.put("faceMappings", Arrays.asList(mapping("person.alex", "7"), mapping("person.sam", "8")));
        Map<String, Object> alex = profile("a", "person.alex", false);
        TaskData data = TaskData.parse("[{\"userId\":7},{\"userId\":8}]", "[{\"id\":1}]");
        FaceSwitch policy = switchPolicy();
        check(!policy.profile(alex), "Profiles are opt-in");
        policy.observe("person.sam", 0, true);
        policy.advance(3000, true);
        check(!policy.profile(alex) && policy.selected == 8 && policy.suggestedMember(3000) == 8,
            "Recognition still works independently of the host profile");

        settings.put("profileFocus", true);
        policy = new FaceSwitch(new FaceFocus(settings));
        check(policy.profile(alex) && policy.selected == -1 && policy.suggestedMember(0) == -1,
            "A profile waits for active members");
        policy.updateMembers(data);
        check(policy.selected == 7 && policy.suggestedMember(0) == 7 && !policy.isAutomatic(),
            "Profile filters immediately without a recognition badge");
        policy.manual(8);
        policy.updateMembers(data);
        alex.put("name", "New name");
        check(!policy.profile(alex) && policy.selected == 8,
            "A manual filter survives refresh and the same profile on reopen");
        check(policy.profile(profile("b", "person.alex", false)) && policy.selected == 7,
            "A different profile clears the override even with the same linked person");
        for (int filter : new int[]{-1, 0}) {
            policy.manual(filter);
            policy.updateMembers(data);
            check(policy.selected == filter && data.suggestedActor(data.task(1), filter,
                policy.suggestedMember(0)).id == 7, "Group filters keep the profile as a suggestion");
        }
        check(policy.profile(profile("b", "person.sam", false)) && policy.selected == 8,
            "Relinking a profile applies the new member");
        policy.updateMembers(TaskData.parse("[{\"userId\":8,\"isActive\":false}]",
            "[{\"id\":1,\"assignedTo\":8}]"));
        check(policy.selected == -1 && policy.suggestedMember(0) == -1,
            "A former member's placeholder is never a profile match");
        policy.updateMembers(data);
        check(policy.selected == 8, "An active membership restores an unmodified profile filter");

        settings.put("faceFocus", true);
        FaceFocus focus = new FaceFocus(settings);
        check(!focus.enabled, "Profile mode suspends the vision subscription");
        policy = new FaceSwitch(focus);
        policy.updateMembers(data);
        policy.profile(alex);
        policy.observe("person.sam", 0, true);
        policy.advance(3000, true);
        check(policy.selected == 7 && policy.suggestedMember(3000) == 7 && policy.pending.isEmpty(),
            "Recognition cannot replace a profile or prompt for a switch");
        for (Map<String, Object> unknown : Arrays.asList(profile("a", "person.alex", true),
                profile("unknown", "person.other", false), Collections.<String, Object>emptyMap(), null)) {
            policy.profile(alex);
            policy.manual(8);
            policy.profile(unknown);
            policy.observe("person.sam", 5000, true);
            policy.advance(10000, true);
            check(policy.selected == -1 && policy.suggestedMember(10000) == -1
                    && policy.nextDeadline(true) == Long.MAX_VALUE && policy.pending.isEmpty(),
                "Guest, unmapped and missing profiles clear manual filters and identity suggestions");
            check(data.suggestedActor(data.task(1), -1, policy.suggestedMember(10000)) == null,
                "Shared chores still require choosing an actor");
        }
    }
    private static final class CardHost implements me.jxl.kiosk.plugins.PluginHost {
        final Map<String, CommandCallback> reads = new HashMap<>();
        final Set<String> subscriptions = new HashSet<>();
        final List<Runnable> queued = new ArrayList<>();
        Map<String, Object> payload;
        Runnable expiry;
        int publishes;

        public void log(String message) { }
        public void showWindow(String title, String message, String button) { throw new AssertionError(); }
        public void hideWindow() { throw new AssertionError(); }
        public void subscribe(String event) { subscriptions.add(event); }
        public void unsubscribe(String event) { subscriptions.remove(event); }
        public void executeCommand(String command, Map<String, Object> args, CommandCallback result) {
            check(subscriptions.contains("user.state") && subscriptions.contains("dashboard.cards")
                && Arrays.asList("getActiveUser", "getCardState", "getPluginViews").contains(command),
                "Subscribe before reading the dashboard. No writes");
            reads.put(command, result);
        }
        public void publishCardData(String key, Map<String, Object> data) {
            check("chores".equals(key), "Publish under the card template key");
            payload = data;
            publishes++;
        }
        public void removeCardData(String key) {
            check("chores".equals(key), "Withdraw only the chores data");
            payload = null;
        }
        void later(Runnable run, long delay) {
            if (delay == 300) queued.add(run);
            else expiry = run;
        }
        void flush() { queued.forEach(Runnable::run); queued.clear(); }
        void reply(String command, Object data) { reads.remove(command).onResult(data != null, data, null); }
        void access(boolean enabled, boolean available) {
            Map<String, Object> view = new HashMap<>();
            view.put("id", "donetick/tasks");
            view.put("enabled", enabled);
            view.put("available", available);
            reply("getPluginViews", Collections.singletonList(view));
        }
    }

    private static void dashboard() throws Exception {
        Map<String, Object> settings = new HashMap<>();
        settings.put("profileFocus", true);
        settings.put("faceMappings", Arrays.asList(mapping("person.alex", "7"), mapping("person.sam", "8")));
        Map<String, Object> alex = profile("a", "person.alex", false);
        alex.put("role", Collections.singletonMap("id", "household"));
        Map<String, Object> guest = profile("guest", "person.alex", true);
        guest.put("role", alex.get("role"));
        TaskData data = TaskData.parse("[{\"id\":7},{\"id\":8}]", "["
            + "{\"id\":1,\"assignedTo\":7,\"name\":\"Undated\"},"
            + "{\"id\":2,\"assignedTo\":8,\"name\":\"Private\"},"
            + "{\"id\":3,\"assignedTo\":7,\"name\":\"First\",\"nextDueDate\":\"2026-05-01\"},"
            + "{\"id\":4,\"name\":\"Shared\"},{\"id\":5,\"isCompleted\":true}]");
        CardHost host = new CardHost();
        DashboardCard card = new DashboardCard(host, new FaceFocus(settings), 60, host::later);
        card.start();
        card.update(data);
        card.event("ks.dashboard.cards", Collections.singletonMap("shown", 0));
        host.reply("getCardState", Collections.singletonMap("shown", 1));
        check(host.reads.isEmpty(), "An older visibility snapshot cannot unhide a dashboard");
        card.event("ks.dashboard.cards", Collections.singletonMap("shown", 1));
        card.event("ks.user.state", guest);
        host.reply("getActiveUser", alex);
        check(host.reads.isEmpty(), "Guest event wins over stale profile read");
        card.event("ks.user.state", alex);
        card.event("ks.user.state", guest);
        host.access(true, true);
        host.flush();
        check(host.payload == null, "A late permission result cannot restore guest titles");
        for (boolean enabled : new boolean[]{true, false}) {
            card.event("ks.user.state", alex);
            host.access(enabled, !enabled);
            host.flush();
            check(host.payload == null, "Require both available and enabled");
        }
        for (int i = 0; i < 20; i++) {
            card.event("ks.user.state", alex);
            host.access(true, true);
        }
        host.flush();
        List<?> rows = (List<?>) host.payload.get("items");
        check(host.publishes == 1 && rows.size() == 2 && Integer.valueOf(2).equals(host.payload.get("count"))
            && !host.payload.toString().contains("Private"), "Coalesce bursts and expose only the mapped member");
        Map<?, ?> first = (Map<?, ?>) rows.get(0);
        check("First".equals(first.get("title")) && first.get("due").equals(data.task(3).due)
            && first.size() == 2 && ((Map<?, ?>) rows.get(1)).get("due") == null,
            "Use due order, undated last and no account information");
        card.event("ks.user.state", guest);
        check(host.payload == null, "Immediately remove data on guest switch");
        for (String person : Arrays.asList("person.unknown", "")) {
            Map<String, Object> user = profile("b", person, false);
            user.put("role", alex.get("role"));
            card.event("ks.user.state", user);
            check(host.reads.isEmpty(), "Unmapped profiles have no dashboard fallback");
        }
        card.event("ks.user.state", alex);
        host.access(true, true);
        card.close();
        host.flush();
        check(host.payload == null && host.subscriptions.isEmpty(), "Close cancels queued titles and subscriptions");

        card = new DashboardCard(host, new FaceFocus(Collections.emptyMap()), 30, host::later);
        card.start();
        host.reply("getCardState", Collections.singletonMap("shown", 1));
        check(host.reads.isEmpty(), "No data while waiting for the first live fetch");
        card.update(new TaskData(data.people, data.tasks, System.currentTimeMillis() - 61000));
        host.reply("getActiveUser", alex);
        host.access(true, true);
        host.flush();
        check(host.payload == null, "An expired snapshot cannot be published");
        card.update(data);
        host.reply("getActiveUser", alex);
        host.access(true, true);
        host.flush();
        check(((List<?>) host.payload.get("items")).size() == 3 && Integer.valueOf(4).equals(host.payload.get("count")),
            "Cap the whole circle at three rows and count all open tasks");
        host.expiry.run();
        check(host.payload == null, "Withdraw titles when a refresh stalls");
        card.event("ks.user.state", alex);
        host.access(true, true);
        host.flush();
        card.update(null);
        check(host.payload == null, "A failed fetch immediately withdraws previously published titles");
        card.update(data);
        host.reply("getActiveUser", alex);
        card.close();
        host.access(true, true);
        host.flush();
        check(host.payload == null, "A previous account's permission callback cannot publish after close");
    }
    private static void screensaver() {
        TimeZone zone = TimeZone.getTimeZone("America/New_York");
        long now = TaskData.parseDue("2026-03-07T23:59:40-05:00");
        TaskData data = new TaskData(Collections.singletonList(new TaskData.Person(7, "Private", "photo", true)),
            Arrays.asList(new TaskData.Task(1, 7, "Private", now - 86400000),
                new TaskData.Task(2, 0, "Shared", now),
                new TaskData.Task(3, 8, "Next", now + 20000),
                new TaskData.Task(4, 0, "Undated", null),
                new TaskData.Task(5, 7, "After DST", TaskData.parseDue("2026-03-09T00:00:00-04:00"))), now);
        TaskScreensaver.Summary counts = TaskScreensaver.summary("", data, false, 30, now, zone);
        check(counts.description().equals("Today’s tasks. 2. 1 overdue") && counts.overdueShare == .5f
            && counts.delay == 20000, "Show anonymous Today counts for the whole circle and tick at midnight");
        TaskScreensaver.Summary midnight = TaskScreensaver.summary("", data, false, 30, now + 20000, zone);
        check(midnight.number.equals("3") && midnight.caption.equals("2 overdue") && midnight.delay == 40000,
            "Advance at local midnight across DST, then expire before the next minute");
        TaskData empty = new TaskData(Collections.emptyList(), Collections.emptyList(), now);
        TaskScreensaver.Summary none = TaskScreensaver.summary("", empty, false, 30, now, zone);
        check(none.number.equals("0") && none.overdueShare == 0, "A live empty list shows a real zero");
        for (TaskScreensaver.Summary hidden : Arrays.asList(
                TaskScreensaver.summary(Format.LOADING, null, false, 30, now, zone),
                TaskScreensaver.summary(Format.REFRESHING, data, false, 30, now, zone),
                TaskScreensaver.summary(SyncStatus.OFFLINE, data, false, 30, now, zone),
                TaskScreensaver.summary("Private error", data, false, 30, now, zone),
                TaskScreensaver.summary("", data, true, 30, now, zone),
                TaskScreensaver.summary("", data, false, 30, now - 1, zone),
                TaskScreensaver.summary("", data, false, 30, now + 60000, zone))) {
            check(hidden.number.equals("—") && hidden.delay == 0 && !hidden.description().contains("Private"),
                "Hide counts and private details on cache, error, unconfirmed write, skew and expiry");
        }

        class SaverHost implements me.jxl.kiosk.plugins.PluginHost {
            int adds, removes;
            public void log(String message) { }
            public void showWindow(String title, String message, String button) { throw new AssertionError(); }
            public void hideWindow() { throw new AssertionError(); }
            public void executeCommand(String command, Map<String, Object> args, CommandCallback result) {
                throw new AssertionError("A renderer cannot activate itself");
            }
            public void publishScreensaverView(String key, String title, me.jxl.kiosk.plugins.OverlayFactory factory) {
                check("today".equals(key) && "Today’s tasks".equals(title) && factory != null,
                    "Register the basic native renderer without touch");
                adds++;
            }
            public void removeScreensaver(String key) {
                check("today".equals(key), "Only remove the published renderer");
                removes++;
            }
        }
        SaverHost host = new SaverHost();
        TaskScreensaver saver = new TaskScreensaver();
        saver.configure(host, null);
        check(host.adds == 0 && host.removes == 0, "Disabled by default");
        saver.configure(new CardHost(), t -> counts); // SDK default throws UnsupportedOperationException.
        saver.configure(host, t -> counts);
        saver.configure(host, t -> none);
        saver.configure(host, null);
        saver.configure(host, null);
        check(host.adds == 1 && host.removes == 1, "Recover on supported hosts without registration churn");
    }

    private static void links() throws Exception {
        SyncStatus initial = new SyncStatus(Format.LOADING, "", false, false, true);
        for (String tab : Arrays.asList("today", "agenda", "family", "week")) {
            BoardLink link = BoardLink.parse(Collections.singletonList(tab));
            check(link.tab.tabId().equals(tab) && link.member == 0 && link.task == 0
                && !link.waiting(initial, false) && link.problem(null) == null,
                "Open " + tab + " immediately, preserving the person filter");
            link = BoardLink.parse(Arrays.asList("member", "7", tab));
            check(link.tab.tabId().equals(tab) && link.member == 7 && link.task == 0,
                "Optional member tab " + tab);
        }
        TaskData data = TaskData.parse("[{\"userId\":7}]", "[{\"id\":42,\"assignedTo\":8}]");
        BoardLink member = BoardLink.parse(Arrays.asList("member", "7"));
        BoardLink task = BoardLink.parse(Arrays.asList("task", "42"));
        check(member.member == 7 && member.tab == null && member.problem(data) == null,
            "A member link with no tab keeps the current tab, even if the member has no tasks");
        check(task.task == 42 && task.member == 0 && task.tab == null && task.problem(data) == null,
            "Task details are independent of the filter, due date and available actors");
        check(BoardLink.parse(Arrays.asList("member", "8")).problem(data) != null
                && BoardLink.parse(Arrays.asList("member", "9", "today")).problem(data) != null,
            "Reject placeholder and missing members before changing tabs");
        check(BoardLink.parse(Arrays.asList("task", "43")).problem(data) != null,
            "A missing task leaves the board available");
        SyncStatus cached = new SyncStatus(Format.REFRESHING, "", false, false, true);
        SyncStatus manual = new SyncStatus("", "", false, true, true);
        SyncStatus ready = new SyncStatus("", "", false, false, true);
        SyncStatus offline = new SyncStatus(SyncStatus.OFFLINE, "", false, false, true);
        for (BoardLink link : Arrays.asList(member, task)) {
            check(link.waiting(initial, false) && link.waiting(cached, false)
                    && link.waiting(manual, false) && link.waiting(ready, true),
                "Wait for in-flight updates before looking up an ID");
            check(!link.waiting(ready, false) && !link.waiting(offline, false)
                    && link.problem(null) != null && link.problem(data) == null,
                "Finish on success or failure, using saved data when offline");
        }
        for (String path : Arrays.asList("", "unknown", "quickAdd", "add/7", "agenda/1", "member", "task", "task/0",
                "member/-1", "member/0", "task/+1", "task/ 42", "task/2147483648", "task/42/complete",
                "member/7/other", "member/7/week/skip", "skip/42", "complete/42", "member/7/complete"))
            check(BoardLink.parse(Arrays.asList(path.split("/", -1))) == null, "Reject path " + path);
        check(BoardLink.parse(Collections.emptyList()) == null && BoardLink.parse(null) == null
            && BoardLink.parse(Arrays.asList("task", null)) == null, "Ignore absent arguments");
    }
    private static void sync() {
        long now = 1700000000000L, minute = 60000L, hour = 60 * minute;
        SyncStatus cached = new SyncStatus(Format.REFRESHING, "", false, false, true);
        check(cached.label(now - minute, now).equals("Saved 1 min ago") && !cached.canRetry,
            "A cached start shows the saved age without announcing an automatic refresh");
        SyncStatus current = new SyncStatus("", "", false, false, true);
        check(current.label(now, now).equals("Updated just now")
            && current.label(now - hour, now).equals("Updated 1 hour ago")
            && current.label(now - 48 * hour, now).equals("Updated 2 days ago"),
            "Age follows the last successful read as the clock advances");
        check(cached.label(now + hour, now).equals("Update time unknown"),
            "Clock changes cannot make a future snapshot look fresh");
        check(new SyncStatus("", "", false, true, true).label(now, now).contains("Refreshing"),
            "A manual refresh still gives feedback");
        for (IOException error : new IOException[]{new UnknownHostException(), new ConnectException(), new SocketTimeoutException()}) {
            SyncStatus offline = new SyncStatus(SyncStatus.error(error), "", false, false, true);
            check(offline.label(now - 24 * hour, now).equals("Offline · Saved 1 day ago") && offline.canRetry,
                "An unreachable server offers Retry and keeps the age of the saved tasks");
        }
        String denied = "Donetick denied access (403).";
        SyncStatus failed = new SyncStatus(SyncStatus.error(new DonetickClient.Rejected(denied)), "", false, false, true);
        check(failed.message.equals(denied) && failed.issue.equals("Sync failed") && failed.canRetry,
            "Server errors keep their specific explanation and are distinct from offline");
        check(!SyncStatus.error(new IllegalArgumentException("private response")).contains("private response"),
            "Do not publish raw response or exception text");
        check(!new SyncStatus("Add a token", "", false, false, false).canRetry,
            "A missing configuration has no working Retry action");
        String uncertain = "Couldn’t confirm the action.";
        SyncStatus blocked = new SyncStatus(SyncStatus.OFFLINE, uncertain, true, false, true);
        check(blocked.message.startsWith(uncertain) && blocked.message.contains("Refresh before acting again")
            && new SyncStatus("", uncertain, false, false, true).message.equals(uncertain),
            "Do not lose an uncertain write during automatic recovery");

        TaskData.Task visible = new TaskData.Task(8, 1, "Visible", now);
        TaskData.Task refreshed = new TaskData.Task(8, 1, "Visible", now);
        TaskData.Task earlier = new TaskData.Task(2, 1, "Earlier", now - hour);
        AgendaGroups.Section section = new AgendaGroups.Section("Today");
        check(TaskBoard.taskPosition(Arrays.asList(section, earlier, refreshed), visible) == 2
            && TaskBoard.taskPosition(Arrays.asList(section, refreshed), visible) == 1
            && TaskBoard.taskPosition(Collections.singletonList(refreshed), visible) == 0,
            "Follow the visible task past removed rows in grouped lists, Week and Family columns");
        check(TaskBoard.taskPosition(Arrays.asList(earlier, new TaskData.Task(8, 1, "Visible", now + hour)), visible) == -1,
            "A completed recurrence must not pull the list to its next due date");
    }
    private static void wording() {
        long hour = 3600000L, day = 24 * hour, now = 1700000000000L;
        check(Format.isProgress(""), "A cleared status is not an error");
        check(Format.isProgress(Format.LOADING) && Format.isProgress(Format.REFRESHING), "Loading states are progress");
        check(!Format.isProgress("Add your Donetick API token in plugin settings."), "Setup is something to fix");
        check(!Format.isProgress("Unable to load Donetick."), "A failed fetch is something to fix");
        check(!Format.isProgress("Unable to confirm task action. Refresh before trying again."), "A failed action offers Retry");

        check(Format.possessive("Mo").equals("Mo\u2019s"), "Possessive");
        check(Format.possessive("Chris").equals("Chris\u2019"), "No doubled s");
        check(Format.possessive("Lucas").equals("Lucas\u2019"), "Lowercase s");
        check(Format.possessive("").isEmpty(), "Empty name has no possessive");

        check(Format.filterTitle(-1, "").equals("Everyone\u2019s tasks"), "Everyone filter title");
        check(Format.filterTitle(0, "Anyone").equals("Tasks for Anyone"), "Anyone filter title");
        check(Format.filterTitle(7, "Mo").equals("Mo\u2019s tasks"), "Person filter title");

        check(Format.counts(1, 0).equals("1 task"), "Singular task");
        check(Format.counts(12, 0).equals("12 tasks"), "Plural tasks");
        check(Format.counts(12, 3).equals("12 tasks \u00b7 3 overdue"), "Overdue count surfaced");
        check(Format.counts(0, 0).equals("0 tasks"), "Empty count");

        check(Format.lateFor(null, now).isEmpty(), "Undated is never late");
        check(Format.lateFor(now + 1, now).isEmpty(), "Future is never late");
        check(Format.lateFor(now - 30000, now).equals("Overdue"), "Under a minute is still clearly late");
        check(Format.lateFor(now - 5 * 60000, now).equals("5 min late"), "Minutes");
        check(Format.lateFor(now - hour, now).equals("1 hour late"), "Singular hour");
        check(Format.lateFor(now - 5 * hour, now).equals("5 hours late"), "Plural hours");
        check(Format.lateFor(now - day, now).equals("1 day late"), "Singular day");
        check(Format.lateFor(now - 3 * day, now).equals("3 days late"), "Plural days");
        check(Format.lateFor(now - 7 * day, now).equals("1 week late"), "Singular week");
        check(Format.lateFor(now - 30 * day, now).equals("4 weeks late"), "Plural weeks");

        TaskData snapshot = new TaskData(Collections.singletonList(new TaskData.Person(7, "Mo", "", true)),
            Collections.emptyList());
        for (Mode tab : Mode.values()) {
            AgendaGroups groups = new AgendaGroups(snapshot.tasks, tab, 7, now, TimeZone.getDefault());
            Format.Empty member = Format.empty(tab, 7, snapshot, groups, "", null);
            check(member.title.contains("Mo") && member.showMascot, "Personalized empty " + tab);
            check(member.title.contains("today") == tab.todayOnly()
                && member.title.contains("this day") == (tab == Mode.WEEK), "Scope the empty state to " + tab);
            String all = Format.empty(tab, -1, snapshot, groups, "", null).title;
            check(all.equals(tab.todayOnly() ? "Nothing due today" :
                tab == Mode.WEEK ? "Nothing due on this day" : "No open tasks"),
                "Everyone sees an empty state scoped to " + tab);
            check(Format.empty(tab, 0, snapshot, groups, "", null).title.contains(
                tab == Mode.AGENDA ? "Anyone" : "shared"), "Shared chores have their own empty state");
            for (String status : new String[]{Format.LOADING, Format.REFRESHING, "Unable to load Donetick."}) {
                Format.Empty stale = Format.empty(tab, 7, snapshot, groups, status, null);
                check(!stale.showMascot && !stale.title.equals(member.title),
                    "Loading and stale lists do not imply that tasks are done");
            }
            for (TaskAction.Result result : TaskAction.Result.values())
                check(Format.empty(tab, 7, snapshot, groups, "", result).showMascot
                    == (result == TaskAction.Result.COMPLETED), "Only a confirmed completion gets the mascot");
        }

        check(Format.chipDescription("Mo", 1, true).equals("Mo, 1 task, showing"), "Active chip is announced");
        check(Format.chipDescription("Mo", 4, false).equals("Mo, 4 tasks"), "Inactive chip description");
        check(Format.initial("mo").equals("M"), "Initial is uppercase");
        check(Format.initial("\ud83d\ude00x").equals("\ud83d\ude00"), "Initial keeps a surrogate pair");
        check(Format.initial("").equals("?"), "Initial fallback");
    }
    private static void model() throws Exception {
        String members = "[{\"id\":99,\"userId\":7,\"displayName\":\"Alex\",\"image\":\"/photo.png\"},"
            + "{\"userId\":8,\"displayName\":\"\",\"username\":\"Sam\"},"
            + "{\"userId\":9,\"isActive\":false}, {\"userId\":7}]";
        String chores = "["
            + "{\"id\":1,\"name\":\"Undated\",\"assignedTo\":7},"
            + "{\"id\":2,\"name\":\"Future\",\"assignedTo\":8,\"assignees\":[{\"userId\":7}],\"nextDueDate\":\"2030-01-01T10:00:00Z\"},"
            + "{\"id\":3,\"name\":\"Overdue\",\"assignedTo\":7,\"nextDueDate\":\"2020-01-01T10:00:00Z\"},"
            + "{\"id\":4,\"isActive\":false}, {\"id\":5,\"isCompleted\":true},"
            + "{\"id\":6,\"isArchived\":true}, {\"id\":7,\"status\":3},"
            + "{\"id\":8,\"name\":\"Anyone\",\"assignedTo\":null,\"nextDueDate\":null},"
            + "{\"id\":9,\"name\":\"Other owner\",\"assignedTo\":42,\"nextDueDate\":\"invalid\"}]";
        TaskData data = TaskData.parse(members, chores);
        check(data.people.size() == 3, "Inactive/duplicate people excluded, unknown owner retained");
        check(data.people.get(0).id == 7, "Membership ID is not user ID");
        check(data.people.get(1).name.equals("Sam"), "Username fallback");
        check(data.tasks.size() == 5, "Only incomplete, active, non-pending tasks");
        check(data.tasks.get(0).id == 3 && data.tasks.get(1).id == 2, "Due ascending, undated last");
        check(data.filtered(7).size() == 2, "Current owner, not assignee rotation pool");
        check(data.filtered(-1).size() == 5, "All filter");
        check(data.filtered(0).size() == 1, "Anyone filter");
        check(data.ownerName(42).equals("User 42"), "Unknown user fallback");
        check(data.ownerName(0).equals("Anyone"), "Anyone label");
        check(TaskData.parse("{\"res\":" + members + "}", "{\"res\":[]}").tasks.isEmpty(), "Wrapped responses");
        check(TaskData.parse("null", "null").tasks.isEmpty(), "Go nil slices");
        check(TaskData.parse("[]", "[]").people.isEmpty(), "Empty account");
        boolean failed = false;
        try { TaskData.parse("{}", "[]"); } catch (Exception expected) { failed = true; }
        check(failed, "Unexpected format is an error, not an empty list");
    }
    private static void actors() throws Exception {
        String users = "[{\"userId\":7,\"displayName\":\"Alex\"},{\"userId\":8},"
            + "{\"userId\":9,\"isActive\":false},{\"userId\":0},{\"userId\":7}]";
        String chores = "[{\"id\":1,\"name\":\"Water lemon tree\",\"assignedTo\":null},"
            + "{\"id\":2,\"assignedTo\":7},{\"id\":3,\"assignedTo\":9},{\"id\":4,\"assignedTo\":42}]";
        TaskData data = TaskData.parse(users, chores);
        TaskData.Task shared = data.filtered(0).get(0), assigned = data.filtered(7).get(0);
        TaskData.Task inactive = data.filtered(9).get(0), unknown = data.filtered(42).get(0);
        check(Arrays.equals(data.ownerIds(), new String[]{"7", "8"})
            && Arrays.equals(data.ownerLabels(), new String[]{"Alex (id: 7)", "User 8 (id: 8)"}),
            "Only active members are recognition choices, including members with a fallback name");
        check(data.people.size() == 4 && data.member(9) == null && data.member(42) == null,
            "Inactive and missing owners are display-only");
        check(data.eligibleActors(shared, 0).equals(data.members) && data.members.size() == 2,
            "Anyone offers all active members, including those without tasks");
        for (TaskData.Task task : data.tasks) {
            check(data.canAct(task, -1, 7) && data.canAct(task, -1, 8),
                "Everyone allows either member on assigned and shared tasks");
            for (int actor : new int[]{-1, 0, 9, 42, 99})
                check(!data.canAct(task, -1, actor), "A filter ID, placeholder or inactive user cannot act");
        }
        check(data.canAct(shared, 0, 8) && !data.canAct(shared, 0, 9)
            && !data.canAct(assigned, 0, 7), "Anyone requires a shared task and a member");
        check(data.eligibleActors(assigned, 7).equals(Collections.singletonList(data.member(7)))
            && data.canAct(assigned, 7, 7) && !data.canAct(assigned, 7, 8),
            "A personal filter only offers and accepts its owner");
        check(!data.canAct(shared, 7, 7) && !data.canAct(assigned, 8, 8)
            && !data.canAct(assigned, 8, 7) && !data.canAct(shared, -2, 7),
            "The task must belong to the selected filter");
        check(data.eligibleActors(inactive, 9).isEmpty() && data.eligibleActors(unknown, 42).isEmpty(),
            "Placeholder filters never offer actors");
        check(data.suggestedActor(assigned, 7, 8) == data.member(7),
            "The personal filter wins over a different recognized person");
        check(data.suggestedActor(assigned, -1, 8) == data.member(8),
            "Everyone suggests the recognized person before the assignee");
        check(data.suggestedActor(assigned, -1, -1) == data.member(7)
            && data.suggestedActor(assigned, -1, 9) == data.member(7),
            "Everyone falls back to the assignee without a current recognized member");
        for (int filter : new int[]{-1, 0}) {
            check(data.suggestedActor(shared, filter, 8) == data.member(8),
                "Water lemon tree suggests a recognized member from either shared view");
            check(data.suggestedActor(shared, filter, -1) == null && data.suggestedActor(shared, filter, 42) == null,
                "Water lemon tree requires an explicit choice without valid recognition");
        }
        check(data.suggestedActor(inactive, -1, -1) == null && data.suggestedActor(unknown, -1, -1) == null,
            "Inactive and placeholder assignees cannot be suggested");
        check(data.suggestedActor(assigned, 0, 8) == null && data.suggestedActor(unknown, 42, 8) == null,
            "A recognized person cannot override eligibility");
        TaskData single = TaskData.parse("[{\"userId\":7}]", chores);
        check(single.suggestedActor(single.filtered(0).get(0), 0, -1) == null,
            "Even a sole active member must be chosen for an unassigned task without recognition");
        check(shared.owner == 0 && assigned.owner == 7, "Choosing another member leaves assignment unchanged");
        TaskData newer = TaskData.parse(users, chores);
        check(!newer.canAct(shared, 0, 8) && !newer.canAct(assigned, -1, 7)
            && !newer.canAct(assigned, 7, 7), "Every filter rejects tasks from another snapshot");
        TaskData empty = TaskData.parse("[]", chores);
        check(empty.eligibleActors(empty.filtered(0).get(0), 0).isEmpty()
            && !empty.canAct(empty.filtered(7).get(0), -1, 7), "No members means no write access");
        TaskData invalid = TaskData.parse(users, "[{\"id\":0}]");
        check(!invalid.canAct(invalid.tasks.get(0), -1, 7), "Invalid task IDs cannot be submitted");
    }
    private static void confirmations() throws Exception {
        String users = "[{\"userId\":7,\"displayName\":\"Alex\"},{\"userId\":8}]";
        String chores = "[{\"id\":1,\"name\":\"Water lemon tree\",\"nextDueDate\":\"2030-01-01\"}]";
        TaskData data = TaskData.parse(users, chores);
        TaskAction.Context session = new TaskAction.Context();
        TaskData.Task task = data.tasks.get(0);
        TaskData refreshed = TaskData.parse(users, chores);
        TaskData unrelated = TaskData.parse(users, chores.replace("]", ",{\"id\":2,\"assignedTo\":42}]"));
        for (int filter : new int[]{-1, 0}) {
            TaskAction action = new TaskAction(session, data, task, filter, filter == 0);
            check(action.resolve(session, refreshed, filter) == refreshed.tasks.get(0)
                && action.canSubmit(session, refreshed, filter, 8),
                "Fresh objects for the same task, occurrence and circle keep a confirmed choice valid");
            check(action.canSubmit(session, unrelated, filter, 8),
                "Another task and its placeholder owner do not disturb this confirmation");
            check(!action.canSubmit(session, refreshed, filter, 0)
                && !action.canSubmit(session, refreshed, filter, 9), "Revalidate the actor on the latest snapshot");
            int otherFilter = filter == 0 ? -1 : 0;
            check(!action.canSubmit(session, refreshed, otherFilter, 8),
                "Changing between Everyone and Anyone invalidates even a still-eligible choice");
            check(!action.canSubmit(new TaskAction.Context(), refreshed, filter, 8),
                "Matching IDs across accounts never authorize a write");
            for (String changed : new String[]{"[]", chores.replace("2030-01-01", "2030-01-02"),
                    chores.replace("2030-01-01", ""), chores.replace("lemon", "lime"),
                    chores.replace("\"id\":1", "\"id\":1,\"assignedTo\":7")})
                check(action.resolve(session, TaskData.parse(users, changed), filter) == null,
                    "Removed, rescheduled, renamed or reassigned tasks cancel the confirmation");
            for (String changed : new String[]{"[{\"userId\":8}]", users.replace("Alex", "Sam"),
                    users.replace(":7", ":9"), users.replace("]", ",{\"userId\":9}]")})
                check(action.resolve(session, TaskData.parse(changed, chores), filter) == null,
                    "Changes to the picker invalidate the confirmation even if the chosen member remains");
            session.invalidate();
            check(!action.canSubmit(session, refreshed, filter, 8),
                "Returning to the same filter or profile cannot revive a queued action");
        }
        TaskData assigned = TaskData.parse(users, "[{\"id\":2,\"assignedTo\":7}]");
        TaskAction personal = new TaskAction(session, assigned, assigned.tasks.get(0), 7, false);
        check(personal.canSubmit(session, assigned, 7, 7) && !personal.canSubmit(session, assigned, 7, 8),
            "The personal filter still pins the actor when submitting");
    }
    private static void details() throws Exception {
        String users = "[{\"userId\":7}]";
        String chores = "[{\"id\":1,\"name\":\"Water lemon tree\",\"description\":\" <p>Use rainwater.</p> \","
            + "\"points\":3,\"frequencyType\":\"interval\",\"frequency\":2,\"isRolling\":true,"
            + "\"frequencyMetadata\":{\"unit\":\"days\"},\"subTasks\":["
            + "{\"orderId\":2,\"name\":\"Water\",\"completedAt\":null,\"completedBy\":7},"
            + "{\"orderId\":1,\"name\":\"Fill can\",\"completedAt\":\"2026-12-01T01:00:00Z\"},"
            + "null,{}, {\"name\":null},{\"name\":\" \"},{\"name\":\"Store can\",\"orderId\":2}]}]";
        TaskData data = TaskData.parse(users, "{\"res\":" + chores + "}");
        TaskDetails details = data.task(1).details;
        check(details.description.equals("<p>Use rainwater.</p>") && details.points == 3
            && details.recurrence.equals("Every 2 days from completion"), "Read optional details from wrapped chores");
        check(details.subtasks.size() == 3 && details.subtasks.get(0).name.equals("Fill can")
            && details.subtasks.get(1).name.equals("Water") && details.subtasks.get(2).name.equals("Store can"),
            "Skip missing names and preserve server order for equal subtask order IDs");
        check(details.subtasks.get(0).done && !details.subtasks.get(1).done && !details.subtasks.get(2).done,
            "Completion follows the timestamp, independent of the actor field");
        check(Format.rowFact(details).equals("1/3 subtasks")
            && Format.spokenRowFact(details).equals("1 of 3 subtasks done"),
            "Show one fact, preferring progress over points and recurrence");
        TaskData facts = TaskData.parse(users, "[{\"id\":1,\"points\":1,\"frequencyType\":\"weekly\"},"
            + "{\"id\":2,\"points\":4},{\"id\":3,\"points\":0,\"frequencyType\":\"daily\",\"isRolling\":true},"
            + "{\"id\":4,\"points\":1.5,\"frequencyType\":\"once\"},"
            + "{\"id\":5,\"subTasks\":[{\"name\":\"Fill can\"}]},"
            + "{\"id\":6,\"subTasks\":[{\"name\":\"Fill can\",\"completedAt\":\"2026-12-01T01:00:00Z\"}]}]");
        check(Format.rowFact(facts.task(1).details).equals("1 point")
            && Format.rowFact(facts.task(2).details).equals("4 points"), "Use the task's point value when available");
        check(Format.rowFact(facts.task(3).details).equals("Daily from completion"),
            "Keep rolling schedule context and skip zero points on rows");
        check(Format.rowFact(facts.task(4).details).isEmpty() && Format.rowFact(TaskDetails.EMPTY).isEmpty(),
            "Omit non-repeating schedules, invalid point values and missing cached details");
        check(Format.rowFact(facts.task(5).details).equals("1 subtask left")
            && Format.rowFact(facts.task(6).details).equals("1 subtask done"),
            "Distinguish pending and finished steps even on single-step tasks");
        TaskData updated = TaskData.parse(users, chores.replace("<p>Use rainwater.</p>", "Use tap water."));
        check(updated.resolve(data.task(1), data.members).details.description.equals("Use tap water."),
            "Details follow an instruction edit on the same occurrence");
        check(TaskData.parse("[]", chores).resolve(data.task(1), data.members) == null
            && TaskData.parse(users, "[]").resolve(data.task(1), data.members) == null,
            "Dismiss details if the circle changes or the task disappears");
        TaskDetails absent = TaskData.parse(users, "[{\"id\":2,\"description\":null,\"points\":null,"
            + "\"frequencyType\":\"unknown\",\"subTasks\":null}]").task(2).details;
        check(absent.description.isEmpty() && absent.recurrence.isEmpty() && absent.points == null
            && absent.subtasks.isEmpty(), "Omit absent and unknown fields without rejecting the list");
        for (String type : new String[]{"once", "no_repeat", "daily", "weekly", "monthly", "yearly",
                "adaptive", "days_of_the_week", "day_of_the_month", "trigger", "always"}) {
            check(!TaskData.parse(users, "[{\"id\":3,\"frequencyType\":\"" + type + "\"}]")
                .task(3).details.recurrence.isEmpty(), "Recognize " + type + " schedules");
        }
        check(TaskData.parse(users, chores.replace("days", "unknown")).task(1).details.recurrence.isEmpty()
            && TaskData.parse(users, chores.replace("\"frequency\":2", "\"frequency\":0"))
                .task(1).details.recurrence.isEmpty(), "Never guess an incomplete or invalid interval");
    }
    private static void cache() throws Exception {
        File directory = Files.createTempDirectory("donetick-cache-test").toFile();
        File snapshot = new File(directory, "tasks-v1.json");
        try {
            TaskCache cache = new TaskCache(directory.toString(), "https://example.com/", "secret-a");
            check(cache.load() == null, "Missing cache is safe");
            TaskData data = TaskData.parse("[{\"userId\":1,\"displayName\":\"Mo\",\"image\":\"/avatar\"}]",
                "[{\"id\":7,\"name\":\"Test\",\"assignedTo\":1,\"nextDueDate\":\"2030-01-01T10:00:00Z\"},"
                + "{\"id\":8,\"description\":\"Private note\",\"subTasks\":[{\"name\":\"Private step\"}],"
                + "\"frequencyType\":\"daily\",\"points\":5}]");
            cache.save(data);
            TaskData restored = cache.load();
            check(restored != null && restored.fetchedAt == data.fetchedAt, "Cache preserves last successful update time");
            check(restored.people.get(0).name.equals("Mo") && restored.people.get(0).image.equals("/avatar"), "Cached member metadata");
            check(restored.tasks.get(0).due.equals(data.tasks.get(0).due) && restored.tasks.get(1).due == null, "Cached due and undated tasks");
            check(restored.count(1) == 1 && restored.count(0) == 1 && restored.count(-1) == 2, "Cached task counts rebuilt");
            check(restored.ownerIds()[0].equals("1") && restored.ownerLabels()[0].equals("Mo (id: 1)"), "Picker shows name, stores user ID");
            String disk = new String(Files.readAllBytes(snapshot.toPath()), StandardCharsets.UTF_8);
            check(!disk.contains("secret-a"), "Cache never stores API token");
            check(!disk.contains("Private") && !disk.contains("daily") && !disk.contains("points")
                && restored.task(8).details == TaskDetails.EMPTY, "Keep live task details off disk");
            cache.save(TaskData.parse("[{\"userId\":1}]", "[{\"id\":7,\"assignedTo\":42}]"));
            restored = cache.load();
            check(restored.canAct(restored.tasks.get(0), -1, 1) && !restored.canAct(restored.tasks.get(0), -1, 42)
                && restored.ownerIds().length == 1, "Cache distinguishes active members from placeholder owners");
            org.json.JSONObject legacy = new org.json.JSONObject(
                new String(Files.readAllBytes(snapshot.toPath()), StandardCharsets.UTF_8));
            org.json.JSONArray people = legacy.getJSONArray("people");
            for (int i = 0; i < people.length(); i++) people.getJSONObject(i).remove("activeMember");
            Files.write(snapshot.toPath(), legacy.toString().getBytes(StandardCharsets.UTF_8));
            restored = cache.load();
            check(restored.people.size() == 2 && restored.count(42) == 1 && restored.ownerIds().length == 0
                && restored.eligibleActors(restored.tasks.get(0), -1).isEmpty(),
                "Legacy snapshots stay visible without granting action or recognition choices");
            check(new TaskCache(directory.toString(), "https://example.com/", "secret-b").load() == null && !snapshot.exists(), "Credential change deletes old account cache");
            cache.save(data);
            check(new TaskCache(directory.toString(), "https://other.example/", "secret-a").load() == null, "Server change isolates cache");
            Files.write(snapshot.toPath(), "broken".getBytes(StandardCharsets.UTF_8));
            check(cache.load() == null && !snapshot.exists(), "Corrupt cache discarded");
            try (RandomAccessFile out = new RandomAccessFile(snapshot, "rw")) { out.setLength(8 * 1024 * 1024 + 1); }
            check(cache.load() == null && !snapshot.exists(), "Oversized cache discarded");
            cache.save(data);
            check(cache.load() != null, "Cache recovers after invalid data");
        } finally {
            for (File file : directory.listFiles()) file.delete();
            directory.delete();
        }
    }
    private static void dates() {
        Long epoch = TaskData.parseDue("2026-01-02T10:00:00Z");
        check(epoch != null, "RFC3339 UTC");
        check(epoch.equals(TaskData.parseDue("2026-01-02T12:00:00+02:00")), "Timezone offsets");
        check(TaskData.parseDue("2026-01-02T10:00:00.123456789Z") - epoch == 123, "Nanoseconds truncated");
        check(TaskData.parseDue("2026-01-02T10:00:00.1Z") - epoch == 100, "Tenths parsed correctly");
        check(TaskData.parseDue("2026-01-02T10:00:00.12Z") - epoch == 120, "Hundredths parsed correctly");
        check(TaskData.parseDue("2026-01-02") != null, "Date only");
        check(TaskData.parseDue("not a date") == null && TaskData.parseDue("null") == null, "Invalid dates");
        check(TaskData.parseDue("2026-02-30T00:00:00Z") == null, "Invalid calendar date");
        check(TaskData.parseDue("2026-01-02T00:00:00Zgarbage") == null, "Trailing text rejected");
    }
    private static void dailyProgress() throws Exception {
        TimeZone zone = TimeZone.getTimeZone("America/New_York");
        long midnight = TaskData.parseDue("2026-11-01T00:00:00-04:00");
        long now = TaskData.parseDue("2026-11-01T23:59:59-05:00");
        String first = "{\"id\":11,\"choreId\":7,\"status\":1,\"assignedTo\":9,\"completedBy\":2,"
            + "\"performedAt\":\"2026-11-01T04:00:00Z\",\"points\":5}";
        String repeat = "{\"id\":12,\"choreId\":7,\"status\":1,\"assignedTo\":null,\"completedBy\":2,"
            + "\"performedAt\":\"2026-11-01T01:30:00.123456789-04:00\",\"points\":null}";
        String shared = "{\"id\":13,\"status\":1,\"completedBy\":3,\"points\":1,"
            + "\"performedAt\":\"2026-11-01T01:30:00-05:00\"}";
        String last = "{\"id\":14,\"status\":1,\"completedBy\":4,\"performedAt\":\"2026-11-02T04:59:59Z\"}";
        String yesterday = first.replace("11,", "15,").replace("04:00:00Z", "03:59:59.999Z");
        String future = last.replace("14,", "16,").replace("04:59:59Z", "05:00:00Z");
        StringBuilder rows = new StringBuilder(String.join(",", first, first, repeat, shared, last, yesterday, future));
        for (int status : new int[]{0, 2, 3, 4, 5, 6})
            rows.append(",").append(first.replace("11,", (20 + status) + ",").replace("status\":1", "status\":" + status));
        DailyProgress progress = DailyProgress.parse("{\"res\":[" + rows + "]}", now, zone);
        check(progress.publishDelay(now) == 0, "Never wait for a completion on the next local day");
        String near = "{\"res\":[" + last + "]}";
        DailyProgress skew = DailyProgress.parse(near, now - 750, zone);
        check(skew.publishDelay(now - 750) == 750 && skew.publishDelay(now) == 0
            && "1 done today".equals(skew.label(Mode.TODAY, 4, midnight)),
            "Wait for the local clock before publishing a just-confirmed completion");
        DailyProgress later = DailyProgress.parse(near, now - 60000, zone);
        check(later.publishDelay(now - 60000) == 0 && "0 done today".equals(later.label(Mode.TODAY, 4, midnight)),
            "Ignore future entries outside the brief clock skew allowance");
        check("4 done today · 6 pts".equals(progress.label(Mode.TODAY, -1, midnight)),
            "Count distinct completed history IDs through now, including both repeated hours of a 25-hour day");
        check("2 done today · 5 pts".equals(progress.label(Mode.FAMILY, 2, midnight)),
            "The actor gets credit for each recurrence, with points only when recorded");
        check("1 done today · 1 pt".equals(progress.label(Mode.TODAY, 3, midnight)), "Singular point");
        check("1 done today".equals(progress.label(Mode.TODAY, 4, midnight)), "Omit unavailable points");
        check(progress.done(2, midnight) == 2 && progress.points(2, midnight) == 5L,
            "My Space reports confirmed completions and recorded points separately");
        check(progress.done(99, midnight) == 0 && progress.points(99, midnight) == null
            && progress.points(4, midnight) == null, "Unknown earnings remain distinct from explicit zero");
        check(progress.done(2, midnight + 1) == -1 && progress.points(2, midnight + 1) == null,
            "Do not show another day's totals");
        check("0 done today".equals(progress.label(Mode.TODAY, 9, midnight)), "Assignee does not get actor credit");
        check(progress.label(Mode.TODAY, 0, midnight).isEmpty()
            && progress.label(Mode.AGENDA, -1, midnight).isEmpty(), "No progress for Anyone or Agenda");
        check(progress.label(Mode.FAMILY, -1, now + 1000).isEmpty(), "Old totals disappear at midnight");
        for (String empty : new String[]{"{\"res\":null}", "{\"res\":[]}"})
            check("0 done today".equals(DailyProgress.parse(empty, now, zone).label(Mode.TODAY, -1, midnight)),
                "A successful empty history is distinct from unavailable history");

        long spring = TaskData.parseDue("2026-03-08T23:45:00-04:00");
        String previous = first.replace("2026-11-01T04:00:00Z", "2026-03-07T23:59:59-05:00");
        String today = shared.replace("2026-11-01T01:30:00-05:00", "2026-03-08T00:00:00-05:00")
            .replace("points\":1", "points\":0");
        DailyProgress shortDay = DailyProgress.parse("{\"res\":[" + previous + "," + today + "]}", spring, zone);
        check("1 done today · 0 pts".equals(shortDay.label(Mode.TODAY, -1, TaskData.parseDue("2026-03-08T05:00:00Z"))),
            "Use midnight on a short day, and preserve explicit zero points");

        for (String invalid : new String[]{"{}", "null", "[]", "{\"res\":{}}", "{\"res\":[]}oops",
                "{\"res\":[" + first + ",{}]}", "{\"res\":[{\"status\":\"1\"}]}",
                "{\"res\":[" + first.replace("\"id\":11,", "") + "]}",
                "{\"res\":[" + first.replace("completedBy\":2", "completedBy\":0") + "]}",
                "{\"res\":[" + first.replace("T04:00:00Z", "") + "]}",
                "{\"res\":[" + first.replace("points\":5", "points\":1.5") + "]}"}) {
            try {
                DailyProgress.parse(invalid, now, zone);
                throw new AssertionError("Unexpected progress for " + invalid);
            } catch (Exception expected) { checks++; }
        }
    }
    private static void quickAdd() throws Exception {
        Map<String, Object> user = profile("a", "", false);
        check(FaceFocus.nonGuestId(null).isEmpty() && FaceFocus.nonGuestId(user).isEmpty(), "Unknown profiles cannot add");
        user.put("role", Collections.singletonMap("id", "household"));
        check(FaceFocus.nonGuestId(user).equals("a"), "Quick Add works without a face or profile mapping");
        user.put("isGuest", true);
        check(FaceFocus.nonGuestId(user).isEmpty(), "Guests cannot add");
        user.remove("isGuest");
        check(FaceFocus.nonGuestId(user).isEmpty(), "Missing guest state hides Quick Add");
        user.put("isGuest", false);
        for (String id : new String[]{"  ", "Guest", null}) {
            user.put("id", id);
            check(FaceFocus.nonGuestId(user).isEmpty(), "Require a known non-guest profile ID");
        }

        TaskData data = TaskData.parse("[{\"id\":7,\"displayName\":\"Alex\"}]", "[]");
        TimeZone zone = TimeZone.getTimeZone("America/New_York");
        long due = QuickAdd.localTime(zone, 2026, Calendar.MARCH, 8, 3, 15);
        try {
            QuickAdd.localTime(zone, 2026, Calendar.MARCH, 8, 2, 15);
            throw new AssertionError("Missing local time accepted");
        } catch (IllegalArgumentException expected) { checks++; }
        try {
            new QuickAdd(" \t \u00a0 ", null, null);
            throw new AssertionError("Empty task accepted");
        } catch (IllegalArgumentException expected) { checks++; }
        QuickAdd assigned = new QuickAdd("  Water 🍋  ", data.member(7), due);
        check(assigned.canSubmit(data, false)
            && !assigned.canSubmit(TaskData.parse("[{\"id\":7,\"displayName\":\"Sam\"}]", "[]"), false)
            && !assigned.canSubmit(TaskData.parse("[]", "[{\"id\":1,\"assignedTo\":7}]"), false),
            "Recheck the selected assignee after a refresh, excluding inferred owners");
        check(QuickAdd.parsePoints(" ") == 0 && QuickAdd.parsePoints("0") == 0
            && QuickAdd.parsePoints("1000") == 1000, "Optional points match the Donetick editor");
        for (String invalid : new String[]{"-1", "1.5", "10x", "1001", "99999999999"}) {
            try {
                QuickAdd.parsePoints(invalid);
                throw new AssertionError("Invalid points accepted");
            } catch (IllegalArgumentException expected) { checks++; }
        }
        for (int[] invalid : new int[][]{{-1, 0}, {5, 0}, {0, -1}, {0, 1001}}) {
            try {
                new QuickAdd("Test", null, null, QuickAdd.Repeat.ONCE, invalid[0], invalid[1], "");
                throw new AssertionError("Invalid priority or points in request");
            } catch (IllegalArgumentException expected) { checks++; }
        }
        for (QuickAdd.Repeat repeat : Arrays.asList(QuickAdd.Repeat.DAILY, QuickAdd.Repeat.WEEKLY, QuickAdd.Repeat.MONTHLY)) {
            try {
                new QuickAdd("Test", null, null, repeat, 0, 0, "");
                throw new AssertionError("Recurring task without a first due date");
            } catch (IllegalArgumentException expected) { checks++; }
            JSONObject recurring = new QuickAdd("Test", null, due, repeat, 4, 0, "  ").body();
            check(recurring.getString("frequencyType").equals(repeat.name().toLowerCase(Locale.ROOT))
                && recurring.getInt("frequency") == 1 && recurring.getInt("priority") == 4
                && !recurring.has("description") && !recurring.has("points") && !recurring.has("assignedTo"),
                "Simple shared recurrence with no optional text or points");
        }
        QuickAdd weekly;
        TimeZone previous = TimeZone.getDefault();
        try {
            TimeZone.setDefault(zone);
            weekly = new QuickAdd("Water", data.member(7), due, QuickAdd.Repeat.WEEKLY, 1,
                5, "  <b> & berries\r\nUse a cup  ");
        } finally { TimeZone.setDefault(previous); }
        check(!weekly.canSubmit(data, false) && weekly.canSubmit(data, true), "Creating points needs separate opt-in");

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicInteger writes = new AtomicInteger(), status = new AtomicInteger(200);
        AtomicReference<String> response = new AtomicReference<>("{\"res\":11,\"warnings\":[\"note\"]}");
        AtomicReference<String> sent = new AtomicReference<>();
        server.createContext("/proxy/api/v1/chores/", e -> {
            writes.incrementAndGet();
            boolean valid = "POST".equals(e.getRequestMethod())
                && "/proxy/api/v1/chores/".equals(e.getRequestURI().toString())
                && "test-secret".equals(e.getRequestHeaders().getFirst("secretkey"))
                && "application/json".equals(e.getRequestHeaders().getFirst("Content-Type"))
                && e.getRequestHeaders().getFirst("X-Impersonate-User-ID") == null;
            try (Scanner input = new Scanner(e.getRequestBody(), "UTF-8").useDelimiter("\\A")) {
                sent.set(input.next());
            }
            reply(e, valid ? status.get() : 400, response.get());
        });
        server.start();
        try {
            DonetickClient client = new DonetickClient("http://127.0.0.1:" + server.getAddress().getPort() + "/proxy", "test-secret");
            check(client.create(assigned) == TaskAction.Result.ADDED, "Create uses the token owner and accepts a numeric ID");
            JSONObject task = new JSONObject(sent.get());
            check(task.getString("name").equals("Water 🍋") && task.getString("frequencyType").equals("once")
                && task.getString("nextDueDate").equals("2026-03-08T07:15:00Z")
                && task.getString("assignStrategy").equals("keep_last_assigned")
                && task.getInt("assignedTo") == 7 && task.getJSONArray("assignees").length() == 1
                && task.getJSONArray("assignees").getJSONObject(0).getInt("userId") == 7,
                "Send the one-time task with its local due time and chosen member");
            QuickAdd shared = new QuickAdd("Plant seeds", null, null);
            client.create(shared);
            task = new JSONObject(sent.get());
            check(task.getString("assignStrategy").equals("no_assignee") && !task.has("assignedTo")
                && !task.has("assignees") && !task.has("nextDueDate") && task.getInt("priority") == 0
                && !task.has("points") && !task.has("description") && !task.has("frequencyMetadata"),
                "Anyone can be undated without any extra fields");
            client.create(weekly);
            task = new JSONObject(sent.get());
            check(task.getString("frequencyType").equals("weekly")
                && task.getJSONObject("frequencyMetadata").getString("timezone").equals("America/New_York")
                && task.getString("nextDueDate").equals("2026-03-08T07:15:00Z") && task.getInt("assignedTo") == 7
                && task.getInt("points") == 5 && task.getInt("priority") == 1
                && task.getString("description").equals("<p>&lt;b&gt; &amp; berries</p><p>Use a cup</p>"),
                "Repeat in the device time zone and escape literal instructions for Donetick");
            for (int code : new int[]{403, 408, 500, 202}) {
                status.set(code);
                try {
                    client.create(shared);
                    throw new AssertionError("Unexpected Quick Add success");
                } catch (IOException error) {
                    check((error instanceof DonetickClient.Rejected) == (code == 403),
                        "Read back after an ambiguous write");
                    if (code == 403) check(error.getMessage().contains("chores:write"), "Explain missing create permission");
                }
            }
            status.set(200);
            for (String invalid : new String[]{"{}", "{\"res\":0}", "{\"res\":\"11\"}",
                    "{\"res\":1.5}", "{\"res\":11}oops", "{\"res\":11,\"error\":true}"}) {
                response.set(invalid);
                fails(() -> client.create(shared), "confirm");
            }
            check(writes.get() == 13, "Never replay an uncertain create");
        } finally { server.stop(0); }
    }

    private static void network() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        HttpServer external = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ExecutorService handlers = Executors.newFixedThreadPool(4);
        server.setExecutor(handlers);
        CountDownLatch bothRequests = new CountDownLatch(2);
        AtomicBoolean probeParallel = new AtomicBoolean(true);
        AtomicInteger code = new AtomicInteger(200), tokenSeen = new AtomicInteger(), externalToken = new AtomicInteger(), redirectHits = new AtomicInteger();
        server.createContext("/prefix/eapi/v1/circle/members", e -> {
            if (probeParallel.get() && !awaitBoth(bothRequests)) { reply(e, 503, "Requests were sequential"); return; }
            if ("test-secret".equals(e.getRequestHeaders().getFirst("secretkey"))) tokenSeen.incrementAndGet();
            reply(e, code.get(), "[{\"userId\":1,\"displayName\":\"Alex\"}]");
        });
        server.createContext("/prefix/eapi/v1/chore", e -> {
            if (probeParallel.get() && !awaitBoth(bothRequests)) { reply(e, 503, "Requests were sequential"); return; }
            if ("test-secret".equals(e.getRequestHeaders().getFirst("secretkey"))) tokenSeen.incrementAndGet();
            String details = "includeSubtasks=true".equals(e.getRequestURI().getQuery())
                ? ",\"subTasks\":[{\"name\":\"Step\"}]" : "";
            reply(e, 200, "[{\"id\":1,\"name\":\"Test\",\"assignedTo\":1" + details + "}]");
        });
        AtomicInteger historyCode = new AtomicInteger(403);
        server.createContext("/prefix/api/v1/chores/history", e -> {
            boolean valid = "GET".equals(e.getRequestMethod())
                && "test-secret".equals(e.getRequestHeaders().getFirst("secretkey"))
                && e.getRequestHeaders().getFirst("X-Impersonate-User-ID") == null
                && "limit=2&members=true".equals(e.getRequestURI().getQuery());
            reply(e, valid ? historyCode.get() : 400, "{\"res\":null}");
        });
        AtomicInteger writes = new AtomicInteger();
        AtomicReference<String> response = new AtomicReference<>("{\"res\":{\"id\":1,\"status\":0}}");
        server.createContext("/prefix/api/v1/chores/1/", e -> {
            boolean valid = "POST".equals(e.getRequestMethod())
                && "test-secret".equals(e.getRequestHeaders().getFirst("secretkey"))
                && "7".equals(e.getRequestHeaders().getFirst("X-Impersonate-User-ID"))
                && (e.getRequestURI().getPath().endsWith("/do") || e.getRequestURI().getPath().endsWith("/skip"));
            if (valid) writes.incrementAndGet();
            reply(e, valid ? code.get() : 400, response.get());
        });
        server.createContext("/avatar", e -> {
            if (e.getRequestHeaders().getFirst("secretkey") != null) tokenSeen.incrementAndGet();
            reply(e, 200, "image");
        });
        server.createContext("/redirect", e -> { e.getResponseHeaders().add("Location", "/target"); reply(e, 302, "moved"); });
        server.createContext("/target", e -> { redirectHits.incrementAndGet(); reply(e, 200, "image"); });
        server.createContext("/large", e -> reply(e, 200, new String(new char[1024 * 1024 + 1]).replace('\0', 'x')));
        external.createContext("/photo", e -> {
            if (e.getRequestHeaders().getFirst("secretkey") != null) externalToken.incrementAndGet();
            reply(e, 200, "image");
        });
        server.start(); external.start();
        try {
            String origin = "http://127.0.0.1:" + server.getAddress().getPort();
            DonetickClient client = new DonetickClient(origin + "/prefix/", "test-secret");
            TaskData fetched = client.fetch();
            check(fetched.tasks.size() == 1, "Token API fetch with reverse proxy prefix");
            check(fetched.task(1).details.subtasks.size() == 1, "Request subtasks with the chore list");
            check(bothRequests.getCount() == 0, "Members and chores requests overlap");
            probeParallel.set(false);
            check(tokenSeen.get() == 2, "secretkey header on both API endpoints");
            fails(client::fetchProgress, "403");
            historyCode.set(200);
            check(client.fetchProgress() != null, "History uses the token and circle query through the proxy");
            check(client.avatar("/avatar").length == 5 && tokenSeen.get() == 3, "Same-origin avatar authentication");
            client.avatar("http://127.0.0.1:" + external.getAddress().getPort() + "/photo");
            check(externalToken.get() == 0, "Never leak token to external avatar host");
            fails(() -> client.avatar("/redirect"), "302");
            check(redirectHits.get() == 0, "Redirects not followed");
            fails(() -> client.avatar("/large"), "too large");
            for (int status : new int[]{401, 403, 429, 500}) {
                code.set(status);
                fails(client::fetch, status == 429 ? "rate limit" : Integer.toString(status));
            }
            code.set(200);
            check(client.act(1, 7, false) == TaskAction.Result.COMPLETED
                && TaskAction.Result.COMPLETED.heading("Mo").equals("Completed by Mo"), "Credit confirmed completion");
            check(client.act(1, 7, true) == TaskAction.Result.SKIPPED
                && TaskAction.Result.SKIPPED.heading("Mo").equals("Skipped by Mo"), "A skip is a separate result");
            check(writes.get() == 2, "Complete and skip POST as the chosen actor with proxy prefix");
            fails(() -> client.act(1, -1, false), "Select");
            fails(() -> client.act(1, 0, true), "Select");
            check(writes.get() == 2, "Filter IDs cannot be sent as actors");
            for (int status : new int[]{401, 403, 429, 408, 500}) {
                code.set(status);
                try {
                    client.act(1, 7, false);
                    throw new AssertionError("Expected a failed POST");
                } catch (IOException error) {
                    boolean rejected = status == 401 || status == 403 || status == 429;
                    check((error instanceof DonetickClient.Rejected) == rejected,
                        "Only definite refusals bypass the read after an uncertain write");
                    if (status == 403) check(error.getMessage().contains("impersonation"),
                        "Denied writes explain impersonation permissions");
                }
            }
            code.set(302);
            fails(() -> client.act(1, 7, true), "302");
            check(writes.get() == 8, "Failed writes are not retried");
            code.set(202);
            fails(() -> client.act(1, 7, false), "confirm");
            code.set(200);
            response.set("{\"res\":{\"id\":1,\"status\":3},\"message\":\"Chore completion submitted for approval\"}");
            check(client.act(1, 7, false) == TaskAction.Result.PENDING_APPROVAL
                && TaskAction.Result.PENDING_APPROVAL.heading("Mo").equals("Awaiting approval"),
                "HTTP 200 can mean approval is pending");
            response.set("{\"res\":{\"id\":1,\"status\":3}}");
            check(client.act(1, 7, false) == TaskAction.Result.PENDING_APPROVAL, "Approval status without message");
            for (String uncertain : new String[]{"{}", "not json", "{\"res\":{\"id\":1}}",
                    "{\"res\":{\"id\":2,\"status\":0}}", "{\"res\":{\"id\":1,\"status\":4}}",
                    "{\"res\":{\"id\":1,\"status\":0,\"requireApproval\":true}}"}) {
                response.set(uncertain);
                fails(() -> client.act(1, 7, false), "confirm");
            }
            fails(() -> new DonetickClient("file:///etc/passwd", "t"), "valid http(s)");
            fails(() -> new DonetickClient("https://user:pass@example.com", "t"), "valid http(s)");
            fails(() -> new DonetickClient("https://example.com?token=t", "t"), "valid http(s)");
            fails(() -> new DonetickClient(origin, " "), "API token");
            fails(() -> new DonetickClient("https://example.com", "t").avatar("http://example.com/photo"), "Unsafe");
            fails(() -> client.avatar("file:///tmp/image.png"), "Unsafe");
            Thread.currentThread().interrupt();
            fails(client::fetch, "");
            Thread.interrupted();
        } finally { server.stop(0); external.stop(0); handlers.shutdownNow(); }
    }
    private static boolean awaitBoth(CountDownLatch requests) {
        requests.countDown();
        try { return requests.await(5, TimeUnit.SECONDS); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
    }
}
