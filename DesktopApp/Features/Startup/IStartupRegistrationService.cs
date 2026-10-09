namespace Planner.Desktop.Features.Startup;

public interface IStartupRegistrationService
{
    bool IsEnabled { get; }

    bool SetEnabled(bool enabled);
}
