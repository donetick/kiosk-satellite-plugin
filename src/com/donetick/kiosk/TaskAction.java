// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import java.util.List;

/** What the user saw when opening the dialog. Checked again after any fetch ahead of the write. */
final class TaskAction {
    enum Result {
        COMPLETED, SKIPPED, PENDING_APPROVAL, ADDED;

        String heading(String actor) {
            if (this == ADDED) return "Task added";
            if (this == PENDING_APPROVAL) return "Awaiting approval";
            return (this == SKIPPED ? "Skipped by " : "Completed by ") + actor;
        }
    }

    /** One per account session. Main-thread changes also invalidate a write waiting on the worker. */
    static final class Context {
        private volatile long revision;
        long revision() { return revision; }
        void invalidate() { revision++; }
    }

    private final Context context;
    private final long revision;
    private final List<TaskData.Person> members;
    final TaskData.Task task;
    final int filter;
    final boolean skip;

    TaskAction(Context context, TaskData data, TaskData.Task task, int filter, boolean skip) {
        this.context = context;
        this.revision = context.revision;
        this.members = data.members;
        this.task = task;
        this.filter = filter;
        this.skip = skip;
    }

    boolean isCurrent(Context current) {
        return context == current && revision == current.revision;
    }

    TaskData.Task resolve(Context current, TaskData data, int selected) {
        if (!isCurrent(current) || filter != selected || data == null) return null;
        return data.resolve(task, members);
    }

    boolean canSubmit(Context current, TaskData data, int selected, int actor) {
        TaskData.Task candidate = resolve(current, data, selected);
        return candidate != null && data.canAct(candidate, selected, actor);
    }
}
