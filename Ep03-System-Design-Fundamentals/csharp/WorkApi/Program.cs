var builder = WebApplication.CreateBuilder(args);
var app = builder.Build();
var useLock = builder.Configuration["lock"] == "true";   // demo: dotnet run -- --lock=true
var gate = new SemaphoreSlim(1);

app.MapGet("/work", async () =>
{
    // simulated database call: 20-60 ms, and 1 request in 50 is slow (300 ms)
    var ms = Random.Shared.Next(1, 51) == 1 ? 300 : Random.Shared.Next(20, 61);
    if (!useLock) { await Task.Delay(ms); return Results.Ok(new { ms }); }
    await gate.WaitAsync();          // a lock: only ONE request at a time
    try { await Task.Delay(ms); } finally { gate.Release(); }
    return Results.Ok(new { ms });
});

app.Run();