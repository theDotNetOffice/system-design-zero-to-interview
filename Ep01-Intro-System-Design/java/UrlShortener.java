// System Design Ep 1 - functional vs non-functional requirements (Java, JDK only, Java 17+)
// Functional:     POST /shorten -> short code,  GET /{code} -> 302 redirect (or 404)
// Non-functional: latency logged for every request, fixed-window rate limit (100 requests / minute -> 429)
// Run:  java UrlShortener.java      (single-file source launch)
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class UrlShortener {
    static final int PORT = 5000;
    // FR: short code -> long URL (in memory for now)
    static final ConcurrentHashMap<String, String> store = new ConcurrentHashMap<>();
    // NFR: availability - max 100 requests per minute
    static FixedWindowLimiter limiter = new FixedWindowLimiter(100, 60_000);

    static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    static final SecureRandom RNG = new SecureRandom();
    static final Pattern URL_FIELD = Pattern.compile("\"url\"\\s*:\\s*\"([^\"]*)\"");

    static final class FixedWindowLimiter {
        private final int limit; private final long windowMs;
        private long start = System.currentTimeMillis(); private int count = 0;
        FixedWindowLimiter(int limit, long windowMs) { this.limit = limit; this.windowMs = windowMs; }
        synchronized boolean allow() {
            long now = System.currentTimeMillis();
            if (now - start >= windowMs) { start = now; count = 0; }
            if (count >= limit) return false;
            count++;
            return true;
        }
    }

    static String newCode() {
        StringBuilder sb = new StringBuilder(7);
        for (int i = 0; i < 7; i++) sb.append(ALPHABET.charAt(RNG.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    static boolean isValidUrl(String url) {
        try {
            URI u = new URI(url);
            return u.isAbsolute() && ("http".equals(u.getScheme()) || "https".equals(u.getScheme())) && u.getHost() != null;
        } catch (Exception e) { return false; }
    }

    static int send(HttpExchange ex, int status, String json, String location) throws IOException {
        if (location != null) ex.getResponseHeaders().add("Location", location);
        byte[] data = json == null ? new byte[0] : json.getBytes(StandardCharsets.UTF_8);
        if (json != null) ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, data.length == 0 ? -1 : data.length);
        if (data.length > 0) ex.getResponseBody().write(data);
        ex.close();
        return status;
    }

    static int handle(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod(), path = ex.getRequestURI().getPath();
        if (!limiter.allow()) return send(ex, 429, "{\"error\":\"Too Many Requests\"}", null);
        if ("POST".equals(method) && "/shorten".equals(path)) {               // FR 1: create a short link
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Matcher m = URL_FIELD.matcher(body);
            String url = m.find() ? m.group(1) : null;
            if (url == null || !isValidUrl(url)) return send(ex, 400, "{\"error\":\"Invalid URL\"}", null);
            String code = newCode();
            while (store.putIfAbsent(code, url) != null) code = newCode();    // edge case: collision -> retry
            return send(ex, 201, "{\"shortUrl\":\"http://localhost:" + PORT + "/" + code + "\"}", "/" + code);
        }
        if ("GET".equals(method)) {                                           // FR 2: redirect
            String url = store.get(path.substring(1));
            return url == null ? send(ex, 404, "{\"error\":\"Not Found\"}", null) : send(ex, 302, null, url);
        }
        return send(ex, 405, "{\"error\":\"Method Not Allowed\"}", null);
    }

    static HttpServer start(int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", ex -> {
            long started = System.nanoTime();                                  // NFR: latency - measure every request
            int status = handle(ex);
            System.out.printf("%s %s -> %d in %d ms%n", ex.getRequestMethod(), ex.getRequestURI().getPath(),
                    status, (System.nanoTime() - started) / 1_000_000);
        });
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();
        return server;
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--test")) { SelfTest.run(); return; }
        start(PORT);
        System.out.println("Now listening on: http://localhost:" + PORT);
    }
}

class SelfTest {
    static void run() throws Exception {
        UrlShortener.limiter = new UrlShortener.FixedWindowLimiter(5, 60_000);
        var server = UrlShortener.start(5056);
        var client = java.net.http.HttpClient.newBuilder().followRedirects(java.net.http.HttpClient.Redirect.NEVER).build();
        var base = "http://127.0.0.1:5056";
        var post = java.net.http.HttpRequest.newBuilder(URI.create(base + "/shorten"))
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"url\":\"https://learn.microsoft.com/aspnet\"}")).build();
        var r1 = client.send(post, java.net.http.HttpResponse.BodyHandlers.ofString());
        check(r1.statusCode() == 201, "create -> 201");
        String code = r1.headers().firstValue("Location").orElseThrow().substring(1);
        var get = java.net.http.HttpRequest.newBuilder(URI.create(base + "/" + code)).build();
        var r2 = client.send(get, java.net.http.HttpResponse.BodyHandlers.discarding());
        check(r2.statusCode() == 302 && r2.headers().firstValue("Location").orElse("").equals("https://learn.microsoft.com/aspnet"), "redirect -> 302");
        check(client.send(java.net.http.HttpRequest.newBuilder(URI.create(base + "/nope123")).build(), java.net.http.HttpResponse.BodyHandlers.discarding()).statusCode() == 404, "unknown -> 404");
        var bad = java.net.http.HttpRequest.newBuilder(URI.create(base + "/shorten")).POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"url\":\"not-a-url\"}")).build();
        check(client.send(bad, java.net.http.HttpResponse.BodyHandlers.discarding()).statusCode() == 400, "invalid -> 400");
        check(client.send(get, java.net.http.HttpResponse.BodyHandlers.discarding()).statusCode() == 302, "5th request allowed");
        check(client.send(get, java.net.http.HttpResponse.BodyHandlers.discarding()).statusCode() == 429, "6th request -> 429");
        server.stop(0);
        System.out.println("all tests passed");
        System.exit(0);
    }
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
}
