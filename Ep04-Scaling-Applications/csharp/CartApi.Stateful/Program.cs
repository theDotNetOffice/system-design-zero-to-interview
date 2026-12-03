using System.Collections.Concurrent;

var builder = WebApplication.CreateBuilder(args);
var server = builder.Configuration["urls"];   // which instance answered?
var app = builder.Build();

// STATEFUL: carts live in THIS server's memory
var carts = new ConcurrentDictionary<string, List<string>>();

app.MapPost("/cart/{user}/{item}", (string user, string item) =>
{
    var cart = carts.GetOrAdd(user, _ => new List<string>());
    lock (cart) cart.Add(item);
    return Results.Ok(new { server, cart });
});
app.MapGet("/cart/{user}", (string user) =>
    Results.Ok(new { server, cart = carts.GetValueOrDefault(user, new List<string>()) }));

app.Run();