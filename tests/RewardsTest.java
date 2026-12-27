// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.json.JSONObject;

/** Model and loopback HTTP checks. No circle, credentials or Android runtime required. */
final class RewardsTest {
    private static final String ITEM = "{\"id\":4,\"name\":\"Movie\",\"isActive\":true,\"pointsCost\":30,\"autoApprove\":false}";
    private static final String ENTRY = "{\"id\":1,\"rewardId\":4,\"userId\":7,\"pointsCost\":30,\"rewardName\":\"Movie\",\"status\":0}";
    private static final String REPLY = "{\"res\":" + ENTRY + "}";
    private static int checks;
    private static void check(boolean value) {
        checks++;
        if (!value) throw new AssertionError("Rewards check " + checks);
    }

    static int run() throws Exception {
        Map<String,Object> settings = new HashMap<>();
        Map<String,Object> row = new HashMap<>();
        row.put("person", "person.maya");
        row.put("owner", "7");
        settings.put("faceMappings", Collections.singletonList(row));
        FaceFocus focus = new FaceFocus(settings);
        Map<String,Object> user = new HashMap<>();
        user.put("personEntity", "person.maya");
        user.put("id", 1);
        user.put("role", Collections.singletonMap("id", 2));
        check(focus.personalOwner(user) == -1);
        user.put("isGuest", true);
        check(focus.personalOwner(user) == -1);
        user.put("isGuest", false);
        check(!focus.profiles && focus.personalOwner(user) == 7);
        user.put("personEntity", "person.theo");
        check(focus.personalOwner(user) == -1);
        user.put("personEntity", "person.maya");
        settings.put("faceMappings", Arrays.asList(row, row));
        check(new FaceFocus(settings).personalOwner(user) == -1);
        String people = "[{\"userId\":7,\"points\":39,\"pointsRedeemed\":9},"
            + "{\"userId\":8,\"points\":0,\"pointsRedeemed\":9},{\"userId\":9,\"points\":40},"
            + "{\"userId\":10,\"points\":12.5,\"pointsRedeemed\":1}]";
        TaskData data = TaskData.parse(people, "[]");
        TaskData.Person maya = data.member(7);
        check(maya.balance == 30 && data.member(8).balance == 0);
        check(data.member(9).balance == null && data.member(10).balance == null);
        Rewards rewards = new Rewards(7, "[" + ITEM + "," + ITEM.replace("true","false") + "]",
            "[" + ENTRY.replace("\"userId\":7", "\"userId\":8") + "]");
        check(rewards.catalog.size() == 1 && rewards.history.isEmpty());
        Rewards.Item movie = rewards.catalog.get(0);
        check(rewards.canRequest(maya, movie));
        check(!rewards.canRequest(data.member(8), movie));
        check(!rewards.canRequest(new TaskData.Person(7, "Maya", "", true), movie));
        check(!rewards.canRequest(TaskData.parse(people.replace("39","38"), "[]").member(7), movie));
        for (String change : new String[]{ITEM.replace("30","20"), ITEM.replace("Movie","Other"),
                ITEM.replace("false","true"), ITEM.replace("true","false")})
            check(!new Rewards(7, "[" + change + "]", "null").canRequest(maya, movie));
        Rewards pending = new Rewards(7, "[" + ITEM + "]", "[" + ENTRY + "]");
        check(pending.pending(4) && !pending.canRequest(maya, movie));
        for (int i : new int[]{1, 2}) {
            Rewards done = new Rewards(7, "[" + ITEM + "]", "[" + ENTRY.replace(":0}", ":" + i + "}") + "]");
            check(done.canRequest(maya, movie) && done.history.get(0).status == Rewards.Status.values()[i]);
        }
        check(new Rewards(7, "null", "null").catalog.isEmpty());
        for (String broken : new String[]{"{}", "[{}] extra", "[" + ITEM + "," + ITEM + "]", "[" + ITEM.replace("30","3.5") + "]"}) {
            try { new Rewards(7, broken, "[]"); throw new AssertionError("Invalid catalog accepted"); }
            catch (Exception expected) { checks++; }
        }
        http(movie, maya);
        return checks;
    }

    private static void http(Rewards.Item movie, TaskData.Person maya) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicInteger writes = new AtomicInteger(), code = new AtomicInteger(200);
        AtomicReference<String> response = new AtomicReference<>(REPLY);
        AtomicBoolean valid = new AtomicBoolean(true);
        AtomicReference<String> history = new AtomicReference<>("[" + ENTRY + "]");
        AtomicInteger balance = new AtomicInteger(30);
        server.createContext("/eapi/v1/circle/members", exchange -> {
            String members = "[{\"userId\":7,\"points\":" + balance.get() + ",\"pointsRedeemed\":0}]";
            byte[] body = members.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) { out.write(body); }
        });
        server.createContext("/api/v1/rewards", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String body;
            if (!"sample".equals(exchange.getRequestHeaders().getFirst("secretkey"))
                || exchange.getRequestHeaders().containsKey("X-Impersonate-User-ID")) valid.set(false);
            if ("POST".equals(exchange.getRequestMethod())) {
                writes.incrementAndGet();
                String payload = new BufferedReader(new InputStreamReader(exchange.getRequestBody(), StandardCharsets.UTF_8)).readLine();
                JSONObject json = new JSONObject(payload);
                if (!path.equals("/api/v1/rewards/4/redeem") || json.length() != 1 || json.getInt("userId") != 7) valid.set(false);
                body = response.get();
            } else body = path.endsWith("/redemptions") ? history.get() : "[" + ITEM + "]";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(code.get(), bytes.length);
            try (OutputStream out = exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        try {
            DonetickClient client = new DonetickClient("http://127.0.0.1:" + server.getAddress().getPort(), "sample");
            Rewards fetched = client.fetchRewards(7);
            check(fetched.catalog.get(0).matches(movie) && fetched.pending(4));
            check(!client.stillAvailable(movie, maya));
            history.set("[]");
            check(client.stillAvailable(movie, maya));
            balance.incrementAndGet();
            check(!client.stillAvailable(movie, maya) && writes.get() == 0);
            check(client.redeem(movie, 7) == Rewards.Status.PENDING);
            response.set(REPLY.replace(":0}", ":1}"));
            check(client.redeem(movie, 7) == Rewards.Status.APPROVED);
            for (String broken : new String[]{"{}", REPLY + "junk", REPLY.replace(":7,", ":8,"),
                    REPLY.replace(":30,", ":31,"), REPLY.replace(":4,", ":5,"), REPLY.replace(":0}", ":2}")}) {
                response.set(broken);
                try { client.redeem(movie, 7); throw new AssertionError("Unexpected confirmation"); }
                catch (IOException expected) { check(!(expected instanceof DonetickClient.Rejected)); }
            }
            for (int status : new int[]{400, 403, 500}) {
                code.set(status);
                try { client.redeem(movie, 7); throw new AssertionError("Unexpected success"); }
                catch (IOException e) {
                    check((status < 500) == (e instanceof DonetickClient.Rejected));
                    if (status == 403) check(e.getMessage().contains("rewards:redeem"));
                }
            }
            check(valid.get() && writes.get() == 11);
        } finally { server.stop(0); }
    }
}
