// System Design Ep 4 - stateful vs stateless cart service (Java 17+, JDK only)
// Stateful : each instance keeps carts in its OWN memory  -> two instances disagree.
// Stateless: each instance reads/writes a SHARED store     -> any instance returns the same cart.
// (In production the shared store is Redis; here SharedStore is an interface with an in-memory stand-in.)
// Run:  java CartApi.java --test      (starts two instances on random ports, both modes)
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class CartApi {
    interface SharedStore { String get(String key); void set(String key, String value); }      // e.g. Redis GET / SET EX 1800
    static class MemoryStore implements SharedStore {
        private final ConcurrentHashMap<String, String> map = new ConcurrentHashMap<>();
        public String get(String k) { return map.get(k); }
        public void set(String k, String v) { map.put(k, v); }
    }

    static HttpServer start(int port, boolean stateless, SharedStore store) throws IOException {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        String name = ":" + s.getAddress().getPort();
        Map<String, List<String>> carts = new ConcurrentHashMap<>();          // STATEFUL: this instance's memory
        s.createContext("/cart/", ex -> {
            String[] p = ex.getRequestURI().getPath().split("/");              // ["", "cart", user, item?]
            String user = p[2];
            List<String> cart;
            if (ex.getRequestMethod().equals("POST")) {
                String item = p[3];
                if (!stateless) { cart = carts.computeIfAbsent(user, u -> Collections.synchronizedList(new ArrayList<>())); cart.add(item); }
                else {                                                         // STATELESS: read -> modify -> write
                    cart = decode(store.get("cart:" + user)); cart.add(item); store.set("cart:" + user, String.join(",", cart));
                }
            } else cart = stateless ? decode(store.get("cart:" + user)) : carts.getOrDefault(user, List.of());
            reply(ex, "{\"server\":\"" + name + "\",\"cart\":" + toJson(cart) + "}");
        });
        s.start();
        return s;
    }
    static List<String> decode(String v) { return v == null || v.isEmpty() ? new ArrayList<>() : new ArrayList<>(List.of(v.split(","))); }
    static String toJson(List<String> l) { return "[" + String.join(",", l.stream().map(x -> "\"" + x + "\"").toList()) + "]"; }
    static void reply(HttpExchange ex, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json"); ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
    }

    static final HttpClient HTTP = HttpClient.newHttpClient();
    static String call(String method, HttpServer s, String path) throws Exception {
        var req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + s.getAddress().getPort() + path)).method(method, HttpRequest.BodyPublishers.noBody()).build();
        return HTTP.send(req, HttpResponse.BodyHandlers.ofString()).body();
    }

    public static void main(String[] args) throws Exception {
        // stateful: two servers, two different truths
        HttpServer a = start(0, false, null), b = start(0, false, null);
        call("POST", a, "/cart/priya/phone"); call("POST", b, "/cart/priya/cover");
        String ga = call("GET", a, "/cart/priya"), gb = call("GET", b, "/cart/priya");
        System.out.println("stateful : " + ga + "  " + gb);
        check(ga.endsWith("[\"phone\"]}") && gb.endsWith("[\"cover\"]}"), "stateful instances should disagree");
        a.stop(0); b.stop(0);
        // stateless: shared store -> same cart anywhere, even after one instance dies
        SharedStore store = new MemoryStore();
        a = start(0, true, store); b = start(0, true, store);
        call("POST", a, "/cart/priya/phone"); call("POST", b, "/cart/priya/cover");
        ga = call("GET", a, "/cart/priya");
        a.stop(0);                                                             // kill instance 1
        gb = call("GET", b, "/cart/priya");
        System.out.println("stateless: " + ga + "  " + gb);
        check(ga.endsWith("[\"phone\",\"cover\"]}") && gb.endsWith("[\"phone\",\"cover\"]}"), "stateless instances should agree");
        b.stop(0);
        System.out.println("all tests passed");
    }
    static void check(boolean ok, String msg) { if (!ok) throw new AssertionError(msg); }
}
