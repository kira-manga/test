# Post-Begin native read boundary — 10 November 2026

[Predecessor42854976285](https://github.com/kira-manga/test/actions/runs/42854976285)
used the verified app/executor pair at `9bf03ee1`, recorded opening stock and
collection Begin and matched the frozen C0 economic observation. It ended with
signal9 before an original Start request was observed. No static exception,
exclusion cause, terminal method result or final cleanup was observed. The exact
[failed result remains retained](../android-stock-domain-revision-20261110/native-results.json).
Signal9 alone establishes neither timeout nor rollback.

The existing executor now logs fixed entry/return locations around its post-Begin
collection and normalized-stock reads, subsequent stock assertions, current-session
observation, original-input retention and real Start. It logs no private data,
request, identity, source row, native resource or caller authority. The calls sit
outside the actual native operations and do not change or renew their original
shared 30,000-ms work budget. The helper catches diagnostic failures and cannot
replace the actual result. No original input, fixture, assertion, expected result,
pass gate, native owner or production source is changed.

This is a bounded observation change to locate the next stalled/refused path;
it is not a production repair. Clean signed production packaging/fatal lint and
matching executor compilation are required before at most one changed-executor
API35 x86_64 AOT successor with a fresh disposable fixture. No unchanged retry,
passed lifecycle rerun, original resolution, independent review or workflow/
platform/Epic/owner acceptance is claimed. The exact native outcome follows.

## Signed pair and once-dispatched diagnostic

Clean `24ba898b45ed2af4eb87075595c9d13e4ca7c649` passed production signed packaging/
fatal lint (**372 tasks, 24 executed, two from cache**) and changed executor
compilation/signing (**263 tasks, 27 executed, two from cache**).
[Build scope and archive-content comparison](package-check-results.json),
[application metadata](package-metadata.json), [executor metadata](executor-metadata.json)
and [exact pair](apk-pair.json) bind the source, signer, hashes and sizes.
The production APK has identical archive entry names and uncompressed contents to
the predecessor except its ECDSA signature block; both signatures independently
verified with the same retained certificate. No production change is inferred.

Auxiliary `5839de052a0a8b1ea6d423ebf000cb244900320f` commits the exact source
and pair together. Both APK bytes were verified directly from that Git tree
before one API35 x86_64 AOT [diagnostic42858423756](https://github.com/kira-manga/test/actions/runs/42858423756)
completed **failed**: one method started, zero completed or passed. The post-Begin
collection read returned after approximately 10.436 seconds; the next normalized
stock read entered and the native owner reported `WATCHED_ROOM_GUARD_REFUSED`
with `elapsedMillis == deadlineMillis == 268892`, then signal9. No Start or final
cleanup was observed. [Exact result and retained observation hashes](native-results.json).
This identifies the failing read and its original deadline; earlier unknown
originals remain unresolved. No unchanged retry is planned.
All actual native operations and frozen assertions remain unchanged; the original
shared 30,000-ms native work budget remains unsplit, unrenewed and unextended.
