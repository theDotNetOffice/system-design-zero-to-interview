using System.Diagnostics;

var concurrency = args.Length > 0 ? int.Parse(args[0]) : 10;
const int total = 1000;
using var http = new HttpClient { BaseAddress = new Uri("http://localhost:5000") };
var gate = new SemaphoreSlim(concurrency);   // max requests at the same time
var times = new List<double>();

var all = Stopwatch.StartNew();
await Task.WhenAll(Enumerable.Range(0, total).Select(async _ =>
{
    await gate.WaitAsync();
    try
    {
        var sw = Stopwatch.StartNew();
        await http.GetAsync("/work");
        lock (times) times.Add(sw.Elapsed.TotalMilliseconds);
    }
    finally { gate.Release(); }
}));
all.Stop();

times.Sort();
double P(double p) => times[(int)Math.Ceiling(p / 100 * times.Count) - 1];
Console.WriteLine($"concurrency {concurrency}: avg {times.Average():F0} ms");
Console.WriteLine($"P50 {P(50):F0} ms | P95 {P(95):F0} ms | P99 {P(99):F0} ms");
Console.WriteLine($"throughput {total / all.Elapsed.TotalSeconds:F0} req/s");
