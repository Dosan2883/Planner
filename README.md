# Planner 기본 구조

컴퓨터 프로그램(C# WPF), 핸드폰 앱(Kotlin Android), 공통 동기화 서버(C# ASP.NET Core)로 구성된 예제입니다.

현재 들어간 기능은 두 가지입니다.

- 공유 메모
- 캘린더 날짜별 할 일

컴퓨터와 핸드폰은 같은 서버를 바라보기 때문에 한쪽에서 저장한 내용이 다른 쪽에서도 새로고침하면 보입니다.

## 실행 순서

1. 서버를 먼저 실행합니다.

```powershell
dotnet run --project .\SyncServer\Planner.SyncServer.csproj
```

2. 컴퓨터 프로그램을 실행합니다.

```powershell
dotnet run --project .\DesktopApp\Planner.Desktop.csproj
```

3. Android Studio에서 `AndroidApp` 폴더를 열고 핸드폰 앱을 실행합니다.

핸드폰에서 실제 기기로 테스트할 때는 `AndroidApp/app/src/main/java/com/example/planner/core/network/NetworkConfig.kt`의 서버 주소가 현재 PC의 Wi-Fi IPv4 주소와 맞아야 합니다.

예:

```kotlin
const val SERVER_BASE_URL = "http://192.168.219.113:5050"
```

## 폴더 구조

```text
Planner/
├─ SyncServer/                 공통 동기화 서버
│  ├─ Models/                  서버가 저장하는 데이터 모양
│  ├─ Dtos/                    앱에서 서버로 보내는 데이터 모양
│  ├─ Repositories/            JSON 파일 저장 담당
│  └─ Endpoints/               HTTP 주소 담당
├─ DesktopApp/                 C# WPF 컴퓨터 프로그램
│  ├─ Shell/                   메인 화면 연결용 코드
│  ├─ Infrastructure/          여러 기능이 함께 쓰는 기본 코드
│  └─ Features/
│     ├─ Notes/                메모 기능
│     └─ CalendarTodos/        캘린더 할 일 기능
└─ AndroidApp/                 Kotlin Android 핸드폰 앱
   └─ app/src/main/
      ├─ java/com/example/planner/core/network/
      └─ java/com/example/planner/features/
         ├─ notes/             메모 기능
         └─ calendarTodos/     캘린더 할 일 기능
```

## 캘린더 기능 설명

서버에는 새 주소가 추가되었습니다.

| 방식 | 주소 | 역할 |
|---|---|---|
| GET | `/api/calendar-todos?date=yyyy-MM-dd` | 특정 날짜의 할 일 조회 |
| POST | `/api/calendar-todos` | 날짜별 할 일 저장 |
| PUT | `/api/calendar-todos/{id}` | 할 일 수정 |
| DELETE | `/api/calendar-todos/{id}` | 할 일 삭제 |

저장 파일은 서버의 `data/calendar-todos.json`입니다.

컴퓨터 프로그램에는 `메모` 탭과 `캘린더` 탭이 있습니다.  
핸드폰 앱에는 위쪽의 `메모`, `캘린더` 버튼으로 화면을 전환합니다.

## 기능 추가 규칙

새 기능을 넣을 때는 기존 기능 파일을 길게 늘리지 않고 새 폴더와 새 파일을 만듭니다.

예를 들어 알림 기능을 추가한다면 이런 식으로 분리합니다.

```text
SyncServer/Endpoints/ReminderEndpoints.cs
SyncServer/Models/Reminder.cs
DesktopApp/Features/Reminders/...
AndroidApp/.../features/reminders/...
```

이렇게 해두면 기능이 많아져도 어디를 고쳐야 하는지 찾기 쉬워집니다.
