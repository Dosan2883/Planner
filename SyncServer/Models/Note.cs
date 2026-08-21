namespace Planner.SyncServer.Models;

public sealed class Note
{
    public Guid Id { get; init; }
    public string Text { get; set; } = string.Empty;
    public DateTimeOffset UpdatedAt { get; set; }
}

