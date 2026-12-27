// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import java.util.*;

/** Profile and recognition filters share a Home Assistant person mapping. */
final class FaceFocus {
    final boolean profiles, enabled;
    final long resetMillis;
    final Map<String, Integer> owners = new HashMap<>();

    FaceFocus(Map<String, Object> settings) {
        profiles = Boolean.TRUE.equals(settings.get("profileFocus"));
        // Never subscribe to vision while following profiles, even for guests.
        enabled = !profiles && Boolean.TRUE.equals(settings.get("faceFocus"));
        Object delay = settings.get("faceResetSeconds");
        double seconds = delay instanceof Number ? ((Number) delay).doubleValue() : 30;
        resetMillis = (long) ((Double.isFinite(seconds) ? Math.max(5, Math.min(300, seconds)) : 30) * 1000);
        Object rows = settings.get("faceMappings");
        Set<String> duplicates = new HashSet<>();
        if (rows instanceof List) for (Object row : (List<?>) rows) {
            if (!(row instanceof Map)) continue;
            Map<?, ?> mapping = (Map<?, ?>) row;
            Object person = mapping.get("person"), owner = mapping.get("owner");
            if (!(person instanceof String) || !(owner instanceof String)) continue;
            String key = ((String) person).trim();
            if (!key.matches("person\\.[a-z0-9_]+")) continue;
            try {
                int id = Integer.parseInt(((String) owner).trim());
                if (id <= 0) continue;
                if (owners.containsKey(key)) duplicates.add(key);
                owners.put(key, id);
            } catch (NumberFormatException ignored) { }
        }
        for (String key : duplicates) owners.remove(key); // Ambiguous mappings never select a person.
    }

    /** A known non-guest profile is required for card previews and Quick Add. */
    static String nonGuestId(Map<?, ?> user) {
        if (user == null || !Boolean.FALSE.equals(user.get("isGuest"))) return "";
        Object id = user.get("id"), role = user.get("role");
        Object roleId = role instanceof Map ? ((Map<?, ?>) role).get("id") : null;
        if (!(roleId instanceof Number || roleId instanceof String) || roleId.toString().trim().isEmpty()) return "";
        String value = id instanceof String || id instanceof Number ? id.toString().trim() : "";
        return "guest".equalsIgnoreCase(value) ? "" : value;
    }

    /** My Space always follows the signed-in profile, even when the board uses manual filters. */
    int personalOwner(Map<?, ?> user) {
        if (nonGuestId(user).isEmpty()) return -1;
        Object person = user.get("personEntity");
        return person instanceof String ? owners.getOrDefault(((String) person).trim(), -1) : -1;
    }

    String person(Map<String, Object> state) {
        if (!enabled || !Boolean.TRUE.equals(state.get("enabled")) || Boolean.FALSE.equals(state.get("present"))) return "";
        Object primary = state.get("atKiosk");
        if (!(primary instanceof Map)) return "";
        // Mappings use the Home Assistant entity, not the Ground Control ID or name.
        Object person = ((Map<?, ?>) primary).get("person");
        return person instanceof String ? (String) person : "";
    }
}
