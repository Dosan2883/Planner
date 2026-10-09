using Planner.SyncServer.Endpoints;
using Planner.SyncServer.Repositories;
using Planner.SyncServer.Storage;

var builder = WebApplication.CreateBuilder(args);

builder.Services.AddSingleton<IR2ObjectStore, R2ObjectStore>();
builder.Services.AddSingleton<INoteRepository, JsonNoteRepository>();
builder.Services.AddSingleton<ICalendarTodoRepository, JsonCalendarTodoRepository>();

var app = builder.Build();

await MigrateLegacyFilesAsync(app);

app.MapGet("/health", () => Results.Ok(new { status = "ok" }));
app.MapNoteEndpoints();
app.MapCalendarTodoEndpoints();

app.Run();

static async Task MigrateLegacyFilesAsync(WebApplication app)
{
    var objectStore = app.Services.GetRequiredService<IR2ObjectStore>();
    var dataDirectory = Path.Combine(app.Environment.ContentRootPath, "data");
    foreach (var objectName in new[] { "notes.json", "calendar-todos.json" })
    {
        var legacyPath = Path.Combine(dataDirectory, objectName);
        if (!File.Exists(legacyPath) || await objectStore.GetAsync(objectName) is not null)
            continue;

        await objectStore.PutAsync(objectName, await File.ReadAllTextAsync(legacyPath));
        app.Logger.LogInformation("기존 {ObjectName} 데이터를 R2로 옮겼습니다.", objectName);
    }
}
