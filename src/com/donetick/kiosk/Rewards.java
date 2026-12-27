// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

/** A live catalog and only the current member's requests. Never written to TaskCache. */
final class Rewards {
    static final class Item {
        final int id, cost;
        final String name, description;
        final boolean automatic;

        Item(JSONObject row) throws Exception {
            id = positive(row, "id");
            cost = positive(row, "pointsCost");
            name = title(row, "name");
            description = row.opt("description") instanceof String ? row.getString("description").trim() : "";
            automatic = (Boolean) row.get("autoApprove");
        }

        boolean matches(Item other) {
            return other != null && id == other.id && cost == other.cost && automatic == other.automatic
                && name.equals(other.name) && description.equals(other.description);
        }
    }

    enum Status { PENDING, APPROVED, REJECTED }

    static final class Entry {
        final int id, rewardId, cost;
        final String name;
        final Status status;
        final Long requestedAt;

        Entry(JSONObject row) throws Exception {
            id = positive(row, "id");
            rewardId = positive(row, "rewardId");
            cost = positive(row, "pointsCost");
            name = title(row, "rewardName");
            int state = (Integer) row.get("status");
            if (state < 0 || state >= Status.values().length) throw new IllegalArgumentException();
            status = Status.values()[state];
            requestedAt = TaskData.parseDue(row.optString("requestedAt", ""));
        }
    }

    final int member;
    final List<Item> catalog;
    final List<Entry> history;

    Rewards(int member, String catalogBody, String historyBody) throws Exception {
        if (member <= 0) throw new IllegalArgumentException();
        this.member = member;
        List<Item> items = new ArrayList<>();
        Set<Integer> ids = new HashSet<>();
        JSONArray rows = rows(catalogBody);
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            if (!Boolean.TRUE.equals(row.opt("isActive"))) continue;
            Item item = new Item(row);
            if (!ids.add(item.id)) throw new IllegalArgumentException();
            items.add(item);
        }
        items.sort(Comparator.comparingInt(item -> item.cost));
        catalog = Collections.unmodifiableList(items);

        List<Entry> entries = new ArrayList<>();
        rows = rows(historyBody);
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            // Admin tokens can return the whole circle, including other people's notes.
            if (positive(row, "userId") == member) entries.add(new Entry(row));
        }
        entries.sort(Comparator.comparingInt((Entry entry) -> entry.id).reversed());
        history = Collections.unmodifiableList(entries);
    }

    boolean pending(int reward) {
        for (Entry entry : history)
            if (entry.rewardId == reward && entry.status == Status.PENDING) return true;
        return false;
    }

    boolean canRequest(TaskData.Person person, Item choice) {
        if (person == null || person.id != member || !person.activeMember || person.balance == null
                || choice == null || person.balance < choice.cost || pending(choice.id)) return false;
        for (Item item : catalog) if (item.matches(choice)) return true;
        return false;
    }

    private static JSONArray rows(String body) throws Exception {
        JSONTokener parser = new JSONTokener(body);
        Object result = parser.nextValue();
        if (parser.nextClean() != 0) throw new IllegalArgumentException();
        return result == JSONObject.NULL ? new JSONArray() : (JSONArray) result;
    }

    private static int positive(JSONObject row, String key) throws Exception {
        int value = (Integer) row.get(key);
        if (value <= 0) throw new IllegalArgumentException();
        return value;
    }

    private static String title(JSONObject row, String key) throws Exception {
        String name = ((String) row.get(key)).trim();
        if (name.isEmpty()) throw new IllegalArgumentException();
        return name;
    }

    static Status response(String body, int member, Item item) throws Exception {
        JSONTokener parser = new JSONTokener(body);
        JSONObject reply = new JSONObject(parser);
        JSONObject row = reply.getJSONObject("res");
        Entry entry = new Entry(row);
        if (parser.nextClean() != 0 || reply.has("error") || positive(row, "userId") != member
                || entry.rewardId != item.id || entry.cost != item.cost || !entry.name.equals(item.name)
                || entry.status == Status.REJECTED) throw new IllegalArgumentException();
        return entry.status;
    }
}
