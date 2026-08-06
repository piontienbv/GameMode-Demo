# WireGuard demo edge

Use a Linux host or VM with kernel WireGuard support. Do not package a WireGuard kernel inside Docker. The backend must allocate unique client addresses, accept only a client public key, return short-lived configuration, expose status/revoke endpoints, and remove peers at expiry/revoke. The implemented Oracle lab is in [`server/gamevpn-backend`](../server/gamevpn-backend/README.md).

Example host preparation (adapt interface names and ranges):

```bash
sudo apt-get install wireguard-tools nftables
sudo sysctl -w net.ipv4.ip_forward=1
sudo sysctl -w net.ipv6.conf.all.forwarding=1
sudo nft add table inet gamevpn
sudo nft 'add chain inet gamevpn forward { type filter hook forward priority 0; policy drop; }'
sudo nft add rule inet gamevpn forward iifname gamevpn0 accept
sudo nft add rule inet gamevpn forward oifname gamevpn0 ct state established,related accept
sudo nft add table ip gamevpn_nat
sudo nft 'add chain ip gamevpn_nat postrouting { type nat hook postrouting priority 100; }'
sudo nft add rule ip gamevpn_nat postrouting ip saddr 10.66.0.0/24 oifname eth0 masquerade
sudo ufw allow 51830/udp
```

`/etc/wireguard/gamevpn0.conf` should contain the server private key only on the edge, an address such as `10.66.0.1/24`, and UDP port `51830`. Add/remove peers through the privileged backend worker; never send the server private key to clients.

Run a minimal UDP echo service on a separate configured port. It must echo the exact received datagram and apply rate limits; the Android probe rejects responses whose nonce differs. Provide an HTTPS `/probe?nonce=...` fallback that returns the nonce with no caching.

End-to-end verification requires real infrastructure:

1. Record the public IP in an installed launcher app before connecting.
2. Connect with that app selected and verify its exit IP is the edge IP.
3. Verify Diagnostics after-probes have tunnel metrics and a fresh handshake/RX increase.
4. Open an app outside the allowlist and verify it still uses the direct public IP.
5. Stop from the notification and verify local tunnel teardown and backend peer revocation.
