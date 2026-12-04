using System.Diagnostics;

// Ep 06 · EdgeSimulator: a tiny CDN edge in a console app.
// Start the origin first:  dotnet run --project ../CdnDemo -- --originDelayMs 200
var cache = new Dictionary<string, (string Body, DateTime Expires)>();
var origin = new HttpClient { BaseAddress = new("http://localhost:5000") };   // origin adds 200 ms
int originHits = 0;

async Task<(string Body, bool Hit)> Get(string path)
{
    if (cache.TryGetValue(path, out var hit) && hit.Expires > DateTime.UtcNow)
        return (hit.Body, true);                            // HIT: answered at the edge
    originHits++;
    var res = await origin.GetAsync(path);                  // MISS: go to the origin
    var body = await res.Content.ReadAsStringAsync();
    var cc = res.Headers.CacheControl;
    if (cc is { NoStore: false, Private: false } && (cc.SharedMaxAge ?? cc.MaxAge) is { } ttl)
        cache[path] = (body, DateTime.UtcNow + ttl);
    return (body, false);
}

async Task Run(string path, int n)
{
    originHits = 0; int hits = 0; var sw = new Stopwatch();
    for (int i = 1; i <= n; i++)
    {
        sw.Restart(); var (_, hit) = await Get(path); sw.Stop();
        if (hit) hits++;
        if (i <= 2) Console.WriteLine($"{path,-10} #{i,-3} {(hit ? "HIT " : "MISS")}  {sw.Elapsed.TotalMilliseconds,6:0.0} ms");
    }
    Console.WriteLine($"{path,-10} hit ratio {hits * 100 / n} % · origin saw {originHits} request(s)\n");
}

await Run("/js/app.js", 100);   // static: 1 miss, 99 hits
await Run("/cart", 100);        // no-store: 100 misses, as it should
await Run("/prices", 10);       // s-maxage=60: 1 miss, 9 hits

Console.WriteLine("Now change a price:  POST http://localhost:5000/prices/phone/449");
Console.WriteLine("…and the edge keeps serving the old one until the 60 s TTL ends — the freshness trade-off.");
