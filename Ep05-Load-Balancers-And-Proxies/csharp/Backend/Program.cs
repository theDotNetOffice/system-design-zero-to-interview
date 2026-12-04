using Microsoft.AspNetCore.HttpOverrides;

// Ep 05 · a tiny backend. Run three copies:
//   dotnet run --urls http://localhost:5001
//   dotnet run --urls http://localhost:5002
//   dotnet run --urls http://localhost:5003 --delayMs 500     (a "slow" server for the LeastRequests demo)
var builder = WebApplication.CreateBuilder(args);
var app = builder.Build();
app.UseForwardedHeaders(new() { ForwardedHeaders = ForwardedHeaders.XForwardedFor });

var name = builder.Configuration["urls"];                         // which copy answered?
var delay = builder.Configuration.GetValue("delayMs", 0);

app.MapGet("/", async (HttpContext ctx) =>
{
    if (delay > 0) await Task.Delay(delay);
    // after UseForwardedHeaders, RemoteIpAddress is the real client, not the proxy
    return $"Hello from {name} · client {ctx.Connection.RemoteIpAddress}";
});
app.MapGet("/health", () => Results.Ok("healthy"));

app.Run();
