# Owner clarification: Master-authoritative access control

This records the owner’s project directive; it does not add a new business feature.

- The local Master is the primary authoritative enforcement point for permissions,
  authorization and session revocation. Protected operations must use the current
  authoritative employee permission and session state, independently of Client
  UI enforcement or acknowledgement.
- Enforce this when Clients have stale permissions, are disconnected during
  revocation, miss notifications, keep an existing RPC session, reconnect or
  restart with stale state, or issue requests that are in progress when access
  changes. A previously obtained Client grant is not current Master authority.
- The Client should update its UI, clear sensitive state where appropriate and
  prevent actions already known to be unauthorized. This improves user experience
  but cannot replace independent Master checks.
- Apply the requirement consistently across authentication, admission, sessions,
  RPC and business operations. Preserve existing durable original-result recovery,
  security and data-integrity requirements; historical authority is not a new
  current grant.

Source: owner instruction titled “Master-Authoritative Permission and Session
Enforcement.” Original requirements remain authoritative. Completion evidence must
separate actual production integration from controlled-port/unit observations.
