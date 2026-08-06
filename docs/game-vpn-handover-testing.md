# Game VPN handover testing on a real device

This checklist verifies Wi-Fi to cellular and cellular to Wi-Fi recovery. It
requires the `realDebug` build, a working backend session API, a WireGuard edge,
and the UDP or HTTPS probe target returned for that edge.

## Preparation

1. Install `realDebug` on a phone with an active SIM and Wi-Fi connection.
2. Exempt the app from battery optimization for the duration of the test.
3. Enable mobile data, then enable **Continue boost on mobile data** on the
   server-selection screen.
4. Select an installed game that produces continuous traffic. A browser added
   through **Add app** can also be used with a controlled HTTPS test page.
5. On the edge server, observe the peer without printing keys:

   ```shell
   watch -n 1 wg show wg0 endpoints latest-handshakes transfer
   ```

6. Filter Logcat by `Game VPN`. Logs and screenshots must not include session
   tokens, private keys, or complete WireGuard configurations.

## Wi-Fi to 4G/5G

1. Start the boost on Wi-Fi and wait for **Connected**.
2. Record the session ID and selected edge in the backend dashboard.
3. Keep game or controlled HTTPS traffic active.
4. Disable Wi-Fi from Quick Settings without enabling airplane mode.
5. Verify `Connected -> Reconnecting (WIFI -> CELLULAR) -> Connected`.
6. Verify the edge sees the peer endpoint move to the cellular public address.
7. Verify the backend received no additional create-session or revoke request.
8. Open Diagnostics and record passive/full-restart result and duration.

## 4G/5G to Wi-Fi

1. Start a session with Wi-Fi disabled.
2. Enable Wi-Fi and join an access point with validated Internet.
3. Verify the same session and edge remain active and Diagnostics reports
   `CELLULAR -> WIFI`.

## Failure and race cases

- Join Wi-Fi without Internet: it must not replace validated cellular.
- Disable both networks for less than 30 seconds, then restore one: the session
  should recover without a backend session replacement.
- Disable both networks for more than 30 seconds: the tunnel must fail with
  `NO_INTERNET` and clean up its in-memory key.
- Toggle Wi-Fi three times quickly: only the stable result after the 750 ms
  debounce should be recovered.
- Disable **Continue boost on mobile data**, then remove Wi-Fi: the session must
  stop with `MOBILE_DATA_NOT_ALLOWED`.
- Background the booster, keep the game open, and switch networks: recovery must
  continue from the foreground service.
- Rotate/recreate the Activity during recovery: no duplicate recovery may start.
- In `realDebug`, use **Force local recovery** to verify the full restart branch.

## Acceptance

- Passive recovery completes within 5 seconds when the device and network allow
  standard WireGuard roaming.
- Full local restart completes within a further 15 seconds after the new
  physical network is validated.
- Session ID, edge, tunnel address, and ephemeral key remain unchanged during a
  successful handover.
- Successful handover causes no backend create/revoke calls.
- At most one local restart occurs per handover.
- The official WireGuard backend does not guarantee zero packet loss or
  zero-leak during the short full `DOWN -> UP` fallback interval; do not market
  the MVP as bonding, multipath, or uninterrupted transport.
