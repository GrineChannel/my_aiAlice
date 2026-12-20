# my_aiAlice

Independent Alice core library (pre-1.0).

## Build

Java 17, Gradle 8.9, Android SDK 35. Run `gradle --no-daemon testDebugUnitTest assembleRelease`. The AAR is produced under `build/outputs/aar/`; CI uploads it as `alice-core-aar` and publishes unit test reports.

## Host API (experimental, pre-1.0)

`com.zeroproject.alice.ai.AliceCoreApi` provides platform-independent planning and permission-checked tool invocation. `prepare()` returns a task and plan; it **does not execute** the plan or perform inference. Hybrid routing requires the host's network availability, enabled cloud policy, permission to send conversation text, and explicit consent. No external provider is connected by default.

```kotlin
val registry = AliceToolRegistry()
registry.register(AliceToolDescriptor(
    "read", "Read a host-provided resource",
    AliceToolPermission.READ_ONLY, setOf(AliceCapability.GENERAL)
))
// Only after the user grants access:
val api = AliceCoreApi(registry, grantedToolIds = setOf("read"))
val prepared = api.prepare("code review") // local planning only
// The host supplies a real AliceToolHandler before calling api.executeTool().
```

## Tool authorization

`ToolPermissionPolicy` snapshots known and granted tool IDs. `AliceToolExecutor` checks the grant for every call, including read-only calls, before invoking the handler. Side-effectful tools (USER_APPROVAL) additionally require approval for that particular invocation. Unknown tools, ungranted tools, disconnected handlers and duplicate handler registration are rejected. Cancellation is propagated; unexpected exception details are not returned.

**Migration:** the previous one-argument executor constructor still compiles but now denies every invocation; provide a policy with explicit grants to enable approved tools.

Only a trusted host may register handlers, establish grants and pass approval. Never accept approval flags from model output. Grants are immutable for the life of an API instance; revoke access by retiring the instance and constructing a new one. The host must enforce user confirmation for the exact operation and input and perform argument-level validation. This is not a sandbox or complete security boundary; in-flight operations are not automatically revoked. Self-modification requires separate user approval and reviewed updates.

## Release status

The independent AAR builds in CI. The host API is pre-1.0; Android integration, platform separation, model adapters, durable memory, agent execution and end-to-end testing remain release gates. No paid service is required.

## Model inference

`AliceTextModel` is the Android-independent callback port for an actual model adapter; supply it as `localModel` or `cloudModel` when creating `AliceCoreApi`. `generateText(AliceInferenceRequest(prompt))` invokes only the local adapter, if ready. Cloud generation additionally requires explicit CLOUD target, network availability, enabled cloud text policy and consent for the exact prompt. There is no implicit fallback or automatic network transmission. A cloud adapter must also enforce the agreed scope and never treat model output as consent.

The result reports the actual source on success, or a typed error without provider exception details. The first terminal callback wins; the host and adapter still own cancellation, timeout, dispatch thread and model lifecycle. The core itself does not include model weights or a concrete cloud service. The Android app can supply its existing LiteRTLM/Gemma adapter.
