// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import java.util.*;

/** Main-thread policy with an injected monotonic clock; no Android or camera dependency. */
final class FaceSwitch {
    static final long STABLE_MILLIS = 3000, PROMPT_MILLIS = 5000;
    private final FaceFocus focus;
    private TaskData data;
    private final Map<String, Long> suppressed = new HashMap<>();
    private String person = "";
    private long since, resetAt = -1;
    private boolean automatic, manualHold;
    private String profileId, profilePerson = "";
    private boolean guest;
    int selected = -1;
    String pending = "";
    long promptVersion;
    private long pendingUntil = -1;

    FaceSwitch(FaceFocus focus) { this.focus = focus; }

    /** Identity comes from the host. Display names and colors can change without switching profiles. */
    boolean profile(Map<String, Object> user) {
        if (!focus.profiles) return false;
        if (user == null) user = Collections.emptyMap();
        Object id = user.get("id"), entity = user.get("personEntity");
        String nextId = id instanceof String || id instanceof Number ? id.toString() : "";
        boolean nextGuest = !Boolean.FALSE.equals(user.get("isGuest"));
        String nextPerson = !nextGuest && entity instanceof String ? ((String) entity).trim() : "";
        if (nextId.equals(profileId) && nextPerson.equals(profilePerson) && nextGuest == guest) return false;
        profileId = nextId;
        profilePerson = nextPerson;
        guest = nextGuest;
        manualHold = false;
        selected = profileMember();
        return true;
    }

    private int profileMember() {
        Integer owner = mappedMember(profilePerson);
        return owner == null ? -1 : owner;
    }

    /** Saved mappings can outlive a person's membership. Manual owner filters can still show their tasks. */
    void updateMembers(TaskData data) {
        this.data = data;
        if (focus.profiles && !manualHold) selected = profileMember();
        if (automatic && data.member(selected) == null) {
            automatic = false;
            selected = -1;
            resetAt = -1;
        }
        if (!pending.isEmpty() && mappedMember(pending) == null) clearPrompt();
    }

    private Integer mappedMember(String key) {
        Integer id = focus.owners.get(key);
        return id != null && data != null && data.member(id) != null ? id : null;
    }

    /** Report a change immediately, even during the dwell time before a filter switch. */
    boolean observe(String recognized, long now, boolean interactive) {
        String next = focus.enabled && focus.owners.containsKey(recognized) ? recognized : "";
        boolean changed = !next.equals(person);
        if (changed) {
            if (suppressed.containsKey(person)) suppressed.put(person, now);
            Long absentSince = suppressed.get(next);
            // Brief primary-person flicker must not re-arm a dismissed prompt.
            if (absentSince != null && absentSince >= 0 && now - absentSince >= STABLE_MILLIS)
                suppressed.remove(next);
            else if (absentSince != null) suppressed.put(next, -1L);
            person = next;
            since = now;
            clearPrompt();
        }
        advance(now, interactive);
        return changed;
    }

    void advance(long now, boolean interactive) {
        if (!focus.enabled) return;
        if (!pending.isEmpty() && (!interactive || now >= pendingUntil)) clearPrompt();
        Integer owner = mappedMember(person);
        if (owner != null || !automatic) resetAt = -1;
        else if (resetAt < 0) resetAt = now + focus.resetMillis;
        if (resetAt >= 0 && now >= resetAt) {
            resetAt = -1;
            if (automatic) { selected = -1; automatic = false; suppressed.clear(); }
        }
        if (owner == null || owner == selected || now - since < STABLE_MILLIS || suppressed.containsKey(person)) return;
        if (selected == -1 && !manualHold) {
            selected = owner;
            automatic = true;
        } else if (interactive) {
            pending = person;
            promptVersion++;
            pendingUntil = now + PROMPT_MILLIS;
            suppressed.put(person, -1L); // Expiration is a decline, never an automatic switch.
        }
    }

    void manual(int owner) {
        selected = owner;
        automatic = false;
        manualHold = true;
        resetAt = -1;
        clearPrompt();
        if (!person.isEmpty()) suppressed.put(person, -1L);
    }

    void confirm(String expected, long version, long now, boolean interactive) {
        advance(now, interactive);
        if (pending.isEmpty() || promptVersion != version || !pending.equals(expected) || !person.equals(expected)) return;
        Integer owner = mappedMember(expected);
        if (owner == null) return;
        selected = owner;
        automatic = true;
        manualHold = false;
        clearPrompt();
    }

    void dismiss() { clearPrompt(); }
    /** A manual filter can suppress switching without clearing the person currently at the kiosk. */
    int recognizedMember(long now) {
        if (!focus.enabled || now - since < STABLE_MILLIS) return -1;
        Integer owner = mappedMember(person);
        return owner == null ? -1 : owner;
    }
    /** In Everyone or Anyone, offer the active identity for explicit confirmation. */
    int suggestedMember(long now) {
        return focus.profiles ? profileMember() : recognizedMember(now);
    }
    int pendingOwner() { return focus.owners.getOrDefault(pending, -1); }
    /** Whether the current selection came from recognition rather than a tap, for the board's badge. */
    boolean isAutomatic() { return automatic; }
    /** Milliseconds left on the confirmation window, for the board's countdown. 0 when nothing is pending. */
    long promptRemaining(long now) { return pending.isEmpty() ? 0 : Math.max(0, pendingUntil - now); }

    long nextDeadline(boolean interactive) {
        long deadline = resetAt >= 0 ? resetAt : Long.MAX_VALUE;
        if (!pending.isEmpty()) deadline = Math.min(deadline, pendingUntil);
        Integer owner = mappedMember(person);
        if (owner != null && owner != selected && !suppressed.containsKey(person)
                && (interactive || (selected == -1 && !manualHold)))
            deadline = Math.min(deadline, since + STABLE_MILLIS);
        return deadline;
    }

    private void clearPrompt() { pending = ""; pendingUntil = -1; }
}
