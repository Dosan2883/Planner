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

    // 로컬 앱 데이터의 설정 파일을 읽고 파일 손상·접근 실패 시 기본값을 사용합니다.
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

    // 설정 폴더를 준비한 뒤 위젯 환경설정을 JSON으로 저장합니다.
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
