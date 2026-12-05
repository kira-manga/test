# iPad startup using the exact existing simulator artifact

**PASS**, bounded startup only. [Run 42695966324](https://github.com/kira-manga/test/actions/runs/42695966324)
installed the existing ARM64 Simulator app on a disposable **iPad Pro 13-inch (M5),
iOS 26.5 Simulator**. It launched `com.ukkera.pos.local`, parsed positive PID
**2662**, waited five seconds and found that exact PID still alive. A screenshot
shows the rendered unconfigured entry screen. This is not a claim that its
buttons, setup, training, Arabic/RTL, rotation or accessibility were exercised.

The harness source was `3e8bec5b391c6f60ea0a95eb410d3f2ab9af1bdc`, auxiliary snapshot
`8717c1a53f527699de17b9f139efa8d0bcaaba4b`. It downloaded exact artifact
`13706096880` from run `42680343828`, checked the original source identity
`038c115e`, and required the app ZIP's exact **25,615,381 bytes** and SHA-256
`512c42221b66fdbe9e005ad5aed0784a576a6add9a7d0abf828dfe30285a9504`.
There was no rebuild or repeat of the 464 native simulator methods.

[Diagnostic artifact 13710065262](https://github.com/kira-manga/test/actions/runs/42695966324/artifacts/13710065262)
retains input/harness/run provenance, launch PID, process census, app log and
screenshot. The downloaded input check, source and process evidence were checked
again locally. [results.json](results.json) binds these files by SHA-256.
The disposable Simulator was shut down and deleted by the script's cleanup trap.

Physical iPad signing/provisioning, native identity/custody, full setup, LAN,
Master/Client roles and owner acceptance remain unverified. The unsigned device
archives remain noninstallable on physical hardware.
