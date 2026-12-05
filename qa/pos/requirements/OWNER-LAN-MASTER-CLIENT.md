# Owner directive: LAN Master and multiple Clients

Date: 15 November 2026. This records the owner's current local-LAN priority and
observable acceptance scope. It supplements the original requirements; it does not
waive existing security, business, durability, platform or independent-test rules.

## Priority

Complete the Master–Client LAN foundation before #83 and unrelated POS features.
Continue implementation, integration, review and required automated verification.
Resume unrelated features only after required LAN verification and the owner's
final physical-device testing. Physical interaction must not prevent completion of
independent implementation and verification work.

## Required observable behavior

1. A device can be set up as the authoritative branch Master. Other devices can
   discover it, explicitly select the intended trusted Master, complete genuine
   device admission/pairing and authenticate an employee. Discovery alone grants
   neither trust nor business access.
2. One Master serves at least two simultaneously connected Clients on the same
   local network. Android, Windows and macOS must work in their supported roles.
   Unfinished iOS-native work is tracked separately unless shared LAN work depends
   on it. The original broader platform scope remains intact.
3. Clients perform the necessary production business workflows through the Master,
   including their real UI paths. A disconnected Client cannot act as another
   authoritative writer. Current Master-side access rules apply to all requests
   and disclosures.
4. Business changes originating on any participating device become visible on all
   affected authorized Clients automatically, without a manual Refresh action.
5. Interrupted connections recover reliably. Clients obtain consistent snapshots,
   retain change progress, recover missed changes and converge after reconnection.
6. Simultaneous operations preserve business invariants and data consistency.
   Conflicts are handled correctly; no lost updates or duplicated transactions.
   Original uncertain-operation identity is retained across retries and recovery.
7. Restarting either Master or Client preserves committed data, unresolved outcomes
   and protected identities, and allows reliable reconnection and synchronization.
8. Relevant failures and skipped required tests are investigated. A skipped,
   blocked or unexecuted test is never reported as passing.

## Verification and delivery

- Reuse the existing architecture and official dependencies. Complete missing
  production integration rather than substituting demonstrations or mock services.
- Required automation includes real TCP communication and multiple independent
  processes, with genuine production admission/storage/session/business paths;
  isolated tests and synthetic admission substitutes alone are insufficient.
- Review architecture, authorization, races, transaction consistency, missed
  notifications, conflicts and recovery. Preserve frozen expectations and failures.
- Provide current installable native candidates where the environment supports
  building them, with exact source/artifact identities and a complete manual plan.
- The manual plan covers initial setup, admission, authentication, concurrent
  business operations, automatic updates, connection loss/reconnection, conflict
  handling, Master restart, Client restart and final data consistency with one real
  Master and at least two simultaneous Clients.
- Distinguish compilation, automated production integration and actual physical-
  device/owner results. Real-device acceptance requires actual execution.
- Keep existing implementation issues/dependencies and the live tracker current.
  Central implementation, verification and real financial operations remain held.
