using System.Net;
using Planner.SyncServer.Data;
using Planner.SyncServer.Endpoints;
using Planner.SyncServer.Repositories;
using Planner.SyncServer.Storage;

if (args.FirstOrDefault() == "healthcheck")
{
    var healthUrl = Environment.GetEnvironmentVariable("PLANNER_HEALTHCHECK_URL") ?? "http://127.0.0.1:5050/health";
    try
    {
        using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(3) };
        using var response = await http.GetAsync(healthUrl);
        Environment.ExitCode = response.IsSuccessStatusCode ? 0 : 1;
    }
    catch
    {
        Environment.ExitCode = 1;
    }
    return;
}

var cli = args.FirstOrDefault() is "import-json" or "create-invite";
var builder = WebApplication.CreateBuilder(cli ? [] : args);
var multiUser = builder.Configuration["PLANNER_MODE"] switch
{
    null or "single_user" => false,
    "multi_user" => true,
    _ => throw new InvalidOperationException("Invalid PLANNER_MODE.")
};

var useR2 = string.Equals(builder.Configuration["PLANNER_STORAGE"], "R2", StringComparison.OrdinalIgnoreCase);
if (useR2) builder.Services.AddSingleton<IObjectStore, R2ObjectStore>();
else builder.Services.AddSingleton<IObjectStore, LocalObjectStore>();

if (string.IsNullOrWhiteSpace(builder.Configuration["urls"]))
    builder.WebHost.UseUrls("http://127.0.0.1:5050");
if (multiUser) PublicServer.Configure(builder);
else
{
    builder.WebHost.ConfigureKestrel(options => options.Limits.MaxRequestBodySize = 1024 * 1024);
    var urls = builder.Configuration["urls"] ?? "http://127.0.0.1:5050";
    if (urls.Split(';', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)
        .Any(url => !Uri.TryCreate(url, UriKind.Absolute, out var uri) || !uri.IsLoopback))
        throw new InvalidOperationException("single_user mode accepts only loopback bindings.");
    builder.Services.AddSingleton<INoteRepository, JsonNoteRepository>();
    builder.Services.AddSingleton<ICalendarTodoRepository, JsonCalendarTodoRepository>();
}

await using var app = builder.Build();
if (cli)
{
    if (!multiUser) throw new InvalidOperationException("This command requires PLANNER_MODE=multi_user.");
    await PublicServer.InitializeAsync(app);
    Environment.ExitCode = await ServerCommands.RunAsync(app.Services, args);
    return;
}

if (multiUser)
{
    await PublicServer.InitializeAsync(app);
    PublicServer.Use(app);
}
else
{
    if (useR2) await MigrateLegacyFilesAsync(app);
    app.Use(async (context, next) =>
    {
        var ip = context.Connection.RemoteIpAddress;
        if (ip is null || !IPAddress.IsLoopback(ip.IsIPv4MappedToIPv6 ? ip.MapToIPv4() : ip))
            context.Response.StatusCode = StatusCodes.Status403Forbidden;
        else if (!string.Equals(context.Request.Host.Host, "localhost", StringComparison.OrdinalIgnoreCase)
                 && context.Request.Host.Host != "127.0.0.1" && context.Request.Host.Host is not ("::1" or "[::1]"))
            context.Response.StatusCode = StatusCodes.Status400BadRequest;
        else
            await next();
    });
}

app.MapGet("/health", async (HttpContext context, CancellationToken cancellationToken) =>
{
    if (multiUser)
    {
        var db = context.RequestServices.GetRequiredService<PlannerDb>();
        if (!await db.Database.CanConnectAsync(cancellationToken))
            return Results.Json(new { status = "unavailable" }, statusCode: StatusCodes.Status503ServiceUnavailable);
    }
    return Results.Ok(new { status = "ok" });
});
app.MapNoteEndpoints(multiUser);
app.MapCalendarTodoEndpoints(multiUser);
await app.RunAsync();

static async Task MigrateLegacyFilesAsync(WebApplication app)
{
    var objectStore = app.Services.GetRequiredService<IObjectStore>();
    var dataDirectory = app.Configuration["PLANNER_DATA_DIR"] ?? Path.Combine(app.Environment.ContentRootPath, "data");
    // 메모와 일정 데이터를 기존 파일에서 같은 이름의 R2 객체로 이전합니다.
    foreach (var objectName in new[] { "notes.json", "calendar-todos.json" })
    {
        var legacyPath = Path.Combine(dataDirectory, objectName);
        if (!File.Exists(legacyPath) || await objectStore.GetAsync(objectName) is not null)
            continue;

        await objectStore.PutAsync(objectName, await File.ReadAllTextAsync(legacyPath));
        app.Logger.LogInformation("기존 {ObjectName} 데이터를 R2로 옮겼습니다.", objectName);
    }
}
