using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

// Ep 06 · the ORIGIN: send the right Cache-Control headers so a CDN can do its job.
var builder = WebApplication.CreateBuilder(args);
builder.Services.AddRazorPages();
var app = builder.Build();

// optional: pretend the origin is far away (Sydney → Virginia ≈ 200 ms)
var originDelay = builder.Configuration.GetValue("originDelayMs", 0);
app.Use(async (ctx, next) => { if (originDelay > 0) await Task.Delay(originDelay); await next(); });

// static files: versioned names (asp-append-version) → cache for a year
app.UseStaticFiles(new StaticFileOptions
{
    OnPrepareResponse = ctx =>
        ctx.Context.Response.Headers.CacheControl = "public, max-age=31536000, immutable"
});

// dynamic but PUBLIC: CDN may keep it for 60 s · ETag → 304 when unchanged
app.MapGet("/prices", (HttpContext ctx) =>
{
    ctx.Response.Headers.CacheControl = "public, s-maxage=60";
    var json = JsonSerializer.Serialize(Prices.All);
    var etag = $"\"{Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(json)))[..16]}\"";
    if (ctx.Request.Headers.IfNoneMatch == etag) return Results.StatusCode(304);
    ctx.Response.Headers.ETag = etag;
    return Results.Text(json, "application/json");
});

// change a price (to watch the edge serve the old one until the TTL expires)
app.MapPost("/prices/{sku}/{price:decimal}", (string sku, decimal price) => { Prices.All[sku] = price; return Results.Ok(Prices.All); });

// PRIVATE: never cached at the edge
app.MapGet("/cart", (HttpContext ctx) =>
{
    ctx.Response.Headers.CacheControl = "private, no-store";
    return Cart.For(ctx.Request.Headers["X-User"].FirstOrDefault() ?? "guest");
});

app.MapRazorPages();
app.Run();

static class Prices
{
    public static readonly Dictionary<string, decimal> All = new() { ["phone"] = 499m, ["cover"] = 19m, ["charger"] = 29m };
}

static class Cart
{
    public static object For(string user) => new { user, items = new[] { "phone", "cover" } };
}
