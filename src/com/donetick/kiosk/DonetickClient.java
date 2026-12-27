// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.TimeZone;
import java.util.concurrent.*;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

final class DonetickClient {
    private static final String UNCONFIRMED = "Couldn’t confirm the action.";

    /** Explicit refusal. A timeout or server error could instead follow a committed write. */
    static final class Rejected extends IOException {
        Rejected(String message) { super(message); }
    }
    final URL base;
    private final String token;
    DonetickClient(String address, String token) throws IOException {
        try {
            URI uri = new URI(address.trim());
            String scheme = uri.getScheme();
            if (!("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                    || uri.getHost() == null || uri.getUserInfo() != null
                    || uri.getQuery() != null || uri.getFragment() != null)
                throw new Exception();
            this.base = new URL(address.trim().replaceAll("/+$", "") + "/");
        } catch (Exception e) { throw new IOException("Enter a valid http(s) Donetick server URL (without credentials or query)."); }
        if (token.trim().isEmpty()) throw new IOException("Add your Donetick API token in plugin settings.");
        this.token = token.trim();
    }
    TaskData fetch() throws Exception {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        ExecutorService requests = Executors.newFixedThreadPool(2);
        Future<String> members = requests.submit(() -> json("eapi/v1/circle/members"));
        Future<String> chores = requests.submit(() -> json("eapi/v1/chore?includeSubtasks=true"));
        try {
            return TaskData.parse(members.get(), chores.get());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException();
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) throw (Exception) cause;
            throw new IOException("Unable to load Donetick", cause);
        } finally {
            members.cancel(true); chores.cancel(true);
            requests.shutdownNow();
        }
    }
    DailyProgress fetchProgress() throws Exception {
        // The server filters by rolling days since updated_at. Include the entire 25-hour local day.
        String body = json("api/v1/chores/history?limit=2&members=true");
        return DailyProgress.parse(body, System.currentTimeMillis(), TimeZone.getDefault());
    }
    private String json(String path) throws IOException {
        return new String(request(new URL(base, path), true, 4 * 1024 * 1024), StandardCharsets.UTF_8);
    }
    Rewards fetchRewards(int member) throws Exception {
        return new Rewards(member, json("api/v1/rewards"), json("api/v1/rewards/redemptions"));
    }
    /** Recheck the quote shown in the dialog against the live member and store. */
    boolean stillAvailable(Rewards.Item item, TaskData.Person claimant) throws Exception {
        Rewards live = fetchRewards(claimant.id);
        TaskData.Person member = TaskData.parse(json("eapi/v1/circle/members"), "[]").member(claimant.id);
        return live.canRequest(member, item) && member.name.equals(claimant.name)
            && member.balance.equals(claimant.balance);
    }
    Rewards.Status redeem(Rewards.Item item, int member) throws IOException {
        if (member <= 0 || item == null) throw new Rejected("Select a linked profile before redeeming.");
        try {
            byte[] payload = new JSONObject().put("userId", member).toString().getBytes(StandardCharsets.UTF_8);
            byte[] body = request(new URL(base, "api/v1/rewards/" + item.id + "/redeem"),
                true, 1024 * 1024, payload, 0);
            return Rewards.response(new String(body, StandardCharsets.UTF_8), member, item);
        } catch (IOException e) {
            throw e;
        } catch (Exception malformed) {
            throw new IOException(UNCONFIRMED, malformed);
        }
    }
    TaskAction.Result act(int task, int actor, boolean skip) throws IOException {
        if (task <= 0 || actor <= 0) throw new IOException("Select a Donetick user before changing a task.");
        byte[] body = request(new URL(base, "api/v1/chores/" + task + (skip ? "/skip" : "/do")), true,
                4 * 1024 * 1024, "{}".getBytes(StandardCharsets.UTF_8), actor);
        // /do also returns HTTP 200 for submissions awaiting approval. The response
        // is the updated chore (status resets to 0), not a history entry.
        try {
            JSONTokener json = new JSONTokener(new String(body, StandardCharsets.UTF_8));
            JSONObject reply = new JSONObject(json);
            JSONObject chore = reply.getJSONObject("res");
            if (json.nextClean() != 0 || reply.has("error") || !Integer.valueOf(task).equals(chore.opt("id")))
                throw new IOException(UNCONFIRMED);
            Object status = chore.opt("status");
            if (!skip && (Integer.valueOf(3).equals(status)
                    || "Chore completion submitted for approval".equals(reply.opt("message"))))
                return TaskAction.Result.PENDING_APPROVAL;
            if (!Integer.valueOf(0).equals(status) || reply.has("message") || (!skip && chore.optBoolean("requireApproval")))
                throw new IOException(UNCONFIRMED);
            return skip ? TaskAction.Result.SKIPPED : TaskAction.Result.COMPLETED;
        } catch (JSONException malformed) {
            throw new IOException(UNCONFIRMED, malformed);
        }
    }
    TaskAction.Result create(QuickAdd task) throws IOException {
        try {
            byte[] body = request(new URL(base, "api/v1/chores/"), true, 1024 * 1024,
                task.body().toString().getBytes(StandardCharsets.UTF_8), 0);
            JSONTokener json = new JSONTokener(new String(body, StandardCharsets.UTF_8));
            JSONObject reply = new JSONObject(json);
            Object id = reply.opt("res");
            if (json.nextClean() != 0 || reply.has("error") || !(id instanceof Integer || id instanceof Long)
                    || ((Number) id).longValue() <= 0) throw new IOException(UNCONFIRMED);
            return TaskAction.Result.ADDED;
        } catch (JSONException malformed) {
            throw new IOException(UNCONFIRMED, malformed);
        }
    }
    byte[] avatar(String path) throws IOException {
        URL url = new URL(base, path);
        if (!("https".equals(url.getProtocol()) || "http".equals(url.getProtocol()))
                || ("https".equals(base.getProtocol()) && !"https".equals(url.getProtocol())))
            throw new IOException("Unsafe avatar URL");
        return request(url, sameOrigin(base, url), 1024 * 1024);
    }
    static boolean sameOrigin(URL a, URL b) {
        return a.getProtocol().equalsIgnoreCase(b.getProtocol()) && a.getHost().equalsIgnoreCase(b.getHost())
                && (a.getPort() < 0 ? a.getDefaultPort() : a.getPort()) == (b.getPort() < 0 ? b.getDefaultPort() : b.getPort());
    }
    private byte[] request(URL url, boolean authenticated, int limit) throws IOException {
        return request(url, authenticated, limit, null, 0);
    }
    private byte[] request(URL url, boolean authenticated, int limit, byte[] post, int actor) throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod(post == null ? "GET" : "POST");
        if (actor > 0) connection.setRequestProperty("X-Impersonate-User-ID", Integer.toString(actor));
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(10000);
        // Never forward an API token to a redirect target.
        connection.setInstanceFollowRedirects(false);
        if (authenticated) connection.setRequestProperty("secretkey", token);
        connection.setRequestProperty("Accept", "application/json, image/*");
        try {
            if (post != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                connection.setFixedLengthStreamingMode(post.length);
                try (OutputStream out = connection.getOutputStream()) { out.write(post); }
            }
            int code = connection.getResponseCode();
            if (code == 401) throw new Rejected("Donetick rejected the API token (401). Check plugin settings.");
            if (post != null && url.getPath().endsWith("/redeem")) {
                if (code == 403) throw new Rejected("Check rewards:redeem and permission to request for this member.");
                if (code == 400) throw new Rejected("Request declined. Check your points and circle membership.");
                if (code == 404) throw new Rejected("This reward is no longer available.");
            }
            if (code == 403 && post != null && actor == 0)
                throw new Rejected("Donetick denied Quick Add (403). Check the token’s chores:write permission.");
            if (code == 403) throw new Rejected("Donetick denied access (403). Check Plus access, token permissions, and admin/manager impersonation rights.");
            if (code == 429) throw new Rejected("Donetick rate limit reached. Increase the refresh interval.");
            if (post != null && code >= 400 && code < 500 && code != 408)
                throw new Rejected("Donetick rejected the action (HTTP " + code + "). Refresh and check the task.");
            if (code < 200 || code >= 300) throw new IOException("Donetick request failed (HTTP " + code + "). Check the server URL and API availability.");
            if (post != null && code != HttpURLConnection.HTTP_OK) throw new IOException(UNCONFIRMED);
            if (connection.getContentLengthLong() > limit) throw new IOException("Donetick response is too large.");
            try (InputStream in = connection.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                    if (out.size() + count > limit) throw new IOException("Donetick response is too large.");
                    out.write(buffer, 0, count);
                }
                return out.toByteArray();
            }
        } finally { connection.disconnect(); }
    }
}
