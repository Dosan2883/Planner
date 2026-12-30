#!/usr/bin/env bash
set -euo pipefail

# Google Cloud Always Free (Compute Engine e2-micro, Ubuntu 22.04 / 24.04) 최초 1회 서버 세팅 스크립트
# 사용 예:
#   직접 HTTPS(Caddy, VM에서 Allow HTTPS traffic 체크): sudo bash gcp-bootstrap.sh
#   Cloudflare Tunnel(포트 미개방):                      sudo bash gcp-bootstrap.sh --tunnel

USE_TUNNEL=false
DEPLOY_DIR="${DEPLOY_DIR:-/opt/planner}"
DEPLOY_USER="${SUDO_USER:-$(id -un)}"

for arg in "$@"; do
  case "$arg" in
    --tunnel) USE_TUNNEL=true ;;
    *) echo "Usage: sudo bash $0 [--tunnel]" >&2; exit 1 ;;
  esac
done

if [ "$(id -u)" -ne 0 ]; then
  echo "root 권한(sudo)으로 실행해 주세요." >&2
  exit 1
fi

echo "[1/5] OS 패키지 업데이트 및 자동 보안 업데이트(unattended-upgrades) 설정"
export DEBIAN_FRONTEND=noninteractive
apt-get update -y
apt-get upgrade -y
apt-get install -y ca-certificates curl gnupg unattended-upgrades
apt-get install -y age || echo "참고: age 패키지 설치를 건너뛰었습니다 (백업 설정 시 별도 설치 가능)."
apt-get install -y awscli 2>/dev/null || echo "참고: Ubuntu 24.04에서는 R2 백업 설정 시 AWS CLI v2를 별도 설치하세요."
dpkg-reconfigure -f noninteractive unattended-upgrades

echo "[2/5] e2-micro (1GB RAM) 등 저메모리 VM용 2GB 스왑 확인"
mem_mb="$(awk '/MemTotal:/ {print int($2/1024)}' /proc/meminfo)"
if [ "$mem_mb" -lt 2048 ] && ! swapon --show | grep -q '/swapfile'; then
  echo "메모리 ${mem_mb}MB 감지 -> 2GB /swapfile 생성"
  fallocate -l 2G /swapfile || dd if=/dev/zero of=/swapfile bs=1M count=2048
  chmod 600 /swapfile
  mkswap /swapfile
  swapon /swapfile
  if ! grep -q '^/swapfile ' /etc/fstab; then
    echo '/swapfile none swap sw 0 0' >> /etc/fstab
  fi
fi

echo "[3/5] Docker Engine 및 Docker Compose v2 플러그인 설치"
if ! command -v docker >/dev/null 2>&1; then
  install -m 0755 -d /etc/apt/keyrings
  curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
  chmod a+r /etc/apt/keyrings/docker.asc
  . /etc/os-release
  echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu ${VERSION_CODENAME} stable" \
    > /etc/apt/sources.list.d/docker.list
  apt-get update -y
  apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
fi
systemctl enable --now docker
if id "$DEPLOY_USER" >/dev/null 2>&1; then
  usermod -aG docker "$DEPLOY_USER"
fi

echo "[4/5] 방화벽 상태 확인"
if [ "$USE_TUNNEL" = false ]; then
  if command -v ufw >/dev/null 2>&1 && ufw status | grep -q "Status: active"; then
    ufw allow 443/tcp
  fi
  echo "직접 HTTPS 모드: GCP 콘솔 VM 설정에서 'Allow HTTPS traffic'(TCP 443)이 체크되어 있는지 확인하세요."
else
  echo "Cloudflare Tunnel 모드: 인바운드 포트 443 개방이 필요하지 않습니다."
fi

echo "[5/5] 배포 디렉터리 및 초기 .env 준비 ($DEPLOY_DIR)"
install -d -m 755 -o "$DEPLOY_USER" -g "$DEPLOY_USER" "$DEPLOY_DIR" "$DEPLOY_DIR/deploy"

gen_pepper() {
  if command -v python3 >/dev/null 2>&1; then
    python3 -c 'import secrets; print(secrets.token_urlsafe(36))'
  else
    head -c 36 /dev/urandom | base64 | tr -d '\n' | tr '+/' '-_' | tr -d '='
  fi
}

gen_password() {
  if command -v python3 >/dev/null 2>&1; then
    python3 -c 'import secrets; print(secrets.token_hex(24))'
  else
    od -An -tx1 -N24 /dev/urandom | tr -d ' \n'
  fi
}

if [ ! -f "$DEPLOY_DIR/.env" ]; then
  pepper="$(gen_pepper)"
  pg_pass="$(gen_password)"
  umask 077
  {
    printf 'PLANNER_DOMAIN=planner.example.com\n'
    printf 'PLANNER_SPACE_CREATE_MODE=invite_only\n'
    printf 'PLANNER_SERVER_PEPPER=%s\n' "$pepper"
    printf 'POSTGRES_PASSWORD=%s\n' "$pg_pass"
    if [ "$USE_TUNNEL" = true ]; then
      printf 'COMPOSE_FILE=docker-compose.yml:deploy/docker-compose.tunnel.yml\n'
      printf 'CLOUDFLARE_TUNNEL_TOKEN=replace-with-cloudflare-tunnel-token\n'
    fi
  } > "$DEPLOY_DIR/.env"
  chown "$DEPLOY_USER:$DEPLOY_USER" "$DEPLOY_DIR/.env"
  chmod 600 "$DEPLOY_DIR/.env"
  echo "초기 .env 파일을 자동 생성했습니다 (랜덤 PEPPER/POSTGRES_PASSWORD 반영 완료)."
fi

cat <<EOF

초기 세팅이 완료되었습니다.
다음 단계:
1. 새 SSH 세션으로 다시 접속해 docker 그룹 권한을 반영합니다.
2. $DEPLOY_DIR/.env 파일을 열어 PLANNER_DOMAIN(및 터널 사용 시 CLOUDFLARE_TUNNEL_TOKEN)만 실제 값으로 수정합니다.
3. GitHub 저장소 Settings -> Secrets and variables -> Actions에 GCP_HOST, GCP_USER, GCP_SSH_KEY를 등록합니다.
4. main 브랜치에 푸시하거나 Actions 탭에서 'Deploy SyncServer to GCP'를 실행합니다.
EOF
