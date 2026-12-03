using Microsoft.Data.SqlClient;

var builder = WebApplication.CreateBuilder(args);
builder.Services.AddAuthentication();
builder.Services.AddAuthorization();
builder.Services.AddSingleton<LinkDb>();
var app = builder.Build();

app.UseExceptionHandler("/error");   // 1. catches errors from everything after it
app.UseHttpsRedirection();           // 2. http -> https
// onion logger: in ... out
app.Use(async (ctx, next) =>
{
    app.Logger.LogInformation("--> enter {Path}", ctx.Request.Path);
    await next();
    app.Logger.LogInformation("<-- leave {Path} {Status}", ctx.Request.Path, ctx.Response.StatusCode);
});
app.UseRouting();                    // 3. which endpoint? (before auth)
app.UseAuthentication();             // 4. who are you?
app.UseAuthorization();              // 5. are you allowed?

app.MapGet("/error", () => Results.Problem());
app.MapGet("/{code}", async (string code, LinkDb db) =>       // 6. endpoint
{
    var url = await db.FindAsync(code);
    return url is null ? Results.NotFound() : Results.Redirect(url);
});

app.Run();

class LinkDb(IConfiguration cfg)
{
    // Demo data used when no "Links" connection string is configured (so the sample runs without SQL Server)
    static readonly Dictionary<string, string> Demo = new() { ["aB3x9Kq"] = "https://learn.microsoft.com/aspnet" };

    public async Task<string?> FindAsync(string code)
    {
        if (string.IsNullOrEmpty(cfg.GetConnectionString("Links")))
            return Demo.GetValueOrDefault(code);

        await using var conn = new SqlConnection(cfg.GetConnectionString("Links"));
        await conn.OpenAsync();   // from the pool: no new TCP + TLS handshake
        await using var cmd = new SqlCommand("SELECT LongUrl FROM Links WHERE Code = @c", conn);
        cmd.Parameters.AddWithValue("@c", code);
        return (string?)await cmd.ExecuteScalarAsync();
    }
}