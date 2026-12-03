// System Design Ep 2 - measure every hop of one request: DNS, TCP, TLS, HTTP (Java 17+, JDK only)
// Run:  java RequestJourney.java learn.microsoft.com        (HTTPS)
//       java RequestJourney.java --test                     (offline self-test against a local server)
import com.sun.net.httpserver.HttpServer;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.cert.X509Certificate;

public class RequestJourney {
    record Result(long dnsMs, String ip, long tcpMs, long tlsMs, String tls, String status, long httpMs) {}

    static Result measure(String host, int port, boolean useTls, String path) throws Exception {
        long t = System.nanoTime();
        InetAddress ip = InetAddress.getByName(host);                       // 1. DNS: name -> IP
        long dns = (System.nanoTime() - t) / 1_000_000;

        t = System.nanoTime();
        Socket sock = new Socket();
        sock.connect(new InetSocketAddress(ip, port), 10_000);               // 2. TCP: three-way handshake
        long tcp = (System.nanoTime() - t) / 1_000_000;

        long tlsMs = -1; String tlsInfo = "";
        if (useTls) {                                                        // 3. TLS: certificate + shared key
            t = System.nanoTime();
            SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(sock, host, port, true);
            ssl.startHandshake();
            tlsMs = (System.nanoTime() - t) / 1_000_000;
            X509Certificate cert = (X509Certificate) ssl.getSession().getPeerCertificates()[0];
            tlsInfo = ssl.getSession().getProtocol() + ", valid to " + cert.getNotAfter();
            sock = ssl;
        }

        t = System.nanoTime();                                               // 4. HTTP: send GET, read the status line
        OutputStream out = sock.getOutputStream();
        out.write(("GET " + path + " HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        out.flush();
        String status = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.US_ASCII)).readLine();
        long http = (System.nanoTime() - t) / 1_000_000;
        sock.close();
        return new Result(dns, ip.getHostAddress(), tcp, tlsMs, tlsInfo, status, http);
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--test")) { selfTest(); return; }
        String host = args.length > 0 ? args[0] : "learn.microsoft.com";
        Result r = measure(host, 443, true, "/");
        System.out.printf("DNS  %5d ms  -> %s%n", r.dnsMs(), r.ip());
        System.out.printf("TCP  %5d ms%n", r.tcpMs());
        System.out.printf("TLS  %5d ms  %s%n", r.tlsMs(), r.tls());
        System.out.printf("HTTP %5d ms  %s%n", r.httpMs(), r.status());
    }

    static void selfTest() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> { byte[] b = "ok".getBytes(); ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close(); });
        server.start();
        Result r = measure("localhost", server.getAddress().getPort(), false, "/");
        server.stop(0);
        if (r.status() == null || !r.status().contains(" 200")) throw new AssertionError("expected 200, got " + r.status());
        if (r.dnsMs() < 0 || r.tcpMs() < 0 || r.httpMs() < 0) throw new AssertionError("negative timing");
        System.out.println("DNS " + r.dnsMs() + " ms, TCP " + r.tcpMs() + " ms, HTTP " + r.httpMs() + " ms -> " + r.status());
        System.out.println("all tests passed");
    }
}
