#!/usr/bin/env bash
set -euo pipefail

if [[ "${EUID}" -ne 0 ]]; then
  echo "Run with sudo: sudo bash deploy/install-ubuntu.sh [PUBLIC_IPV4]" >&2
  exit 1
fi

SOURCE_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y ca-certificates curl debian-keyring debian-archive-keyring \
  apt-transport-https gnupg wireguard-tools iptables openssl python3 python3-venv

PUBLIC_IPV4="${1:-}"
if [[ -z "${PUBLIC_IPV4}" ]]; then
  PUBLIC_IPV4="$(curl --fail --silent --show-error --max-time 10 https://api.ipify.org)"
fi
if [[ ! "${PUBLIC_IPV4}" =~ ^([0-9]{1,3}\.){3}[0-9]{1,3}$ ]]; then
  echo "A valid public IPv4 is required." >&2
  exit 1
fi
GAMEVPN_DOMAIN="api.${PUBLIC_IPV4//./-}.sslip.io"
OUTBOUND_INTERFACE="$(ip -o route get 1.1.1.1 | awk '{for (i=1; i<=NF; i++) if ($i=="dev") {print $(i+1); exit}}')"
if [[ -z "${OUTBOUND_INTERFACE}" ]]; then
  echo "Could not determine the outbound network interface." >&2
  exit 1
fi

if ! command -v caddy >/dev/null 2>&1; then
  curl --fail --silent --show-error \
    https://dl.cloudsmith.io/public/caddy/stable/gpg.key \
    | gpg --dearmor --yes -o /usr/share/keyrings/caddy-stable-archive-keyring.gpg
  curl --fail --silent --show-error \
    https://dl.cloudsmith.io/public/caddy/stable/debian.deb.txt \
    -o /etc/apt/sources.list.d/caddy-stable.list
  apt-get update
  apt-get install -y caddy
fi

id gamevpn >/dev/null 2>&1 || useradd --system --home /nonexistent --shell /usr/sbin/nologin gamevpn
install -d -m 0755 /opt/gamevpn-backend /etc/gamevpn
install -d -o gamevpn -g gamevpn -m 0700 /var/lib/gamevpn
cp -a "${SOURCE_ROOT}/." /opt/gamevpn-backend/
rm -rf /opt/gamevpn-backend/.venv /opt/gamevpn-backend/.pytest_cache
python3 -m venv /opt/gamevpn-backend/.venv
/opt/gamevpn-backend/.venv/bin/pip install --disable-pip-version-check /opt/gamevpn-backend

install -d -m 0700 /etc/wireguard
if [[ ! -s /etc/wireguard/gamevpn0.key ]]; then
  umask 077
  wg genkey > /etc/wireguard/gamevpn0.key
fi
WG_PRIVATE_KEY="$(< /etc/wireguard/gamevpn0.key)"
cat > /etc/wireguard/gamevpn0.conf <<EOF
[Interface]
Address = 10.66.0.1/24
ListenPort = 51830
PrivateKey = ${WG_PRIVATE_KEY}
PostUp = iptables -I INPUT 1 -p udp --dport 51830 -j ACCEPT; iptables -I FORWARD 1 -i %i -j ACCEPT; iptables -I FORWARD 1 -o %i -m conntrack --ctstate ESTABLISHED,RELATED -j ACCEPT; iptables -t nat -I POSTROUTING 1 -s 10.66.0.0/24 -o ${OUTBOUND_INTERFACE} -j MASQUERADE
PostDown = iptables -D INPUT -p udp --dport 51830 -j ACCEPT; iptables -D FORWARD -i %i -j ACCEPT; iptables -D FORWARD -o %i -m conntrack --ctstate ESTABLISHED,RELATED -j ACCEPT; iptables -t nat -D POSTROUTING -s 10.66.0.0/24 -o ${OUTBOUND_INTERFACE} -j MASQUERADE
EOF
chmod 0600 /etc/wireguard/gamevpn0.conf /etc/wireguard/gamevpn0.key

cat > /etc/sysctl.d/99-gamevpn.conf <<EOF
net.ipv4.ip_forward=1
EOF
sysctl --system >/dev/null

if [[ ! -s /etc/gamevpn/backend.env ]]; then
  API_TOKEN="$(openssl rand -hex 32)"
  cat > /etc/gamevpn/backend.env <<EOF
GAMEVPN_API_TOKEN=${API_TOKEN}
GAMEVPN_PUBLIC_HOST=${GAMEVPN_DOMAIN}
GAMEVPN_DB_PATH=/var/lib/gamevpn/gamevpn.db
GAMEVPN_GAMES_FILE=/opt/gamevpn-backend/config/games.json
GAMEVPN_NODE_ID=oracle-lab-1
GAMEVPN_NODE_NAME=Oracle Cloud Lab
GAMEVPN_NODE_CITY=Singapore
GAMEVPN_NODE_COUNTRY_CODE=SG
GAMEVPN_WG_INTERFACE=gamevpn0
GAMEVPN_WG_ENDPOINT_PORT=51830
GAMEVPN_WG_SUBNET=10.66.0.0/24
GAMEVPN_SESSION_TTL_SECONDS=3600
EOF
  chmod 0600 /etc/gamevpn/backend.env
fi

cat > /etc/gamevpn/caddy.env <<EOF
GAMEVPN_DOMAIN=${GAMEVPN_DOMAIN}
EOF
chmod 0644 /etc/gamevpn/caddy.env
install -m 0644 "${SOURCE_ROOT}/deploy/Caddyfile" /etc/caddy/Caddyfile
install -d -m 0755 /etc/systemd/system/caddy.service.d
cat > /etc/systemd/system/caddy.service.d/gamevpn.conf <<EOF
[Service]
EnvironmentFile=/etc/gamevpn/caddy.env
EOF
install -m 0644 "${SOURCE_ROOT}/deploy/gamevpn-backend.service" \
  /etc/systemd/system/gamevpn-backend.service

systemctl daemon-reload
systemctl enable --now wg-quick@gamevpn0.service
systemctl enable --now gamevpn-backend.service
systemctl enable --now caddy.service

echo "Game VPN backend installed at https://${GAMEVPN_DOMAIN}"
echo "The API token remains in /etc/gamevpn/backend.env and was not printed."
