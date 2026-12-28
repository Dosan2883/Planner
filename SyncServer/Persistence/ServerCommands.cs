using System.Text.Json;
using Microsoft.EntityFrameworkCore;
using Planner.SyncServer.Auth;
using Planner.SyncServer.Models;
using Planner.SyncServer.Storage;

namespace Planner.SyncServer.Data;

public static class ServerCommands
{
    private static readonly JsonSerializerOptions Json = new(JsonSerializerDefaults.Web);

    public static async Task<int> RunAsync(IServiceProvider services, string[] args)
    {
        using var scope = services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<PlannerDb>();
        try
        {
            if (args is ["create-invite", var uses, var days] && int.TryParse(uses, out var max) &&
                int.TryParse(days, out var lifetime) && max > 0 && lifetime is > 0 and <= 365)
            {
                var code = Secrets.New("pln_inv_", 24);
                db.ServerInvites.Add(new ServerInvite
                {
                    CodeHash = Secrets.Hash(code), MaxUses = max, ExpiresAt = DateTimeOffset.UtcNow.AddDays(lifetime)
                });
                await db.SaveChangesAsync();
                Console.WriteLine(code);
                return 0;
            }
            if (args is ["import-json", var name, var platform] && DeviceService.ValidDevice(name, platform))
            {
                var store = scope.ServiceProvider.GetRequiredService<IObjectStore>();
                var rawNotes = await store.GetAsync("notes.json");
                var rawTodos = await store.GetAsync("calendar-todos.json");
                if (rawNotes is null && rawTodos is null)
                    throw new InvalidOperationException("No legacy files found.");
                var notes = Read<Note>(rawNotes);
                var todos = Read<CalendarTodo>(rawTodos);
                var fingerprint = Secrets.Hash(Secrets.Hash(rawNotes ?? "") + Secrets.Hash(rawTodos ?? ""));
                if (await db.Spaces.AnyAsync(x => x.ImportFingerprint == fingerprint))
                    throw new InvalidOperationException("This legacy data was already imported.");
                var recovery = Secrets.New("pln_rec_");
                var space = new Space { RecoveryKeyHash = Secrets.Hash(recovery), ImportFingerprint = fingerprint };
                db.Spaces.Add(space);
                var device = DeviceService.IssueDevice(db, space.Id, name, platform, "primary", recovery);
                foreach (var note in notes) note.SpaceId = space.Id;
                foreach (var todo in todos)
                {
                    todo.SpaceId = space.Id;
                    todo.Subtasks ??= [];
                    foreach (var child in todo.Subtasks)
                    {
                        child.SpaceId = space.Id;
                        child.TodoId = todo.Id;
                        if (child.DueDate == default) child.DueDate = todo.Date;
                    }
                }
                db.AddRange(notes);
                db.AddRange(todos);
                await db.SaveChangesAsync();
                Console.WriteLine(JsonSerializer.Serialize(device, Json));
                return 0;
            }
            Console.Error.WriteLine("Usage: import-json <device-name> <electron|android|wpf> | create-invite <max-uses> <valid-days>");
        }
        catch (InvalidOperationException ex)
        {
            Console.Error.WriteLine(ex.Message);
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine($"Command failed ({ex.GetType().Name}).");
        }
        return 1;
    }

    private static List<T> Read<T>(string? json) => json is null ? [] :
        JsonSerializer.Deserialize<List<T>>(json, Json) ?? throw new JsonException();
}
