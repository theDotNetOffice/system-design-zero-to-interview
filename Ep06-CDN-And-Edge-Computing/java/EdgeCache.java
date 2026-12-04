// Ep 06 · CDN and Edge Computing — origin + tiny edge cache (JDK only, Java 17+)
//   java EdgeCache.java          -> runs the simulation (origin 200 ms away)
//   java EdgeCache.java --test   -> self-test
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.function.DoubleSupplier;

public class EdgeCache {
    static final Map<String, Integer> PRICES = new TreeMap<>(Map.of("phone", 499, "cover", 19, "charger", 29));

    static HttpServer origin(int port, int delayMs) throws Exception {
        var s = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        s.setExecutor(Executors.newCachedThreadPool());
        s.createContext("/", ex -> {
            try { Thread.sleep(delayMs); } catch (InterruptedException ignored) {}
            String p = ex.getRequestURI().getPath(), body, cc, etag = null;
            if (p.startsWith("/static/")) { body = "/* logo */"; cc = "public, max-age=31536000, immutable"; }
            else if (p.equals("/prices")) {
                body = PRICES.toString(); cc = "public, s-maxage=60"; etag = "\"" + sha(body) + "\"";
                if (etag.equals(ex.getRequestHeaders().getFirst("If-None-Match"))) {
                    ex.getResponseHeaders().add("ETag", etag); ex.getResponseHeaders().add("Cache-Control", cc);
                    ex.sendResponseHeaders(304, -1); ex.close(); return;
                }
            } else if (p.equals("/cart")) { body = "{\"items\":[\"phone\",\"cover\"]}"; cc = "private, no-store"; }
            else { ex.sendResponseHeaders(404, -1); ex.close(); return; }
            ex.getResponseHeaders().add("Cache-Control", cc);
            if (etag != null) ex.getResponseHeaders().add("ETag", etag);
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
        });
        s.start();
        return s;
    }

    static String sha(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))).substring(0, 16); }
        catch (Exception e) { throw new RuntimeException(e); }
    }

    static Map<String, String> parseCacheControl(String v) {
        var m = new HashMap<String, String>();
        if (v == null) return m;
        for (var part : v.split(",")) { var kv = part.trim().toLowerCase().split("=", 2); if (!kv[0].isEmpty()) m.put(kv[0], kv.length > 1 ? kv[1] : "true"); }
        return m;
    }

    record Entry(String body, double expires, String etag) {}

    final HttpClient http = HttpClient.newHttpClient();
    final String originUrl; final DoubleSupplier clock;
    final Map<String, Entry> store = new HashMap<>();
    int hits, misses;

    EdgeCache(String originUrl, DoubleSupplier clock) { this.originUrl = originUrl; this.clock = clock; }

    String[] get(String path) throws Exception {                 // returns {body, status}
        String key = originUrl + path; double now = clock.getAsDouble();
        var e = store.get(key);
        if (e != null && e.expires() > now) { hits++; return new String[]{e.body(), "HIT"}; }
        misses++;
        var rb = HttpRequest.newBuilder(URI.create(key));
        if (e != null && e.etag() != null) rb.header("If-None-Match", e.etag());
        var res = http.send(rb.build(), HttpResponse.BodyHandlers.ofString());
        String body = res.statusCode() == 304 ? e.body() : res.body();
        var cc = parseCacheControl(res.headers().firstValue("Cache-Control").orElse(null));
        String ttl = cc.getOrDefault("s-maxage", cc.get("max-age"));
        if (!cc.containsKey("private") && !cc.containsKey("no-store") && ttl != null)
            store.put(key, new Entry(body, now + Double.parseDouble(ttl), res.headers().firstValue("ETag").orElse(null)));
        return new String[]{body, res.statusCode() == 304 ? "REVALIDATED (304)" : "MISS"};
    }

    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--test")) { test(); return; }
        origin(5700, 200);
        var edge = new EdgeCache("http://127.0.0.1:5700", () -> System.nanoTime() / 1e9);
        for (var path : List.of("/static/logo.png", "/cart", "/prices")) {
            edge.hits = edge.misses = 0; long t0 = System.nanoTime();
            for (int i = 0; i < 20; i++) edge.get(path);
            System.out.printf("%-18s 20 requests in %5d ms · hits %d · origin saw %d%n", path, (System.nanoTime() - t0) / 1_000_000, edge.hits, edge.misses);
        }
        System.exit(0);
    }

    static void test() throws Exception {
        double[] now = {0};
        origin(5751, 0);
        var edge = new EdgeCache("http://127.0.0.1:5751", () -> now[0]);
        check(edge.get("/static/logo.png")[1].equals("MISS"), "first miss");
        for (int i = 0; i < 99; i++) check(edge.get("/static/logo.png")[1].equals("HIT"), "hits");
        System.out.println("static   : 1 MISS + 99 HIT ✔");
        edge.misses = 0; for (int i = 0; i < 20; i++) check(edge.get("/cart")[1].equals("MISS"), "cart");
        check(edge.misses == 20, "cart misses");
        System.out.println("cart     : 20 MISS (no-store) ✔");
        check(edge.get("/prices")[0].contains("phone=499"), "price");
        PRICES.put("phone", 449);
        now[0] = 10; var r = edge.get("/prices"); check(r[1].equals("HIT") && r[0].contains("499"), "stale");
        now[0] = 61; r = edge.get("/prices"); check(r[1].equals("MISS") && r[0].contains("449"), "fresh");
        System.out.println("prices   : stale for ≤ 60 s, then fresh ✔");
        now[0] = 200; r = edge.get("/prices"); check(r[1].startsWith("REVALIDATED") && r[0].contains("449"), "304");
        System.out.println("prices   : expired + unchanged → 304 Not Modified ✔");
        System.out.println("all Ep 06 checks passed ✔");
        System.exit(0);
    }
}
