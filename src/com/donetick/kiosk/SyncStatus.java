// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import java.io.IOException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

/** Board feedback for reads. An action error lasts until acknowledged, even after a successful poll. */
final class SyncStatus {
    static final String OFFLINE = "Offline. Can’t reach Donetick. Check the connection and server URL.";
    final String message, issue;
    final boolean manual, canRetry;
    private final String source;

    SyncStatus(String sync, String action, boolean needsRefresh, boolean manual, boolean configured) {
        this.manual = manual;
        source = sync.isEmpty() ? "Updated " : "Saved ";
        boolean failed = !Format.isProgress(sync);
        canRetry = configured && (failed || !action.isEmpty());
        if (!failed) {
            issue = action.isEmpty() ? "" : "Check task";
            message = action.isEmpty() ? sync : action;
        } else {
            issue = !configured ? "Check settings" : OFFLINE.equals(sync) ? "Offline" : "Sync failed";
            message = (action.isEmpty() ? "" : action + " ") + sync
                + (needsRefresh ? " Refresh before acting again." : "");
        }
    }

    static String error(Exception error) {
        if (error instanceof SocketException || error instanceof SocketTimeoutException || error instanceof UnknownHostException)
            return OFFLINE;
        // Only display messages written by the client, never a raw URL or server response.
        if (error instanceof IOException && error.getMessage() != null && error.getMessage().startsWith("Donetick"))
            return error.getMessage();
        return "Unable to load Donetick. Check the connection, server URL and API response.";
    }

    String label(long fetchedAt, long now) {
        String prefix = manual ? "Refreshing… · " : issue.isEmpty() ? "" : issue + " · ";
        if (fetchedAt <= 0 || fetchedAt > now + 60000L) return prefix + "Update time unknown";
        long minutes = (now - fetchedAt) / 60000L;
        if (minutes < 1) return prefix + source + "just now";
        if (minutes < 60) return prefix + source + minutes + " min ago";
        long hours = minutes / 60;
        if (hours < 24) return prefix + source + hours + (hours == 1 ? " hour ago" : " hours ago");
        long days = hours / 24;
        return prefix + source + days + (days == 1 ? " day ago" : " days ago");
    }
}
