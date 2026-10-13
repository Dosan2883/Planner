using System.Diagnostics;
using System.IO;
using System.Reflection;
using Microsoft.Win32;

namespace Planner.Desktop.Features.Startup;

public sealed class WindowsStartupRegistrationService : IStartupRegistrationService
{
    private const string RunKeyPath = @"Software\Microsoft\Windows\CurrentVersion\Run";
    private const string ValueName = "PlannerDesktop";
    private readonly string _startupCommand = BuildStartupCommand();

    // 현재 사용자 Run 레지스트리에 앱 실행 명령이 등록되어 있는지 확인합니다.
    public bool IsEnabled
    {
        get
        {
            try
            {
                using var key = Registry.CurrentUser.OpenSubKey(RunKeyPath);
                var registeredCommand = key?.GetValue(ValueName) as string;
                return string.Equals(registeredCommand, _startupCommand, StringComparison.OrdinalIgnoreCase);
            }
            catch (UnauthorizedAccessException)
            {
                return false;
            }
            catch (System.Security.SecurityException)
            {
                return false;
            }
            catch (IOException)
            {
                return false;
            }
        }
    }

    // Windows 로그인 시 자동 실행하도록 등록하거나 기존 등록을 제거합니다.
    public bool SetEnabled(bool enabled)
    {
        try
        {
            using var key = Registry.CurrentUser.CreateSubKey(RunKeyPath, writable: true);
            if (key is null) return false;

            if (enabled)
                key.SetValue(ValueName, _startupCommand, RegistryValueKind.String);
            else
                key.DeleteValue(ValueName, throwOnMissingValue: false);

            return enabled ? IsEnabled : !HasRegisteredValue();
        }
        catch (UnauthorizedAccessException)
        {
            return false;
        }
        catch (System.Security.SecurityException)
        {
            return false;
        }
        catch (IOException)
        {
            return false;
        }
    }

    // 자동 실행 항목이 실제로 남아 있는지 확인해 제거 결과를 검증합니다.
    private bool HasRegisteredValue()
    {
        using var key = Registry.CurrentUser.OpenSubKey(RunKeyPath);
        return key?.GetValue(ValueName) is not null;
    }

    // 앱 호스트 또는 dotnet 실행 방식에 맞춰 Windows 시작 프로그램에 저장할 명령을 구성합니다.
    private static string BuildStartupCommand()
    {
        var assemblyPath = Assembly.GetEntryAssembly()?.Location;
        if (!string.IsNullOrWhiteSpace(assemblyPath))
        {
            var appHostPath = Path.ChangeExtension(assemblyPath, ".exe");
            if (File.Exists(appHostPath))
                return Quote(appHostPath);
        }

        var processPath = Environment.ProcessPath ?? Process.GetCurrentProcess().MainModule?.FileName;
        if (string.IsNullOrWhiteSpace(processPath))
            throw new InvalidOperationException("프로그램 실행 경로를 확인할 수 없습니다.");

        if (string.Equals(Path.GetFileName(processPath), "dotnet.exe", StringComparison.OrdinalIgnoreCase)
            && !string.IsNullOrWhiteSpace(assemblyPath))
        {
            return $"{Quote(processPath)} {Quote(assemblyPath)}";
        }

        return Quote(processPath);
    }

    // 경로에 공백이 있어도 하나의 실행 인수로 처리되도록 따옴표로 감쌉니다.
    private static string Quote(string path) => $"\"{path}\"";
}
