// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.*;

/** Immutable API snapshot. assignedTo is the current owner, not the rotation pool. */
final class TaskData {
    static final class Person {
        final int id;
        final String name, image;
        final boolean activeMember;
        final Integer balance; // Only live circle data can establish a spendable balance.
        Person(int id, String name, String image, boolean activeMember) {
            this(id, name, image, activeMember, null);
        }
        private Person(int id, String name, String image, boolean activeMember, Integer balance) {
            this.balance = balance;
            this.id = id; this.name = name; this.image = image; this.activeMember = activeMember;
        }
    }
    static final class Task {
        final int id, owner;
        final String name;
        final Long due;
        final TaskDetails details;
        Task(int id, int owner, String name, Long due) {
            this(id, owner, name, due, TaskDetails.EMPTY);
        }
        Task(int id, int owner, String name, Long due, TaskDetails details) {
            this.id = id; this.owner = owner; this.name = name; this.due = due;
            this.details = details;
        }
    }
    final List<Person> people;
    final List<Person> members;
    final List<Task> tasks;
    final long fetchedAt;
    private final Map<Integer, Integer> counts = new HashMap<>();
    private final Map<Integer, Person> owners = new HashMap<>();
    private final Map<Integer, Task> tasksById = new HashMap<>();
    TaskData(List<Person> people, List<Task> tasks) { this(people, tasks, System.currentTimeMillis()); }
    TaskData(List<Person> people, List<Task> tasks, long fetchedAt) {
        this.people = Collections.unmodifiableList(new ArrayList<>(people));
        this.tasks = Collections.unmodifiableList(new ArrayList<>(tasks));
        this.fetchedAt = fetchedAt;
        List<Person> active = new ArrayList<>();
        for (Person p : people) {
            owners.put(p.id, p);
            if (p.activeMember && p.id > 0) active.add(p);
        }
        members = Collections.unmodifiableList(active);
        for (Task t : tasks) {
            counts.put(t.owner, count(t.owner) + 1);
            tasksById.put(t.id, t);
        }
    }
    Task task(int id) { return tasksById.get(id); }
    /** A recurring chore can keep its ID while moving to the next occurrence. */
    Task resolve(Task shown, List<Person> previousMembers) {
        Task current = task(shown.id);
        if (current == null || current.owner != shown.owner || !current.name.equals(shown.name)
                || !Objects.equals(current.due, shown.due) || previousMembers.size() != members.size()) return null;
        for (Person previous : previousMembers) {
            Person person = member(previous.id);
            if (person == null || !person.name.equals(previous.name)) return null;
        }
        return current;
    }
    int count(int owner) { return owner == -1 ? tasks.size() : counts.getOrDefault(owner, 0); }
    Person member(int id) {
        Person person = owners.get(id);
        return id > 0 && person != null && person.activeMember ? person : null;
    }
    /** Only a task from this snapshot can be acted on. Personal filters pin the actor to the owner. */
    List<Person> eligibleActors(Task task, int filter) {
        if (task == null || task.id <= 0 || tasksById.get(task.id) != task) return Collections.emptyList();
        if (filter == -1) return members;
        if (task.owner != filter) return Collections.emptyList();
        if (filter == 0) return members;
        Person owner = member(filter);
        return owner == null ? Collections.emptyList() : Collections.singletonList(owner);
    }
    boolean canAct(Task task, int filter, int actor) {
        Person person = member(actor);
        return person != null && eligibleActors(task, filter).contains(person);
    }
    Person suggestedActor(Task task, int filter, int recognized) {
        List<Person> choices = eligibleActors(task, filter);
        if (choices.isEmpty()) return null;
        if (filter > 0) return member(filter);
        Person person = member(recognized);
        return person != null ? person : member(task.owner);
    }
    String[] ownerIds() {
        String[] ids = new String[Math.min(members.size(), 200)];
        for (int i = 0; i < ids.length; i++) ids[i] = Integer.toString(members.get(i).id);
        return ids;
    }
    String[] ownerLabels() {
        String[] labels = new String[Math.min(members.size(), 200)];
        for (int i = 0; i < labels.length; i++) {
            Person p = members.get(i);
            String suffix = " (id: " + p.id + ")";
            labels[i] = p.name.substring(0, Math.min(p.name.length(), 80 - suffix.length())) + suffix;
        }
        return labels;
    }
    static JSONArray array(String body) throws Exception {
        Object value = new JSONTokener(body).nextValue();
        if (value instanceof JSONArray) return (JSONArray) value;
        if (value instanceof JSONObject && ((JSONObject) value).opt("res") instanceof JSONArray)
            return ((JSONObject) value).getJSONArray("res");
        // Go encodes a nil slice as null.
        if (value == JSONObject.NULL) return new JSONArray();
        throw new IllegalArgumentException("Unexpected Donetick response format");
    }
    static TaskData parse(String members, String chores) throws Exception {
        List<Person> people = new ArrayList<>();
        JSONArray users = array(members);
        Set<Integer> ids = new HashSet<>();
        for (int i = 0; i < users.length(); i++) {
            JSONObject u = users.getJSONObject(i);
            int id = u.optInt("userId", u.optInt("id", 0));
            if (id <= 0 || !u.optBoolean("isActive", true) || !ids.add(id)) continue;
            String name = u.optString("displayName", "").trim();
            if (name.isEmpty()) name = u.optString("username", "User " + id);
            Object earned = u.opt("points"), used = u.opt("pointsRedeemed");
            Integer balance = null;
            if (earned instanceof Integer && used instanceof Integer && (int) used >= 0)
                balance = (int) earned > (int) used ? (int) earned - (int) used : 0;
            people.add(new Person(id, name, u.optString("image", ""), true, balance));
        }
        people.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        List<Task> tasks = new ArrayList<>();
        JSONArray list = array(chores);
        for (int i = 0; i < list.length(); i++) {
            JSONObject c = list.getJSONObject(i);
            if (!c.optBoolean("isActive", true) || c.optBoolean("isCompleted", false)
                    || c.optBoolean("isArchived", false) || c.optInt("status", 0) == 3) continue;
            int owner = c.optInt("assignedTo", 0);
            tasks.add(new Task(c.getInt("id"), owner, c.optString("name", "Untitled task"),
                    parseDue(c.optString("nextDueDate", "")), new TaskDetails(c)));
            if (owner > 0 && ids.add(owner)) people.add(new Person(owner, "User " + owner, "", false));
        }
        tasks.sort((a, b) -> {
            int order = Long.compare(a.due == null ? Long.MAX_VALUE : a.due,
                                     b.due == null ? Long.MAX_VALUE : b.due);
            if (order == 0) order = a.name.compareToIgnoreCase(b.name);
            return order == 0 ? Integer.compare(a.id, b.id) : order;
        });
        return new TaskData(people, tasks);
    }
    static Long parseDue(String value) {
        if (value == null || value.isEmpty() || "null".equals(value)) return null;
        // RFC3339 nanoseconds from Go, reduced to Java's millisecond precision.
        java.util.regex.Matcher fraction = java.util.regex.Pattern.compile("\\.(\\d+)").matcher(value);
        if (fraction.find()) {
            String millis = (fraction.group(1) + "000").substring(0, 3);
            value = value.substring(0, fraction.start()) + "." + millis + value.substring(fraction.end());
        }
        for (String pattern : new String[]{"yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd"}) {
            SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.ROOT);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            format.setLenient(false);
            ParsePosition position = new ParsePosition(0);
            Date date = format.parse(value, position);
            if (date != null && position.getIndex() == value.length()) return date.getTime();
        }
        return null;
    }
    List<Task> filtered(int owner) {
        List<Task> result = new ArrayList<>();
        for (Task t : tasks) if (owner == -1 || t.owner == owner) result.add(t);
        return result;
    }
    String ownerName(int owner) {
        if (owner == 0) return "Anyone";
        Person person = owners.get(owner);
        return person == null ? "User " + owner : person.name;
    }
}
