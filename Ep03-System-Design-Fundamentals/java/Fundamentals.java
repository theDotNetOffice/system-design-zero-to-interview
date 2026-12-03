// System Design Ep 3 - measure latency percentiles (P50/P95/P99) and throughput (Java 17+, JDK only)
// Run:  java Fundamentals.java serve [--lock]     -> API on http://localhost:5000/work
//       java Fundamentals.java test 10            -> load test with 10 concurrent requests
//       java Fundamentals.java --test             -> offline self-test (starts its own API)
import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.*;
import java.util.concurrent.*;

public class Fundamentals {
    static HttpServer startApi(int port, boolean useLock) throws Exception {
        Semaphore gate = new Semaphore(1);
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 512);
        s.createContext("/work", ex -> {
            int ms = ThreadLocalRandom.current().nextInt(1, 51) == 1 ? 300 : ThreadLocalRandom.current().nextInt(20, 61);
            try {
                if (useLock) { gate.acquire(); try { Thread.sleep(ms); } finally { gate.release(); } }   // a lock: ONE at a time
                else Thread.sleep(ms);
            } catch (InterruptedException ignored) { }
            byte[] b = ("{\"ms\":" + ms + "}").getBytes();
            ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
        });
        s.setExecutor(Executors.newFixedThreadPool(200));
        s.start();
        return s;
    }

    static double percentile(List<Double> sorted, double p) { return sorted.get((int) Math.ceil(p / 100 * sorted.size()) - 1); }

    static Map<String, Double> loadTest(String url, int total, int concurrency) throws Exception {
        HttpClient http = HttpClient.newBuilder().executor(Executors.newFixedThreadPool(concurrency)).build();
        List<Double> times = Collections.synchronizedList(new ArrayList<>());
        Semaphore gate = new Semaphore(concurrency);                     // max requests at the same time
        ExecutorService pool = Executors.newFixedThreadPool(concurrency);
        long start = System.nanoTime();
        List<Future<?>> fs = new ArrayList<>();
        for (int i = 0; i < total; i++) fs.add(pool.submit(() -> {
            gate.acquireUninterruptibly();
            try {
                long t = System.nanoTime();
                http.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.discarding());
                times.add((System.nanoTime() - t) / 1e6);
            } catch (Exception e) { throw new RuntimeException(e); }
            finally { gate.release(); }
        }));
        for (Future<?> f : fs) f.get();
        double secs = (System.nanoTime() - start) / 1e9;
        pool.shutdown();
        List<Double> s = new ArrayList<>(times); Collections.sort(s);
        return Map.of("avg", s.stream().mapToDouble(d -> d).average().orElse(0), "p50", percentile(s, 50), "p95", percentile(s, 95),
                "p99", percentile(s, 99), "rps", total / secs);
    }

    static void print(int c, Map<String, Double> r) {
        System.out.printf("concurrency %d: avg %.0f ms%n", c, r.get("avg"));
        System.out.printf("P50 %.0f ms | P95 %.0f ms | P99 %.0f ms%n", r.get("p50"), r.get("p95"), r.get("p99"));
        System.out.printf("throughput %.0f req/s%n", r.get("rps"));
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("serve")) { startApi(5000, List.of(args).contains("--lock")); System.out.println("Now listening on: http://localhost:5000"); return; }
        if (args.length > 0 && args[0].equals("--test")) { selfTest(); System.exit(0); }
        int c = args.length > 1 ? Integer.parseInt(args[1]) : 10;
        print(c, loadTest("http://localhost:5000/work", 1000, c));
        System.exit(0);
    }

    static void selfTest() throws Exception {
        HttpServer a = startApi(0, false); String u = "http://127.0.0.1:" + a.getAddress().getPort() + "/work";
        Map<String, Double> r10 = loadTest(u, 200, 10), r40 = loadTest(u, 400, 40); a.stop(0);
        HttpServer b = startApi(0, true); Map<String, Double> rl = loadTest("http://127.0.0.1:" + b.getAddress().getPort() + "/work", 60, 40); b.stop(0);
        print(10, r10); print(40, r40); print(40, rl);
        if (!(r40.get("rps") > 2 * r10.get("rps"))) throw new AssertionError("more concurrency should raise throughput");
        if (!(rl.get("rps") < r10.get("rps") / 3)) throw new AssertionError("one lock should be a bottleneck");
        if (percentile(List.of(1.0, 2.0, 3.0, 4.0), 50) != 2.0) throw new AssertionError("percentile");
        System.out.println("all tests passed");
    }
}
