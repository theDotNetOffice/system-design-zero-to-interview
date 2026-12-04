// Ep 07 · CapacityCalculator: back-of-the-envelope estimation in C#
// Change one assumption and run again: what if users load the feed 100×/day? keep photos 5 years?
var a = new Assumptions(DailyUsers: 10_000_000, ReadsPerUser: 50, WritesPerUser: 0.1,
    ReadBytes: 500_000, WriteBytes: 2_000_000, PeakFactor: 3, Replicas: 3, Years: 1, SessionMinutes: 10);

var peak = Estimate.PeakRps(a.DailyUsers * a.ReadsPerUser, a.PeakFactor);
var users = Estimate.Concurrent(a.DailyUsers, a.SessionMinutes) * a.PeakFactor;
var bytes = Estimate.StorageBytes(a.DailyUsers * a.WritesPerUser, a.WriteBytes, a.Years, a.Replicas);
Console.WriteLine($"peak reads/s : {Estimate.N(peak)}   concurrent (peak): {Estimate.N(users)}");
Console.WriteLine($"storage      : {Estimate.Bytes(bytes)}   bandwidth (peak): {Estimate.Gbps(peak, a.ReadBytes):0} Gbps");
Console.WriteLine($"servers      : {Estimate.Servers(peak, perServer: 1_000, spare: 3)}");


record Assumptions(long DailyUsers, double ReadsPerUser, double WritesPerUser,
    long ReadBytes, long WriteBytes, double PeakFactor, int Replicas, int Years, double SessionMinutes);

static class Estimate
{
    const double SecondsPerDay = 100_000;   // ≈ 86,400, rounded like on a whiteboard
    public static double AvgRps(double perDay) => perDay / SecondsPerDay;
    public static double PeakRps(double perDay, double peak) => AvgRps(perDay) * peak;
    public static double Concurrent(long dau, double minutes) => dau * minutes / 1_440;
    public static double StorageBytes(double writesPerDay, long size, int years, int replicas)
        => writesPerDay * size * 365 * years * replicas;
    public static double Gbps(double rps, long bytes) => rps * bytes * 8 / 1e9;
    public static int Servers(double peakRps, double perServer, int spare)
        => (int)Math.Ceiling(peakRps / perServer) + spare;
    public static string Bytes(double b)
        => b >= 1e15 ? Fmt(b / 1e15, "PB") : b >= 1e12 ? Fmt(b / 1e12, "TB") : Fmt(b / 1e9, "GB");
    // ≥ 10 → whole number (10.95 PB → "11 PB"), else one decimal (2.19 PB → "2.2 PB")
    static string Fmt(double v, string unit) => v >= 10 ? $"{v:0} {unit}" : $"{v:0.#} {unit}";
    public static string N(double n)
        => n >= 1e6 ? $"{n / 1e6:0.#}M" : n >= 1e3 ? $"{n / 1e3:0.#}K" : $"{n:0}";
}