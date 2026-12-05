# Shared food source continuity — v1

Additive, frozen acceptance design for the local restaurant/café work tracked by
#50 and #42. Status: **NOT RUN**. This directory contains requirements, inputs and
expected outcomes; it contains no execution or completion evidence.

Seven focused cases cover compatible editable menu and recipient inputs during
same-principal permission/session refresh. They distinguish original user input
from current authorization, current source details and a staged original business
operation. A retained ID or earlier confirmation is never permission to act.

[cases.md](cases.md) defines the actions and oracles. [fixtures.json](fixtures.json)
defines independent synthetic business fixtures. [source-manifest.json](source-manifest.json)
links requirement sections and the original 141-scenario register.
[freeze.json](freeze.json) seals those four files. Its SHA-256 is the freeze
identifier; the manifest does not hash itself.

The specification requires client/common UI observations, the protected
same-device gateway, actual local RPC and durable Master readback where applicable.
Only the handoff-directory version-2 read surface is concretely named by the
assigned public contract. Binding gaps in cases.md must be recorded before
execution; a domain-only result or a fabricated gateway cannot satisfy them.

The cases use synthetic local data with WAN/central services disconnected.
Central obligations remain deferred. Windows, macOS, Android, iPhone and iPad
remain required roles; unexecuted platforms, native storage drivers, physical
devices and fault variants remain unverified.

No earlier frozen expectation is changed, and this focused design does not claim
complete coverage of any linked original scenario. An oracle correction requires
a separately derived version and rationale while retaining v1.
