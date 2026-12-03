using System.Text.Json;
using Microsoft.Extensions.Caching.Distributed;

var builder = WebApplication.CreateBuilder(args);
builder.Services.AddStackExchangeRedisCache(o => o.Configuration = "localhost:6379");
var server = builder.Configuration["urls"];   // which instance answered?
var app = builder.Build();

// STATELESS: carts live in Redis, shared by every instance

app.MapPost("/cart/{user}/{item}", async (string user, string item, IDistributedCache cache) =>
{
    var json = await cache.GetStringAsync($"cart:{user}");
    var cart = json is null ? new List<string>() : JsonSerializer.Deserialize<List<string>>(json)!;
    cart.Add(item);
    await cache.SetStringAsync($"cart:{user}", JsonSerializer.Serialize(cart),
        new DistributedCacheEntryOptions { SlidingExpiration = TimeSpan.FromMinutes(30) });
    return Results.Ok(new { server, cart });
});
app.MapGet("/cart/{user}", async (string user, IDistributedCache cache) =>
{
    var json = await cache.GetStringAsync($"cart:{user}");
    return Results.Ok(new { server, cart = json is null ? new() : JsonSerializer.Deserialize<List<string>>(json) });
});

app.Run();