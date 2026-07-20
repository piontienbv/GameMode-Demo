# Network measurement

Each probe sends two warm-ups followed by ten statistical samples. Warm-ups are discarded. UDP echo validates a random nonce; HTTPS fallback uses an operator-controlled HTTPS endpoint, `no-cache/no-store`, and equivalent per-call timeouts. The app does not use ICMP or shell ping.

- RTT is the median of successful statistical samples.
- Loss is failed samples divided by ten.
- Jitter is the median absolute difference between adjacent successful RTT samples; pairs separated by a failed sample do not contribute.
- Route score is `RTT + jitter*2 + loss*400 + loadRatio*100`. Fewer than five successes adds 1000. Unreachable, maintenance, and full nodes are ineligible.
- Scores within `max(5, 5%)` use loss, jitter, success count, then RTT as tie-breakers.

Direct and tunnel metrics are comparable only when they use the same target, each has at least six successes, loss is at most 50%, the underlying network is unchanged, and data is valid. Otherwise the verdict is `INCONCLUSIVE`.

`WORSE` covers RTT regression above 15%, loss regression of at least two percentage points, jitter regression of at least `max(5 ms, 25%)`, or an unstable tunnel. `IMPROVED` requires RTT improvement of at least 10%, no significant regression, plus jitter improvement of at least `max(2 ms, 10%)` or loss improvement of at least 0.5 points. `SLIGHTLY_IMPROVED` requires quality-score improvement of at least 5%, two improved metrics, and no significant regression. Remaining valid outcomes are `SIMILAR`.

UI terminology is deliberate: node probes are “Latency to accelerator”; the post-connect probe is “Tunnel latency.” These are network measurements, not RAM/FPS/CPU claims.
