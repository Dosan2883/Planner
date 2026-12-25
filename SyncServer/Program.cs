using Planner.SyncServer.Endpoints;
using Planner.SyncServer.Repositories;
using Planner.SyncServer.Storage;

var builder = WebApplication.CreateBuilder(args);

// 로컬 저장소가 기본이며 기존 R2 저장소는 명시적으로 선택합니다.
var useR2 = string.Equals(builder.Configuration["PLANNER_STORAGE"], "R2", StringComparison.OrdinalIgnoreCase);
if (useR2) builder.Services.AddSingleton<IObjectStore, R2ObjectStore>();
else builder.Services.AddSingleton<IObjectStore, LocalObjectStore>();
if (string.IsNullOrWhiteSpace(builder.Configuration["urls"]))
    builder.WebHost.UseUrls("http://127.0.0.1:5050");
builder.Services.AddSingleton<INoteRepository, JsonNoteRepository>();
builder.Services.AddSingleton<ICalendarTodoRepository, JsonCalendarTodoRepository>();

var app = builder.Build();

// 첫 요청 전에 기존 로컬 JSON 데이터가 아직 R2에 없으면 한 번 옮깁니다.
if (useR2) await MigrateLegacyFilesAsync(app);

// 상태 확인과 메모·달력 할 일 API 경로를 앱에 등록합니다.
app.MapGet("/health", () => Results.Ok(new { status = "ok" }));
app.MapNoteEndpoints();
app.MapCalendarTodoEndpoints();

app.Run();

static async Task MigrateLegacyFilesAsync(WebApplication app)
{
    var objectStore = app.Services.GetRequiredService<IObjectStore>();
    var dataDirectory = Path.Combine(app.Environment.ContentRootPath, "data");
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
