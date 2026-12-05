# New-device branch RPC namespace

This local #49 contract applies to **new** SDK-bound device preparations and
acquisitions. It does not change persisted identity/document formats, grant
admission or authorize a connection.

- The AppId is exactly
  `ukkera-pos.rpc.branch.v1:<organizationUuid>:<companyUuid>:<branchUuid>`,
  using the three canonical branch identifiers. It is shared by every peer of
  that branch; device IDs and private device names do not alter it.
- The shared new-target editor derives and displays this AppId from the entered
  branch, rather than asking the operator to invent or edit it. Invalid scope or
  other invalid required input prevents submission. Private names and requested
  capability codes retain their existing exact-input validation.
- Shared review/preparation and SDK acquisition reject a nonmatching AppId
  before creating a new retained intent or invoking native acquisition. A caller
  bypassing the editor does not bypass this rule.
- The native target independently rejects a nonmatching AppId before any new SDK
  acquisition intent, key/SDK construction or signing.
- The Master independently rejects a new SDK-bound pairing definition unless
  its AppId matches both the requested branch and the actual original Master's
  retained AppId. Legacy absence of a Master original does not authorize a new
  SDK-bound pairing for this profile. Existing branch/admission/possession/current
  head/security checks remain required.
- An incompatible retained SDK-bound definition may be inspected as original
  DATA, but cannot obtain a new head approval/signature or admission authority
  under this profile. This is refusal, not alteration of historical evidence.
  Shared new response/proof/successor-intent paths also refuse a known incompatible
  namespace before retaining new attempt markers. Native targets independently
  refuse new response/successor signing; completed original replies remain readable.
- Completed historical originals remain exact readable DATA, including a formerly
  chosen AppId. No codec rewrite, relabeling, replacement acquisition, automatic
  retry or upgrade is permitted. Historical readability is not RPC compatibility
  or current admission authority. A recovered intent that has not yet acquired
  its SDK identity must satisfy the new rule before beginning acquisition.

Automated shared DATA/controlled-gateway checks may verify derivation and refusal
ordering, but do not establish native custody, actual storage effects, Master
admission, live LAN/RPC or restart behavior. Device execution remains in #63;
genuine non-device production integration remains in #59.
