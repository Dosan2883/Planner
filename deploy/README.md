# Planner 공용 동기화 서버

운영 호스트에는 Docker Compose, 공용 DNS 이름과 인바운드 TCP 443 연결이 필요합니다. 도메인의 A/AAAA 레코드를 호스트로 지정하고 `.env.example`을 `.env`로 복사하세요. 도메인, PostgreSQL 비밀번호, 연결 문자열, 서버 페퍼를 실제 값으로 설정합니다. Caddy가 TLS 인증서를 발급하고 SyncServer와 PostgreSQL은 Compose 내부 네트워크에서 통신합니다.

```sh
docker compose up -d --build
curl --fail https://planner.example.com/health
```

공간 생성은 기본적으로 `invite_only`입니다. 다음 명령으로 최대 5회 사용할 수 있는 7일 유효 초대 코드를 발급합니다. 공개 등록을 운영하려면 `PLANNER_SPACE_CREATE_MODE=open`을 설정합니다.

```sh
docker compose exec -T sync-server dotnet Planner.SyncServer.dll create-invite 5 7
```

Electron 또는 Android의 **설정 → 동기화·기기**에서 HTTPS 서버 주소를 저장한 뒤 새 공간을 만들거나 일회용 코드로 연결합니다. 주 기기를 잃어버리면 보관한 복구 키로 복구합니다. 복구 직후 새 복구 키를 보관하세요.

## 로컬 모드와 데이터 이관

`PLANNER_MODE=single_user`가 기본값입니다. Electron의 다운로드형 서버와 WPF는 같은 PC에서 루프백 주소로 연결합니다. Android 에뮬레이터는 호스트 루프백의 별칭인 `http://10.0.2.2:5050`을 사용하며, 실제 Android 기기에서는 HTTPS 공용 서버를 사용합니다.

소규모 서버에는 `PLANNER_MODE=multi_user`, `PLANNER_DB_PROVIDER=sqlite`, `DB_CONNECTION_STRING=Data Source=/absolute/path/planner.db`를 지정할 수 있습니다. `PLANNER_PUBLIC_URL`에 HTTPS 주소, `PLANNER_SERVER_PEPPER`에 32자 이상의 임의 값도 지정합니다. TLS 종료 프록시의 IP만 `PLANNER_TRUSTED_PROXY`로 지정합니다. Kestrel에서 직접 HTTPS를 종료하는 구성도 사용할 수 있습니다.

기존 JSON을 이관하려면 멀티유저 DB 설정을 적용한 서버에서 `PLANNER_DATA_DIR`로 원본 폴더를 지정하고 명령을 실행합니다. R2 원본에는 `PLANNER_STORAGE=R2`와 기존 `R2_*` 환경 변수를 사용합니다.

```sh
dotnet Planner.SyncServer.dll import-json "이관용 주 기기" electron
```

명령 출력에 포함된 복구 키로 앱에서 주 기기를 등록하면 이관용 토큰이 폐기되고 새 복구 키가 발급됩니다. 출력은 비밀로 보관하세요. 기존 파일을 수정하지 않으며 같은 원본의 중복 이관을 거부합니다.

## 백업과 복원 리허설

운영 호스트에 `age`와 AWS CLI를 설치합니다. 백업 작업에 `R2_ACCOUNT_ID`, `R2_BUCKET_NAME`, `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY`, `PLANNER_BACKUP_RECIPIENT`를 전달합니다. R2 버킷에는 백업 접두사(기본 `planner-backup/`)의 객체를 30일 뒤 만료시키는 수명 주기 규칙을 적용합니다. 운영자의 스케줄러에서 다음 백업을 하루 한 번 실행합니다.

```sh
sh deploy/backup.sh backup
```

월 1회 `PLANNER_BACKUP_IDENTITY`에 age 개인 키 파일을 지정하고 최신 백업을 임시 DB에 복원합니다. 스크립트는 복원 뒤 기본 테이블을 조회하고 임시 DB를 삭제합니다.

```sh
sh deploy/backup.sh restore-check planner-20261228T030000Z.dump.age
```

## 서버 통합 검증

저장소 루트에서 다음 명령을 실행합니다. Node.js 22.13 이상이 필요합니다.

```sh
dotnet build SyncServer/Planner.SyncServer.csproj
node SyncServer/tests/multi-user.cjs
```
