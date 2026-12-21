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

The independent AAR builds in CI. The host API is pre-1.0; Platform separation, model-backed planning, durable memory, Android agent integration and end-to-end testing remain release gates. No paid service is required.

## Model inference

`AliceTextModel` is the Android-independent callback port for an actual model adapter; supply it as `localModel` or `cloudModel` when creating `AliceCoreApi`. `generateText(AliceInferenceRequest(prompt))` invokes only the local adapter, if ready. Cloud generation additionally requires explicit CLOUD target, network availability, enabled cloud text policy and consent for the exact prompt. There is no implicit fallback or automatic network transmission. A cloud adapter must also enforce the agreed scope and never treat model output as consent.

The result reports the actual source on success, or a typed error without provider exception details. The first terminal callback wins; the host and adapter still own cancellation, timeout, dispatch thread and model lifecycle. The core itself does not include model weights or a concrete cloud service. The Android app can supply its existing LiteRTLM/Gemma adapter.

## Verified tool runs

`api.createToolRun(listOf(AliceAgentAction("read", "resource-id")))` creates a one-shot, ordered run of up to 32 explicitly selected calls. Call `run(verify = ..., approve = ..., isCancelled = ...)` on a worker thread. The host supplies a real verifier suited to the handler (for example comparing read-back data with an expected value). A successful tool return alone cannot finish a step.

- Each action requires a tool grant; side effects additionally call the trusted approval callback for the exact ID and input. Approval defaults to false. Unknown, ungranted and disconnected tools never prompt.
- Failure, rejection, failed verification or cancellation stops further actions. Previously executed effects are not rolled back; inspect the actual resource before any new run. One run cannot be started a second time.
- The result contains ordered receipts, verified output and a terminal status. Receipts stay in memory and may contain private data. Do not log them by default.
- Tool output cannot provide additional actions or approval. The run is a building block for a future model-backed planner, not a persistent scheduler. The host owns the handler's timeout, cancellation inside an operation and user interface.

CI tests ordering, authorization, verification failures, cancellation, input snapshotting and duplicate-run protection.

## Model-generated action proposals

`AliceCoreApi.suggestActions(goal, allowedToolIds, callback)` invokes only the local text model. The host selects declared tool IDs and supplies argument descriptions. A strict bounded response format (up to 8 ordered actions) rejects undescribed tools, malformed responses, control characters and oversized input. `NO_PLAN` reports an unsupported goal. A successful proposal does not grant any permission, execute tools or approve effects. The host must validate each tool's arguments, show the proposal where review is needed, and bind actual execution to the existing permission checks and verification.
