using System.IO;
using System.Text.Json;

namespace Planner.Desktop.Features.CalendarTodos.DdayWidget;

public sealed class DdayWidgetSettingsStore
{
    private readonly string _settingsPath;

    public DdayWidgetSettingsStore()
    {
        var localAppData = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
        _settingsPath = Path.Combine(localAppData, "Planner", "desktop-settings.json");
    }

    public DdayWidgetSettings Load()
    {
        try
        {
            if (!File.Exists(_settingsPath))
                return new DdayWidgetSettings();

            var json = File.ReadAllText(_settingsPath);
            return JsonSerializer.Deserialize<DdayWidgetSettings>(json) ?? new DdayWidgetSettings();
        }
        catch (IOException)
        {
            return new DdayWidgetSettings();
        }
        catch (UnauthorizedAccessException)
        {
            return new DdayWidgetSettings();
        }
        catch (JsonException)
        {
            return new DdayWidgetSettings();
        }
    }

    public bool Save(DdayWidgetSettings settings)
    {
        try
        {
            var directory = Path.GetDirectoryName(_settingsPath)!;
            Directory.CreateDirectory(directory);
            File.WriteAllText(
                _settingsPath,
                JsonSerializer.Serialize(settings, new JsonSerializerOptions { WriteIndented = true }));
            return true;
        }
        catch (IOException)
        {
            return false;
        }
        catch (UnauthorizedAccessException)
        {
            return false;
        }
    }
}
