# Planner Desktop

## 개발 실행

저장소 루트에서 서버를 실행합니다.

```powershell
dotnet run --project .\SyncServer\Planner.SyncServer.csproj --no-launch-profile
```

`DesktopElectron`에서 데스크톱 앱을 실행한 뒤 **설정 → 동기화·기기**에서 연결을 확인합니다.

```powershell
npm install
npm start
```

## 공용 서버 연결

**설정 → 동기화·기기**에서 공용 서버의 HTTPS 주소를 저장하세요. 같은 화면에서 공간 생성, 일회용 코드 연결, 복구 키 사용과 기기 관리를 할 수 있습니다. [공용 서버 배포 안내](../deploy/README.md)

## Windows x64 배포

`DesktopElectron`에서 다음 명령을 실행합니다.

```powershell
.\scripts\publish-windows.ps1
```

공용 Docker 서버 주소가 사전 입력된 배포본을 만들려면 `-DefaultServerUrl`을 전달합니다. 로컬 서버 바이너리를 제외하려면 `-SkipBundledServer`를 함께 사용합니다.

```powershell
.\scripts\publish-windows.ps1 -DefaultServerUrl "https://planner.example.com" -SkipBundledServer
```

- `release/Planner-win-x64.zip`을 풀고 `Planner.exe`를 실행합니다.
- **설정 → 동기화·기기 → 서버 앱 다운로드**에서 Windows x64용 `Planner.SyncServer.exe`를 원하는 경로에 저장하고 실행합니다. 기본 주소는 `http://127.0.0.1:5050`입니다.
- 서버 실행 파일만 만들려면 `.\scripts\publish-windows.ps1 -ServerOnly`를 실행합니다. 결과는 `release/sync-server/Planner.SyncServer.exe`에 저장되며 개발 앱에서도 다운로드할 수 있습니다.

## 통합 검증

`npm run build`와 서버 배포 빌드를 마친 뒤 `npm run test:integration`을 실행합니다. 테스트는 임시 저장소와 앱 설정 폴더로 실제 서버와 Electron을 실행합니다.
