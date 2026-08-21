using Planner.SyncServer.Endpoints;
using Planner.SyncServer.Repositories;

var builder = WebApplication.CreateBuilder(args);

builder.Services.AddSingleton<INoteRepository, JsonNoteRepository>();
builder.Services.AddSingleton<ICalendarTodoRepository, JsonCalendarTodoRepository>();

var app = builder.Build();

app.MapGet("/health", () => Results.Ok(new { status = "ok" }));
app.MapNoteEndpoints();
app.MapCalendarTodoEndpoints();

app.Run();
