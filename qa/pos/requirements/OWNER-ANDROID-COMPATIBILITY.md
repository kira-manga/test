# Owner directive — Android compatibility and runtime verification

31 October 2026. Requirements and observable acceptance, not implementation evidence.

- The local POS must genuinely operate on Android API 24 and newer supported
  versions, including native setup, enrollment, authentication, protected storage,
  sessions and business workflows. An installable APK alone is insufficient.
- Use genuine AndroidKeyStore capabilities available on the device. OS-isolated
  protection may use the OS-protected software provider; a policy requiring secure
  hardware must never accept software. A policy requiring StrongBox specifically
  must never accept generic hardware, unclassified hardware or software.
- Security observations must be truthful. Lack of a public facility to identify
  the exact hardware kind is not evidence of TEE or StrongBox. Where a requested
  guarantee cannot be established, refuse that policy explicitly; do not substitute
  another policy, generate replacement keys or manufacture successful evidence.
- Preserve nonexportable keys, protected application/UID and storage boundaries,
  unlocked-user requirements, current Master-authoritative authorization, encrypted
  records, original identities, anti-rollback and recovery invariants. Compatibility
  must not bypass these checks or reset existing state.
- Protected native file opens must preserve final-component symlink refusal and
  atomic close-on-exec. Actual file access flags, directory/file identities, locks
  and ownership must remain observable and enforced on older Android versions.
  Directory enumeration must remain streaming/bounded and reject excess or invalid
  names rather than allocate an unbounded listing or truncate it. Native closure
  failures remain unproved; never retry a consumed close against a reused handle.
- Existing valid keys and persisted records must remain usable across supported
  restart and OS upgrades when current evidence establishes the required protection.
  Richer evidence must not invent the original hardware kind. Incompatible,
  unavailable, corrupt or unproved state remains explicitly refused or unresolved.
- Optional newer capabilities must not be mandatory for a policy that does not
  require them. API level alone does not establish actual hardware protection.
- Verify API 24 and API 31+ where working runtimes are available: startup, original
  enrollment, correct/wrong credentials, current permission enforcement, durable
  business state, close/reopen and process restart. Preserve synthetic-data isolation.
- Emulator boot, stability, ADB, installation and launch are separate observations
  from business acceptance. Emulator results do not qualify physical hardware,
  peripherals or lifecycle guarantees requiring a real device.
- Keep shared policy and workflows in common code and genuine Android API/crypto/
  lifecycle adapters in Android code. Central work remains held.

Relevant original anchors: local identity and protected storage requirements;
Q-SEC-01/02/03, Q-DB-02 and platform lifecycle/recovery gates; applicable OWN,
payment, stock and original-result scenarios. Existing requirements and freezes
remain authoritative except for the explicit API24 compatibility update above.
