// Ep 07 · Capacity Estimation — back-of-the-envelope calculator (JDK only, Java 17+)
//   java Capacity.java            -> the photo-app example from the video
//   java Capacity.java --test     -> self-test
import java.util.Locale;

public class Capacity {
    static final double SECONDS_PER_DAY = 100_000;      // ≈ 86,400, rounded like on a whiteboard

    record Assumptions(long dailyUsers, double readsPerUser, double writesPerUser, long readBytes, long writeBytes,
                       double peakFactor, int replicas, int years, double sessionMinutes) {
        static Assumptions photoApp() { return new Assumptions(10_000_000, 50, 0.1, 500_000, 2_000_000, 3, 3, 1, 10); }
        Assumptions withReads(double r) { return new Assumptions(dailyUsers, r, writesPerUser, readBytes, writeBytes, peakFactor, replicas, years, sessionMinutes); }
        Assumptions withYears(int y) { return new Assumptions(dailyUsers, readsPerUser, writesPerUser, readBytes, writeBytes, peakFactor, replicas, y, sessionMinutes); }
    }

    static double avgRps(double perDay) { return perDay / SECONDS_PER_DAY; }
    static double peakRps(double perDay, double peak) { return avgRps(perDay) * peak; }
    static double concurrent(long dau, double minutes) { return dau * minutes / 1_440; }          // Little's law
    static double storageBytes(double writesPerDay, long size, int years, int replicas) { return writesPerDay * size * 365 * years * replicas; }
    static double gbps(double rps, long bytes) { return rps * bytes * 8 / 1e9; }
    static int servers(double peak, double perServer, int spare) { return (int) Math.ceil(peak / perServer) + spare; }

    static String one(double v) { var s = String.format(Locale.ROOT, "%.1f", v); return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s; }
    static String fmt(double v, String unit) { return (v >= 10 ? String.format(Locale.ROOT, "%.0f", v) : one(v)) + " " + unit; }   // ≥ 10 → whole number
    static String bytes(double b) { return b >= 1e15 ? fmt(b / 1e15, "PB") : b >= 1e12 ? fmt(b / 1e12, "TB") : fmt(b / 1e9, "GB"); }
    static String n(double v) { return v >= 1e6 ? one(v / 1e6) + "M" : v >= 1e3 ? one(v / 1e3) + "K" : String.format("%.0f", v); }

    static String[] report(Assumptions a) {
        double peak = peakRps(a.dailyUsers() * a.readsPerUser(), a.peakFactor());
        double users = concurrent(a.dailyUsers(), a.sessionMinutes()) * a.peakFactor();
        double st = storageBytes(a.dailyUsers() * a.writesPerUser(), a.writeBytes(), a.years(), a.replicas());
        return new String[]{
            "peak reads/s : " + n(peak) + "   concurrent (peak): " + n(users),
            "storage      : " + bytes(st) + "   bandwidth (peak): " + Math.round(gbps(peak, a.readBytes())) + " Gbps",
            "servers      : " + servers(peak, 1_000, 3)};
    }

    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); }

    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("--test")) {
            var r = report(Assumptions.photoApp());
            check(r[0].equals("peak reads/s : 15K   concurrent (peak): 208.3K"), r[0]);
            check(r[1].equals("storage      : 2.2 PB   bandwidth (peak): 60 Gbps"), r[1]);
            check(r[2].equals("servers      : 18"), r[2]);
            var r2 = report(Assumptions.photoApp().withReads(100));
            check(r2[0].startsWith("peak reads/s : 30K") && r2[1].endsWith("120 Gbps") && r2[2].endsWith("33"), String.join(" | ", r2));
            check(report(Assumptions.photoApp().withYears(5))[1].startsWith("storage      : 11 PB"), "5 years");
            check(Math.round(100_000_000 / 86_400.0) == 1157, "quiz");
            System.out.println("all Ep 07 checks passed: 15K/s · 2.2 PB · 60 Gbps · 18 servers");
            return;
        }
        for (var line : report(Assumptions.photoApp())) System.out.println(line);
    }
}
