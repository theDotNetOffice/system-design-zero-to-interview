// Ep 05 · Load Balancers and Proxies — tiny HTTP load balancer (JDK only, Java 17+)
//   java LoadBalancer.java          -> 3 backends (:5001-5003) + LB on :8080, round robin
//   java LoadBalancer.java --test   -> self-test
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public class LoadBalancer {
    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(500)).build();

    static HttpServer backend(int port, int delayMs) throws IOException {
        var s = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        s.setExecutor(Executors.newCachedThreadPool());
        s.createContext("/", ex -> {
            String path = ex.getRequestURI().getPath();
            String body;
            if (path.equals("/health")) body = "healthy";
            else {
                try { Thread.sleep(delayMs); } catch (InterruptedException ignored) {}
                String client = Optional.ofNullable(ex.getRequestHeaders().getFirst("X-Forwarded-For")).orElse("direct");
                body = "Hello from :" + port + " · client " + client;
            }
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
        });
        s.start();
        return s;
    }

    static final class Destination {
        final String url; volatile boolean healthy = true; final AtomicInteger active = new AtomicInteger(); int fails, oks;
        Destination(String url) { this.url = url; }
    }

    final List<Destination> dests = new ArrayList<>();
    final String policy; final AtomicLong rr = new AtomicLong();

    LoadBalancer(List<String> urls, String policy) { urls.forEach(u -> dests.add(new Destination(u))); this.policy = policy; }

    synchronized Destination pick() {
        var pool = dests.stream().filter(d -> d.healthy).toList();
        if (pool.isEmpty()) throw new IllegalStateException("no healthy destinations");
        Destination d = policy.equals("least")
                ? pool.stream().min(Comparator.comparingInt(x -> x.active.get())).get()   // least connections
                : pool.get((int) (rr.getAndIncrement() % pool.size()));                     // round robin
        d.active.incrementAndGet();
        return d;
    }

    void checkOnce() {                                   // active health check: 3 fails -> out, 2 oks -> back
        for (var d : dests) {
            boolean ok;
            try {
                ok = HTTP.send(HttpRequest.newBuilder(URI.create(d.url + "/health")).timeout(Duration.ofMillis(500)).build(),
                        HttpResponse.BodyHandlers.ofString()).statusCode() == 200;
            } catch (Exception e) { ok = false; }
            if (ok) { d.fails = 0; d.oks++; if (!d.healthy && d.oks >= 2) { d.healthy = true; System.out.println("[lb] " + d.url + " -> Healthy"); } }
            else { d.oks = 0; d.fails++; if (d.healthy && d.fails >= 3) { d.healthy = false; System.out.println("[lb] " + d.url + " -> Unhealthy"); } }
        }
    }

    String forward(String path, String clientIp) throws Exception {
        var d = pick();
        try {
            var req = HttpRequest.newBuilder(URI.create(d.url + path)).header("X-Forwarded-For", clientIp).build();
            return HTTP.send(req, HttpResponse.BodyHandlers.ofString()).body();
        } finally { d.active.decrementAndGet(); }
    }

    HttpServer proxy(int port) throws IOException {
        var s = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        s.setExecutor(Executors.newCachedThreadPool());
        s.createContext("/", ex -> {
            int code = 200; String body;
            try { body = forward(ex.getRequestURI().getPath(), ex.getRemoteAddress().getAddress().getHostAddress()); }
            catch (Exception e) { code = 502; body = "502 Bad Gateway: " + e.getMessage(); }
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(code, b.length); ex.getResponseBody().write(b); ex.close();
        });
        s.start();
        return s;
    }

    static String get(int port) throws Exception {
        return HTTP.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/")).build(), HttpResponse.BodyHandlers.ofString()).body();
    }
    static String who(int port) throws Exception { return get(port).split(" ")[2]; }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--test")) { test(); return; }
        for (int p : new int[]{5001, 5002, 5003}) backend(p, 0);
        var lb = new LoadBalancer(List.of("http://127.0.0.1:5001", "http://127.0.0.1:5002", "http://127.0.0.1:5003"), "round_robin");
        Executors.newSingleThreadScheduledExecutor().scheduleAtFixedRate(lb::checkOnce, 0, 5, TimeUnit.SECONDS);
        lb.proxy(8080);
        System.out.println("LB on http://127.0.0.1:8080 (round robin) · Ctrl+C to stop");
        for (int i = 0; i < 6; i++) System.out.println(get(8080));
    }

    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); }

    static void test() throws Exception {
        var backs = new HashMap<Integer, HttpServer>();
        for (int p : new int[]{5201, 5202, 5203}) backs.put(p, backend(p, p == 5202 ? 300 : 0));
        var urls = List.of("http://127.0.0.1:5201", "http://127.0.0.1:5202", "http://127.0.0.1:5203");

        var lb = new LoadBalancer(urls, "round_robin"); lb.proxy(8281);
        var got = new ArrayList<String>(); for (int i = 0; i < 6; i++) got.add(who(8281));
        check(got.equals(List.of(":5201", ":5202", ":5203", ":5201", ":5202", ":5203")), got.toString());
        System.out.println("round robin       " + got);

        var lb2 = new LoadBalancer(urls, "least"); lb2.proxy(8282);
        var pool = Executors.newFixedThreadPool(8); var counts = new ConcurrentHashMap<String, Integer>();
        var fs = new ArrayList<Future<?>>();
        for (int i = 0; i < 30; i++) fs.add(pool.submit(() -> { try { counts.merge(who(8282), 1, Integer::sum); } catch (Exception e) { throw new RuntimeException(e); } }));
        for (var f : fs) f.get(); pool.shutdown();
        check(counts.getOrDefault(":5202", 0) < counts.get(":5201") && counts.getOrDefault(":5202", 0) < counts.get(":5203"), counts.toString());
        System.out.println("least connections " + new TreeMap<>(counts));

        backs.get(5203).stop(0);
        for (int i = 0; i < 3; i++) lb.checkOnce();
        var set = new TreeSet<String>(); for (int i = 0; i < 6; i++) set.add(who(8281));
        check(set.equals(new TreeSet<>(List.of(":5201", ":5202"))), set.toString());
        System.out.println("server 3 down     " + set);

        backs.put(5203, backend(5203, 0));
        for (int i = 0; i < 2; i++) lb.checkOnce();
        set.clear(); for (int i = 0; i < 6; i++) set.add(who(8281));
        check(set.size() == 3, set.toString());
        System.out.println("server 3 back     " + set);
        check(get(8281).contains("client 127.0.0.1"), "X-Forwarded-For");
        System.out.println("all Ep 05 checks passed ✔");
        System.exit(0);
    }
}
