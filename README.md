# my_aiAlice

Independent Alice core library (pre-1.0).

## Build

Java 17, Gradle 8.9, Android SDK 35. Run `gradle --no-daemon testDebugUnitTest assembleRelease`. The AAR is produced under `build/outputs/aar/`; CI uploads it as `alice-core-aar`.

## Tool authorization

`com.zeroproject.alice.ai.security.ToolPermissionPolicy` snapshots registered tool IDs and explicit grants. It denies unknown or ungranted IDs by default. Unit tests cover exact matching, default denial, invalid grants and mutation of caller-owned sets.

This policy is not yet wired into an agent executor. It does not authenticate approvals, persist grants, revoke live sessions or enforce argument-level restrictions. Do not treat it as a complete security boundary. The Android host must obtain user approval and the executor must enforce authorization immediately before side effects. Self-modification requires separate user approval and reviewed updates.

## Release status

The library is not a verified 1.0 release. Stable API, platform separation, model adapters, integration and end-to-end testing remain release gates. No paid service is required by this policy.
