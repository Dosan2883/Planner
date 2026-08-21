namespace Planner.Desktop.Features.Notes.Models;

public sealed class Note
{
    public Guid Id { get; set; }
    public string Text { get; set; } = string.Empty;
    public DateTimeOffset UpdatedAt { get; set; }
}

