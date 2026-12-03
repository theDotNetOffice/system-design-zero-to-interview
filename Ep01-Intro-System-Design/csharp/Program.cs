using System.Diagnostics;
using System.Threading.RateLimiting;
using Microsoft.AspNetCore.RateLimiting;
using System.Collections.Concurrent;

var builder = WebApplication.CreateBuilder(args);

// NFR: availability — max 100 requests per minute
builder.Services.AddRateLimiter(o =>
{
    o.RejectionStatusCode = 429;
    o.AddFixedWindowLimiter("fixed", w => { w.PermitLimit = 100; w.Window = TimeSpan.FromMinutes(1); });
});
var app = builder.Build();

// NFR: latency — measure every request
app.Use(async (ctx, next) =>
{
    var sw = Stopwatch.StartNew();
    await next();
    app.Logger.LogInformation("{Method} {Path} -> {Status} in {Ms} ms",
        ctx.Request.Method, ctx.Request.Path, ctx.Response.StatusCode, sw.ElapsedMilliseconds);
});
app.UseRateLimiter();

// FR: short code -> long URL (in memory for now)
var store = new ConcurrentDictionary<string, string>();

// FR 1: create a short link
app.MapPost("/shorten", (ShortenRequest req) =>
{
    if (!Uri.TryCreate(req.Url, UriKind.Absolute, out _))
        return Results.BadRequest("Invalid URL");
    var code = NewCode();
    store[code] = req.Url;
    return Results.Created($"/{code}", new { shortUrl = $"http://localhost:5000/{code}" });
}).RequireRateLimiting("fixed");

// FR 2: redirect to the long URL
app.MapGet("/{code}", (string code) =>
    store.TryGetValue(code, out var url) ? Results.Redirect(url) : Results.NotFound())
    .RequireRateLimiting("fixed");

app.Run();

static string NewCode() =>
    Convert.ToBase64String(Guid.NewGuid().ToByteArray())
        .Replace("+", "").Replace("/", "").Replace("=", "")[..7];

record ShortenRequest(string Url);