# Planner 공용 동기화 서버 (Google Cloud Always Free + GitHub Actions Docker 배포)

운영 서버는 **Google Cloud Always Free (`e2-micro` · Ubuntu 22.04/24.04)**에 **Docker Compose**로 실행하며, 이미지 빌드와 배포는 **GitHub Actions + GHCR(`ghcr.io`)**으로 자동화합니다.

## 1. Google Cloud Always Free VM 최초 1회 세팅

1. Google Cloud 콘솔(**Compute Engine → VM instances → Create instance**)에서 무료 조건을 맞춰 VM을 생성합니다.
   - **Region (필수)**: 미국 무료 3개 리전 중 택 1 — `us-west1` (Oregon), `us-central1` (Iowa), `us-east1` (South Carolina) *(서울 리전 선택 시 유료)*
   - **Machine type**: `e2-micro` (1GB RAM · AMD64)
   - **Boot disk**: Ubuntu 22.04 또는 24.04 LTS + **Standard persistent disk (`pd-standard`) 30GB 이하** *(Balanced/SSD 선택 시 유료)*
   - **Firewall**: 직접 HTTPS(Caddy) 사용 시 **Allow HTTPS traffic** 체크 (Cloudflare Tunnel 사용 시 체크 불필요)
   - **SSH 키**: GitHub Actions 배포용 SSH 키 쌍을 생성(`ssh-keygen -t ed25519 -C "planner-deploy" -f gcp-planner`)해 공개키(`.pub`)를 VM **Security → Manage access → Add item**에 등록합니다.
   - **예산 알림**: Billing → Budgets & alerts에서 월 \$1 알림을 설정합니다.
2. VM에 SSH 접속해 최초 1회 부트스트랩 스크립트를 실행합니다.

```sh
# 직접 HTTPS(Caddy) 방식
curl -fsSL https://raw.githubusercontent.com/Dosan2883/Planner/main/deploy/gcp-bootstrap.sh -o gcp-bootstrap.sh
sudo bash gcp-bootstrap.sh

# Cloudflare Tunnel(포트 미개방) 방식
# sudo bash gcp-bootstrap.sh --tunnel
```

3. `gcp-bootstrap.sh`가 2GB 스왑, Docker, 자동 OS 보안 업데이트(`unattended-upgrades`), 그리고 랜덤 `PLANNER_SERVER_PEPPER`와 `POSTGRES_PASSWORD`가 채워진 `/opt/planner/.env`(`chmod 600`)를 자동 생성합니다. 파일에서 `PLANNER_DOMAIN`(및 터널 사용 시 `CLOUDFLARE_TUNNEL_TOKEN`)만 실제 값으로 수정하세요.

직접 비밀값을 새로 생성하려면 `openssl` 없이 아래 명령을 사용합니다.

```sh
# Linux / GCP Ubuntu (python3 기본 내장)
python3 -c 'import secrets; print(secrets.token_urlsafe(36))'   # PLANNER_SERVER_PEPPER
python3 -c 'import secrets; print(secrets.token_hex(24))'       # POSTGRES_PASSWORD
```

```powershell
# Windows PC (Node.js)
node -e "console.log(require('crypto').randomBytes(36).toString('base64url'))"  # PLANNER_SERVER_PEPPER
node -e "console.log(require('crypto').randomBytes(24).toString('hex'))"        # POSTGRES_PASSWORD
```

## 2. GitHub Actions 자동 배포 설정

GitHub 저장소의 **Settings → Secrets and variables → Actions**에 아래 값을 등록합니다.

| 구분 | 이름 | 설명 |
| --- | --- | --- |
| Secret | `GCP_HOST` | GCP VM 외부 IP (External IP) |
| Secret | `GCP_USER` | GCP VM SSH 사용자명 (공개키에 등록한 사용자명, 예: `planner-deploy`) |
| Secret | `GCP_SSH_KEY` | 배포용 SSH 개인 키 전문 (OpenSSH PEM) |
| Secret *(선택)* | `GCP_PORT` | SSH 포트 (기본값: `22`) |
| Secret *(선택)* | `GCP_SSH_KNOWN_HOSTS` | `ssh-keyscan -H <GCP_HOST>` 출력값 (미설정 시 배포 시 자동 조회) |
| Variable *(선택)* | `GCP_DEPLOY_PATH` | 서버 배포 경로 (기본값: `/opt/planner`) |
| Variable *(선택)* | `PLANNER_PUBLIC_URL` | 클라이언트 빌드 시 기본 주입할 `https://planner.example.com` 주소 |
| Secret *(선택)* | `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` | Android Release APK 자동 서명용 키스토어 |

설정 완료 후 `main` 브랜치에 서버 관련 변경을 푸시하거나 Actions 탭에서 **Deploy SyncServer to GCP**를 실행하면:
1. GitHub Actions에서 `dotnet build` 및 `multi-user.cjs` 통합 테스트 수행
2. `linux/amd64,linux/arm64` 멀티아키텍처 Docker 이미지를 빌드해 GHCR에 푸시
3. GCP VM으로 `docker-compose.yml` 및 `deploy/` 설정 전송 후 `docker compose pull && docker compose up -d --no-build` 실행 및 `healthy` 검증

클라이언트(Windows ZIP + Android APK)는 `git tag v1.0.0 && git push origin v1.0.0` 푸시 시 **Build and Release Clients** 워크플로우가 GitHub Releases에 자동 업로드합니다.

## 3. 수동 기동 및 초대 코드 발급

```sh
# 기본(Caddy 자동 HTTPS)
docker compose up -d --build
curl --fail https://planner.example.com/health

# Cloudflare Tunnel 모드
docker compose -f docker-compose.yml -f deploy/docker-compose.tunnel.yml up -d --build
```

공간 생성은 기본적으로 `invite_only`입니다. 최대 5회 사용 가능한 7일 유효 초대 코드를 발급합니다.

```sh
cd /opt/planner
docker compose exec -T sync-server dotnet Planner.SyncServer.dll create-invite 5 7
```

## 4. 기존 JSON 데이터 이관

```sh
cd /opt/planner
docker compose run --rm -v /path/to/legacy-data:/legacy:ro -e PLANNER_DATA_DIR=/legacy \
  sync-server dotnet Planner.SyncServer.dll import-json "이관용 주 기기" electron
```

## 5. 백업과 복원 리허설

R2 버킷에는 `planner-backup/` 접두사 30일 만료 수명 주기 규칙을 적용하고, 호스트 `cron`에서 일일 백업을 실행합니다.

```sh
cd /opt/planner
sh deploy/backup.sh backup
sh deploy/backup.sh list
PLANNER_BACKUP_IDENTITY=/secure/age-key.txt sh deploy/backup.sh restore-check planner-20261228T030000Z.dump.age
PLANNER_BACKUP_IDENTITY=/secure/age-key.txt sh deploy/backup.sh restore planner-20261228T030000Z.dump.age --confirm-overwrite
```

## 배포 자동화의 필수 설정

GitHub Actions 배포에는 검증된 SSH 호스트 키를 담은 `GCP_SSH_KNOWN_HOSTS` 시크릿이 필요합니다. 배포 경로는 절대 경로로 설정하고 영문자·숫자·`_`·`-`·`.`·`/`만 사용하세요. 자동 배포는 빌드된 커밋의 이미지 태그를 사용합니다.

Android 릴리스 APK를 생성하려면 `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` 시크릿이 모두 필요합니다. 워크플로는 서명된 APK를 검증한 뒤 게시합니다.
