package com.krikbuzz.load;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The evaluators' realtime check, run against the live site: 50 fans on the WebSocket,
 * every ball must reach all of them, and one fan drops out and must get every missed ball.
 *
 * Not part of "mvn test". Run it on its own: click the green arrow next to main().
 * Change SITE below if your address is different.
 */
public class LiveLoadTest {
    static final String SITE = "wss://krikbuzz-live-49bk.onrender.com";
    static final int FANS = 50;
    static final int SECONDS = 60;

    /** One test fan: remembers when each ball arrived. */
    static class Fan implements WebSocket.Listener {
        final Map<Integer, Long> arrived = new ConcurrentHashMap<>();
        final List<Integer> order = new CopyOnWriteArrayList<>();
        private final StringBuilder partial = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                String msg = partial.toString();
                partial.setLength(0);
                if (msg.contains("\"type\":\"ball\"")) {
                    Matcher m = Pattern.compile("\"seq\":(\\d+)").matcher(msg);
                    if (m.find()) {
                        int seq = Integer.parseInt(m.group(1));
                        arrived.putIfAbsent(seq, System.nanoTime());
                        order.add(seq);
                    }
                }
            }
            ws.request(1);
            return null;
        }
    }

    static WebSocket connect(HttpClient http, Fan fan, String since) throws Exception {
        String url = SITE + "/ws?matchId=demo" + (since == null ? "" : "&since=" + since);
        return http.newWebSocketBuilder().buildAsync(URI.create(url), fan).get(30, TimeUnit.SECONDS);
    }

    public static void main(String[] args) throws Exception {
        HttpClient http = HttpClient.newHttpClient();
        System.out.println("Connecting " + FANS + " fans to " + SITE + " ...");
        List<Fan> fans = new ArrayList<>();
        List<WebSocket> sockets = new ArrayList<>();
        for (int i = 0; i < FANS; i++) {
            Fan fan = new Fan();
            sockets.add(connect(http, fan, null));
            fans.add(fan);
        }
        // Only balls bowled after every fan is connected are judged.
        int startSeq = 0;
        for (Fan f : fans) for (int seq : f.order) startSeq = Math.max(startSeq, seq);
        System.out.println("All connected (test v2). Judging balls after ball " + startSeq + ". Watching for " + SECONDS + " seconds ...");

        // One extra fan drops out for 10 seconds, then reconnects with its last seq.
        Fan dropper = new Fan();
        WebSocket d = connect(http, dropper, null);
        Thread.sleep(15_000);
        int lastSeen = dropper.order.isEmpty() ? 0 : dropper.order.get(dropper.order.size() - 1);
        d.sendClose(WebSocket.NORMAL_CLOSURE, "test drop").get(5, TimeUnit.SECONDS);
        Thread.sleep(10_000);
        Fan back = new Fan();
        WebSocket b = connect(http, back, String.valueOf(lastSeen));
        Thread.sleep((SECONDS - 25) * 1000L);

        // Skip the first and last judged ball, in case a fan was still receiving it.
        TreeMap<Integer, List<Long>> bySeq = new TreeMap<>();
        final int from = startSeq;
        for (Fan f : fans) f.arrived.forEach((seq, t) -> {
            if (seq > from) bySeq.computeIfAbsent(seq, k -> new ArrayList<>()).add(t);
        });
        if (bySeq.size() < 4) {
            System.out.println("Too few balls arrived. Is the site awake and the simulator on?");
            System.exit(1);
        }
        List<Integer> judged = new ArrayList<>(bySeq.keySet()).subList(1, bySeq.size() - 1);
        int complete = 0;
        long worstSpreadMs = 0;
        List<Long> spreads = new ArrayList<>();
        for (int seq : judged) {
            List<Long> times = bySeq.get(seq);
            if (times.size() == FANS) complete++;
            else System.out.println("Ball " + seq + " reached only " + times.size() + " of " + FANS + " fans");
            long spread = (times.stream().max(Long::compare).get() - times.stream().min(Long::compare).get()) / 1_000_000;
            spreads.add(spread);
            worstSpreadMs = Math.max(worstSpreadMs, spread);
        }
        spreads.sort(Long::compare);

        // Did the reconnecting fan get every ball after lastSeen, in order, with no gaps?
        List<Integer> got = back.order;
        boolean inOrder = true;
        for (int i = 0; i < got.size(); i++) if (got.get(i) != lastSeen + 1 + i) { inOrder = false; break; }

        System.out.println();
        System.out.println("=== Results ===");
        System.out.println("Balls checked:                 " + judged.size());
        System.out.println("Reached all " + FANS + " fans:           " + complete + " of " + judged.size());
        System.out.println("Spread first->last fan (ms):   median " + spreads.get(spreads.size() / 2)
                + ", worst " + worstSpreadMs);
        System.out.println("Reconnect replay:              dropped after ball " + lastSeen + ", got "
                + got.size() + " balls back, " + (inOrder ? "all in order with no gaps" : "GAPS OR WRONG ORDER"));
        boolean pass = complete == judged.size() && worstSpreadMs < 1000 && inOrder && !got.isEmpty();
        System.out.println(pass ? "PASS" : "FAIL");

        for (WebSocket s : sockets) s.abort();
        b.abort();
        System.exit(pass ? 0 : 1);
    }
}
