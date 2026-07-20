# Game VPN architecture

The MVP stays in `:app` and uses Fragment/XML/ViewBinding, Hilt, Navigation Component, Retrofit/OkHttp, DataStore, and Kotlin Flow. `mock` and `real` are product flavors; production artifacts use `realRelease`.

The feature is divided into model, domain contracts/algorithms, data, VPN adapter/service, presentation, and RecyclerView adapters. Flavor modules bind the same contracts to deterministic in-memory implementations or Retrofit/WireGuard implementations. UI state is a `StateFlow`; navigation, permission, launch, and snackbar-like messages use a buffered single-consumer `Channel`.

The coordinator owns no coroutine scope and exposes suspend operations. The ViewModel owns screen work; the foreground service owns Stop-notification work. The state path is Idle → MeasuringDirect → SelectingServer → RequestingVpnPermission → CreatingSession → Connecting → WaitingForHandshake → MeasuringTunnel → Connected. Reconnect, disconnect, and failure are explicit states.

Private key handling is intentionally asymmetric: `WireGuardSessionConfig` cannot contain a private key. Real Mode creates an ephemeral `KeyPair`, sends only its public key to the backend, keeps the private key in tunnel runtime memory, and clears it on disconnect or failure. No token, private key, or complete configuration is logged.

Only the selected game is included in per-app routing. Diagnostics defaults on for the MVP and additionally allowlists the booster package so after-probe traffic traverses the tunnel. Package visibility is limited to launcher activities through `<queries>`; `QUERY_ALL_PACKAGES` is not used.

Process recreation obtains state from the Hilt singleton controller/coordinator. The service uses `START_NOT_STICKY`, so process death never reconnects a tunnel automatically. A backend session that survives local teardown must be reconciled/revoked; failed revokes are recorded in DataStore for later cleanup.
