namespace Planner.Desktop.Features.Startup;

// Windows 로그인 시 앱 자동 실행 여부를 조회하고 변경하는 계약입니다.
public interface IStartupRegistrationService
{
    bool IsEnabled { get; }

    bool SetEnabled(bool enabled);
}
