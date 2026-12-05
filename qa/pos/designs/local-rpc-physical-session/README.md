# Exact local RPC physical-session ownership — v1

Status: **FROZEN v1; NOT RUN**. This specification fixes 15 finite cases before
execution for #48/#49/#50 and the F13 scope identified by the public RPC
contracts. It supplies expected behavior, not implementation or qualification
evidence. The source manifest records the frozen cases and fixture digests.

The boundary is one original interactive employee login attached to the SDK-owned
authenticated physical lifetime from the actual callback. An identical peer key,
descriptor, repeated SDK generation or newer login cannot transfer that boundary
to a successor. Each attempt still needs current original identity and native
currentness; sensitive resource access still needs current Master authority.

Retirement makes the local login unavailable, erases its retained credential
copy, revokes its original SDK application session and awaits closure of its
exact original physical lifetime. Local retirement and confirmed native closure
are separate assertions. Open, closing, failed and incomplete closure cannot be
reported as confirmed. Cancellation and repeat retirement cannot change the
target or resurrect the login. Closure supplies neither business rollback nor
proof that an earlier response was not delivered.

## Sources and coverage

- `LOCAL-RPC-PHYSICAL-SESSION.md`, Observable requirements and Evidence boundary.
- `LOCAL-RPC-IDENTITY-v1.md`, Required behavior and Verification boundary.
- `LOCAL-SESSION-RENEWAL-IDENTITY-v1.md`, Existing API contract and Authority and
  verification limits.
- Original ARCH §§5–8; BLUEPRINT §4.2; OPS §2; TECH §8; QUALITY §§2–5, 9–10,
  14–16; acceptance OWN-01/02/03, CASH-06, CFG-05/06, PAY-04, REL-01/03/04/09,
  UX-06/07. Gate mappings appear beside every case.

These are boundary expansions of the cited scenarios and Q-gates. They do not
replace the complete 141-scenario inventory. F13 is the scope label supplied by
the public contracts; no separate F13 acceptance row is invented.

## Execution layers

PHS-01 through PHS-07 and PHS-10 through PHS-14 can first use controlled
principal/currentness/capability fixtures at L1. Such results establish bounded
adapter behavior only. A labeled fixture is not evidence that SDK/native
authentication produced that capability or that its lifetime is current.

PHS-08, PHS-09 and PHS-15 require L2 production Master authentication, policy and
durable operation records, inspected through independent committed reads. A
successful controlled identity check cannot establish these outcomes. Their
physical callback and native close boundaries additionally need L3 execution.

Every relevant physical boundary also requires L3/L5 execution with genuine
official SDK callbacks, authenticated LAN, protected POS native admission and
real production registration. The deeper matrix in `cases.md` identifies the
required evidence. Neither descriptor fixtures nor a protected same-device test
can fill the genuine LAN/native slots.

Use matching suitable official core/LAN/RPC artifacts and record their exact
versions. The later physical-session contract permits suitable official releases;
the earlier identity contract's rc8 reference does not weaken any identity,
scoping, finite-lifetime or retirement expectation when qualifying a later
official release. No maintained POS SDK fork or archived patch is a fixture.
This design does not select or declare a qualified library release.

## Platforms and results

Use synthetic local data, with WAN/central and optional standby disconnected for
ordinary provisioned local execution (N1/N2). Add N3/N4 reconnect/reordering and
N5 cancellation/termination variants where specified. Do not start central
implementation or verification.

The required platforms are Windows, macOS, Android, iPhone and iPad in the
applicable Master/client roles. Before an installed run, its record must name the
actual OS, minimum supported OS, architecture, device, SDK/native provider,
Master/client role and network prerequisites. Those qualification facts are not
specified by an operating-system label; absent facts block that environment's
execution. Physical iPhone and physical iPad runs are distinct. Emulator,
simulator and installed-device work remains in #63; owner acceptance remains in
#61. Neither closes a missing implementation or failed required non-device check.

Map the semantic outcomes in this design to actual public typed results before
execution, without replacing them with localized strings or weakening them.
Record `NOT RUN`, `BLOCKED`, `FAIL` and `PASS` separately. Confirmed native
teardown requires evidence for the exact captured lifetime, not a boolean copied
from local retirement or an empty peer list. A missing native capability,
admission fixture, close acknowledgement or persistence oracle blocks its
genuine integration slot; it does not turn a controlled result into native proof.

All 15 cases start `NOT RUN`. No application tests, builds, runtime execution or
product acceptance are claimed by this freeze. Corrections require a separately
derived v2 with rationale and preservation of v1 and its earlier outcomes.
