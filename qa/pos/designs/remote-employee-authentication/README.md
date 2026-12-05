# Remote employee authentication — v1 freeze

Frozen `2026-11-04T02:01:03Z` before execution. Scope: #49/#50 local remote LOGIN, REFRESH,
CURRENT and LOGOUT, including original/physical identity, one-shot exchange, persistence,
renewal, revocation and private disclosure. Every case/variant starts `NOT RUN`.

- [Cases and unchanged expectations](cases.md): 7 controlled supporting, 10 required
  genuine service/RPC/SQLite and 2 separate runtime/owner qualification cases.
- [Synthetic fixtures](fixtures.json)
- [Public authentication protocol](../../contracts/local-rpc-authentication-exchange-v1.md)

The renewed issued session ID and both tokens change; original employee/device/branch,
work lineage/deadline remain. A separate freshly authenticated successor binding may use
the same exact still-current physical connection. The original binding never adopts it.
One original exchange invokes authentication work once. Lost login/refresh reply requires
explicit local re-login; unknown logout keeps pending revocation intent while Client locks.

Supporting codec/lifecycle checks establish no native approval, authenticated LAN, durable
storage, actual RPC, business authority or acceptance. Required non-device integration
cannot be deferred merely because platform/owner runs remain separate.

| Frozen file | SHA-256 |
| --- | --- |
| `cases.md` | `11733db43b1db894b73ded18006f0a6cdb86a653f0e94917826c16efc80ea46b` |
| `fixtures.json` | `922509c2936525d54f02e541bd9d521d825ab5451fd75dd5e00dec0ea5f7c9ee` |

Keep execution records separate and preserve this v1. Corrections require a separately
versioned requirements rationale retaining prior expectations/results. No new owner policy
choice is needed for the defined assertions; unspecified wording/defaults are not invented.
