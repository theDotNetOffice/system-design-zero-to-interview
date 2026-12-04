// Ep 05 · a reverse proxy / load balancer with YARP.
// Everything (routes, cluster, policy, health checks) is in appsettings.json.
var builder = WebApplication.CreateBuilder(args);
builder.Services.AddReverseProxy()
    .LoadFromConfig(builder.Configuration.GetSection("ReverseProxy"));
var app = builder.Build();

app.MapReverseProxy();

app.Run();
