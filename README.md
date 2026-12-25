# Planner 기본 구조

컴퓨터용 프론트엔드는 `DesktopElectron`에서 TypeScript와 Electron으로 실행합니다. Android 앱(Kotlin)과 동기화 서버(C# ASP.NET Core)는 별도 프로젝트입니다.

현재 들어간 기능은 두 가지입니다.

- 공유 메모
- 캘린더 날짜별 할 일

서버는 기본적으로 메모와 캘린더 데이터를 실행 중인 사용자 계정의 로컬 앱 데이터 폴더에 저장합니다. 기존 Cloudflare R2 저장소는 명시적으로 선택할 수 있습니다. Electron에서 저장한 메모와 일정은 같은 서버에 연결된 앱에서 조회할 수 있습니다.

## 실행 순서

1. 서버를 실행합니다. 기본 주소는 `http://127.0.0.1:5050`이고 저장 위치는 Windows에서 `%LOCALAPPDATA%\Planner\SyncServer`입니다. `PLANNER_DATA_DIR` 환경 변수로 저장 위치를 변경할 수 있습니다.

```powershell
dotnet run --project .\SyncServer\Planner.SyncServer.csproj --no-launch-profile
```

2. Electron 프로그램을 실행합니다.

```powershell
cd DesktopElectron
npm install
npm start
```

3. Planner의 **설정 → 동기화·기기**에서 서버 주소를 확인하고 **연결 테스트**, **지금 동기화**를 차례로 누릅니다. 자동 동기화는 15초마다 메모와 일정을 확인하고, 둘 다 조회한 시각을 마지막 동기화로 표시합니다.

Windows 배포본은 **설정 → 동기화·기기 → 서버 앱 다운로드**에서 .NET 런타임을 포함한 서버 실행 파일을 저장할 수 있습니다. 배포본을 만들려면 [DesktopElectron 실행·배포 안내](DesktopElectron/README.md)를 참고하세요.

기본 수신 주소는 이 PC의 루프백입니다. 같은 네트워크의 다른 기기를 직접 연결하려면 서버를 `--urls http://<서버-PC의-IPv4>:5050`로 실행하고 클라이언트에 같은 주소를 설정합니다. 이 모드의 API는 인증 없이 접근할 수 있으므로 신뢰할 수 있는 로컬 네트워크에서 사용하세요.

### 기존 R2 저장소 사용

Cloudflare 대시보드에서 R2 버킷과 해당 버킷에만 읽기·쓰기 권한이 있는 S3 API 토큰을 준비합니다. 토큰 값은 코드나 저장소에 넣지 마세요. R2를 선택하지 않으면 아래 설정과 마이그레이션은 실행되지 않습니다.

서버를 실행할 PowerShell 창에서 계정 ID, R2 API 토큰의 Access Key ID와 Secret Access Key, 버킷 이름을 환경 변수로 설정합니다. 각 값은 Cloudflare 대시보드에서 확인할 수 있습니다.

```powershell
$env:PLANNER_STORAGE = "R2"
$env:R2_ACCOUNT_ID = "Cloudflare 계정 ID"
$env:R2_ACCESS_KEY_ID = "R2 Access Key ID"
$env:R2_SECRET_ACCESS_KEY = "R2 Secret Access Key"
$env:R2_BUCKET_NAME = "R2 버킷 이름"
```

선택적으로 객체 이름 앞에 경로를 붙이려면 `R2_PREFIX`도 설정할 수 있습니다.

서버를 실행합니다.

```powershell
dotnet run --project .\SyncServer\Planner.SyncServer.csproj
```

기존 WPF 클라이언트는 다음과 같이 실행할 수 있습니다.

```powershell
dotnet run --project .\DesktopApp\Planner.Desktop.csproj
```

Android Studio에서 `AndroidApp` 폴더를 열고 핸드폰 앱을 실행할 수 있습니다.

서버는 `notes.json`과 `calendar-todos.json` 객체를 R2 버킷에 저장합니다. 기존 서버 로컬 `data` 폴더에 JSON 파일이 있고 R2에 같은 객체가 없으면 서버 시작 시 해당 파일을 R2로 한 번 옮깁니다. R2에 객체가 이미 있으면 그 데이터를 유지합니다.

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
│  ├─ Repositories/            메모·일정 저장 담당
│  ├─ Storage/                 로컬 파일 및 Cloudflare R2 저장소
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

일정은 기본 로컬 저장 폴더 또는 선택한 R2 버킷의 `calendar-todos.json`에 저장됩니다.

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
