# Shared FOOD input restoration after session replacement

**29 October 2026 — integrated and source-reviewed; bounded regressions passed.**
Owning work: [#50](https://github.com/ukkera/kmp-apps/issues/50) →
[#14](https://github.com/ukkera/kmp-apps/issues/14) →
[#3](https://github.com/ukkera/kmp-apps/issues/3).

Explicit menu and recipient choices retain their exact public read selectors,
not old source rows. After attachment replacement, explicit review rejoins those
original protected pages and reconstructs readonly fields while preserving entered
input and original identities. It does not allocate replacement IDs or restore
confirmation. FOOD_ADD also checks its protected original order/storage revision.
At most eight original menu queries are read; no alternate-page search occurs.

Source review caught an overrestrictive overlapping-page check: recipe insertion
can shift page boundaries. The integrated correction permits identical full fresh
recipe representations across those exact pages and refuses conflicting ones.
Each serving still resolves on its own original page. All existing schema,
revision, unit, body, attachment and navigation refusal gates remain mandatory.
Restoration never starts, retries or acknowledges business work; Master-side
current authorization remains the authority.

**Executed:** the same **63 unchanged UI/navigation/session regression methods
passed**, with zero failures/errors/skips. Android localTesting and Desktop
compilation both executed successfully. Source/test/configuration inputs were
unchanged during this run. [Exact sources, suites and results](EVIDENCE.json).

**Not verified:** dedicated positive FOOD create/add/recipient and multi-page
restoration fixtures, changed/unavailable/conflicting-source and supplemental-read
race cases; genuine Master/SQLite/admitted RPC; complete payment/re-login fixtures;
native lifecycle or installed-device behavior. The regressions do not establish
those new branch outcomes or any complete session/FOOD case.

[Earlier sensitive-session and zero-area results](../session-sensitive-zero-access-20261029/README.md),
including the initial 86 PASS / 1 FAIL and separately corrected v2 specification,
remain preserved at their own source revisions. No Feature is closed or owner-ready
build established by this increment. Manual acceptance remains in #61; central
implementation and verification remain held.
