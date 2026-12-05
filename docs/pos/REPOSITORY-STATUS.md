# POS repository status

**Updated: 3 December 2026.** GitHub is the live source of truth for open work and completion status: start with [manager overview #2](https://github.com/ukkera/kmp-apps/issues/2), [Daily Progress Log #378](https://github.com/ukkera/kmp-apps/issues/378), and [Weekly Progress Log #379](https://github.com/ukkera/kmp-apps/issues/379).

## Active branches and workflow

- **`main`**: Active integrated release baseline (`226f283c8` prior to this documentation update; see [main commits](https://github.com/ukkera/kmp-apps/commits/main)). Fresh stores use Room 10. All reviewed and qualified POS changes merge into `main` via pull requests.
- **`development`**: Active POS coordination branch, kept fast-forwarded to `main` after every merge ([development commits](https://github.com/ukkera/kmp-apps/commits/development)). Do not use the retired `implement/ukkera-pos-local` branch.
- **Hosted builds, tests, and installers**: Run in the separate auxiliary repository [`kira-manga/test`](https://github.com/kira-manga/test/actions). Keep checkout experiments in isolated worktrees with synthetic stores.
- **`archive/legacy-work`**: Preserves retired pre-consolidation histories (`2550b2b7d`, [published recovery index](https://github.com/ukkera/kmp-apps/blob/archive/legacy-work/docs/pos/archive/LEGACY-WORK.md)).
- **Central hold**: Central services (`#11`, `#44`–`#47`) remain held pending actual local owner testing and separate explicit authorization.

## Active workstreams (live backlog wins)

- **Integrated milestones previously listed as pending**: `#145` (PR [#384](https://github.com/ukkera/kmp-apps/pull/384)) and `#279` (PR [#382](https://github.com/ukkera/kmp-apps/pull/382)) are merged on `main`.
- **Hosted Android API 35 LAN qualification ([#283](https://github.com/ukkera/kmp-apps/issues/283))**: Active on `perf/android-signin-batch-283` with real two-emulator KVM pairing, LAN attachment, employee sign-in, protected warehouse transaction, and cold-restart verification on `kira-manga/test`.
- **Audit remediation & quality closure**: Ongoing PRs against `main` (`#472`–`#480`+) addressing security/durability, business/inventory invariants, desktop IPC/service reliability, UX/accessibility, and platform gaps. Check open `[Audit-` issues and [#2](https://github.com/ukkera/kmp-apps/issues/2) for live status.
- **Bounded history & performance ([#280](https://github.com/ukkera/kmp-apps/issues/280))**, **platform/iOS runtime ([#57](https://github.com/ukkera/kmp-apps/issues/57))**, and **owner/device acceptance ([#61](https://github.com/ukkera/kmp-apps/issues/61) / [#63](https://github.com/ukkera/kmp-apps/issues/63))**: Tracked live on GitHub.

---

## Historical snapshot — 20 November 2026 (`79bc054bd`, superseded by live GitHub backlog)

<details>
<summary>Preserved historical branch/evidence snapshot at 79bc054bd</summary>

- `main` was at `79bc054bd7499edf790ec059ff3884aa8b369052` (Room 10 [PR #369](https://github.com/ukkera/kmp-apps/pull/369), Cashier read [PR #370](https://github.com/ukkera/kmp-apps/pull/370), [Regression](https://github.com/kira-manga/test/actions/runs/46358986954), [Closed-store verification](https://github.com/kira-manga/test/actions/runs/46363023524)), with application tree `4a35be627bd4c9727499abfdeaa1b72a23252a99`.
- Earlier temporary references (`coordinate/pos-lan-20261115`, `verify/e3-002-existing-only-startup`, `implement/e3-005-setup-ack-support`, [PR #77](https://github.com/ukkera/kmp-apps/pull/77), [PR #81](https://github.com/ukkera/kmp-apps/pull/81)) and pre-merge notes for `#145` ([PR #365](https://github.com/ukkera/kmp-apps/pull/365), [399 hosted checks](https://github.com/kira-manga/test/actions/runs/46279132981), [Provisioner control](https://github.com/kira-manga/test/actions/runs/46282921067)), `#279` ([Hosted proof](https://github.com/kira-manga/test/actions/runs/46356040753)), `#283` ([Signed run](https://github.com/kira-manga/test/actions/runs/46353024243)), and `#280` ([Matched reads](https://github.com/kira-manga/test/actions/runs/46359282597), [Startup diagnosis](https://github.com/kira-manga/test/actions/runs/46360771518), [100,096-command run](https://github.com/kira-manga/test/actions/runs/46212768585)) are preserved as historical attribution only.

</details>
