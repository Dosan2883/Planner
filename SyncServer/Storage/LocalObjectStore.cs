namespace Planner.SyncServer.Storage;

// 파일을 같은 디렉터리의 임시 파일에 기록한 뒤 교체합니다.
public sealed class LocalObjectStore : IObjectStore
{
    private readonly string _directory;

    public LocalObjectStore(IConfiguration configuration)
    {
        _directory = configuration["PLANNER_DATA_DIR"] is { Length: > 0 } directory
            ? Path.GetFullPath(directory)
            : Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Planner", "SyncServer");
        Directory.CreateDirectory(_directory);
    }

    public async Task<string?> GetAsync(string key, CancellationToken cancellationToken = default)
    {
        var path = GetPath(key);
        try { return await File.ReadAllTextAsync(path, cancellationToken); }
        catch (FileNotFoundException) { return null; }
    }

    public async Task PutAsync(string key, string content, CancellationToken cancellationToken = default)
    {
        var path = GetPath(key);
        var temp = Path.Combine(_directory, $".{Guid.NewGuid():N}.tmp");
        try
        {
            await File.WriteAllTextAsync(temp, content, cancellationToken);
            File.Move(temp, path, overwrite: true);
        }
        finally { if (File.Exists(temp)) File.Delete(temp); }
    }

    private string GetPath(string key) => key is "notes.json" or "calendar-todos.json"
        ? Path.Combine(_directory, key)
        : throw new ArgumentException("Invalid storage key", nameof(key));
}
