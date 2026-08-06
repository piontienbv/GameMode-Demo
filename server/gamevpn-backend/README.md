# Oracle Cloud Game VPN Lab Backend

This directory is the control plane and single Oracle edge for the Android
`real` flavor. FastAPI talks directly to the host WireGuard interface through
`wg`; WG-Easy is not installed or called.

## Oracle prerequisites

Use an Ubuntu 22.04/24.04 Ampere or AMD VM with a reserved public IPv4. In both
the OCI Network Security List/NSG and any enabled host firewall, allow:

- TCP 22 from your administration IP only.
- TCP 80 and 443 from the Internet for Caddy and ACME.
- UDP 51830 from the Internet for `gamevpn0`.

Do not expose TCP 8080. FastAPI binds only to `127.0.0.1`; Caddy is its public
TLS entry point. sslip.io resolves the generated
`api.<public-ip-with-dashes>.sslip.io` name without a DNS account.
The installer also adds the matching host `iptables` INPUT rule while
`gamevpn0` is up; the OCI ingress rule is still required.

## Install

Copy this directory to the VM, then run:

```bash
cd gamevpn-backend
sudo bash deploy/install-ubuntu.sh
```

You may pass the reserved public IPv4 as the first argument if automatic
detection is unsuitable. The installer:

1. Installs WireGuard, Caddy and Python.
2. generates the WireGuard private key and API bearer token on the VM;
3. creates `gamevpn0` on UDP 51830 with NAT for `10.66.0.0/24`;
4. installs the backend as a restricted systemd service with `CAP_NET_ADMIN`;
5. configures Caddy HTTPS for the sslip.io hostname.

It never prints either secret. They remain in root-readable files under
`/etc/wireguard` and `/etc/gamevpn`.

## Configure Android without sharing a secret

On your own workstation, obtain the public hostname and token over your SSH
session. Put them directly in the ignored root `local.properties` file:

```properties
GAME_VPN_BASE_URL=https://api.203-0-113-10.sslip.io/
GAME_VPN_API_TOKEN=replace-with-the-value-read-locally-over-ssh
```

Never paste the token into chat, source control, screenshots, CI logs, or an
issue. It is compiled into the lab APK and is therefore not production-grade
device authentication. Rotate it by changing `GAMEVPN_API_TOKEN` in
`/etc/gamevpn/backend.env`, restarting the backend, and rebuilding the APK.

## Verify

These commands reveal no secrets:

```bash
systemctl --no-pager --full status wg-quick@gamevpn0 gamevpn-backend caddy
sudo wg show gamevpn0
curl --fail "https://api.PUBLIC-IP-WITH-DASHES.sslip.io/healthz"
curl --fail "https://api.PUBLIC-IP-WITH-DASHES.sslip.io/v1/probe?nonce=lab123"
```

Build and install `realDebug`, connect a supported installed game, then check
that `sudo wg show gamevpn0` has a recent handshake and transfer counters.
Session creation, status, expiry, and revoke are persisted in
`/var/lib/gamevpn/gamevpn.db`; expired peers are removed automatically.

Useful logs:

```bash
journalctl -u gamevpn-backend -u wg-quick@gamevpn0 -u caddy -f
```

The backend deliberately does not log request bodies, bearer tokens, client
public keys, private keys, or complete WireGuard configurations.

## Development tests

```bash
python -m venv .venv
.venv/bin/pip install -e '.[test]'
.venv/bin/pytest
```
