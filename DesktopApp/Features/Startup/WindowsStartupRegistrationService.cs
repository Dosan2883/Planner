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

    private bool HasRegisteredValue()
    {
        using var key = Registry.CurrentUser.OpenSubKey(RunKeyPath);
        return key?.GetValue(ValueName) is not null;
    }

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

    private static string Quote(string path) => $"\"{path}\"";
}
