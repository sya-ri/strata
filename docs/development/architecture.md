# Architecture

Applications declare a UI through the public API, the core retains its nodes between frames, and a platform adapter presents the result.
For changes that span modules, follow the [declaration](#declaration-and-retained-behavior), identify [who owns each resource](#resources-and-ownership) and choose the [tests](#verification-boundaries) that exercise each layer.
The application guide shows [how screens update](../explanation/how-screens-update.md).

The API and retained core share code across the JVM, JavaScript and browser Wasm.
Platform adapters handle differences in synchronization, identity and coroutine context while exposing the same behavior.
The headless and Minecraft adapters run on the JVM.

Prefer the Kotlin standard library in shared code and add a platform adapter only when the library cannot meet the contract.

- `toList()` and `toMap()` take shallow, read-only snapshots of caller-owned collections.
  Later membership changes do not affect the snapshot, but it still references the original elements.
  Each element defines its own immutability guarantees.
  Mutation through a cast or Java collection method is unsupported and may succeed without throwing.
- Use standard atomics for cross-thread ownership and keep experimental opt-ins local to the implementation.
  Synchronous evaluation always restores the caller's value on exit.
  The JVM isolates owners with a private thread local.
  Both browser targets store only the value currently executing in their agent.
  [UI sessions](ui-sessions.md#coroutine-generations) describes how sessions propagate coroutine generations.
- Check coordinates, extents and allocation sizes before accepting external values or narrowing their types.
  Ordinary arithmetic is safe once the input bounds guarantee representable results.

## Module boundaries

| Module | Responsibility | Dependency boundary |
| --- | --- | --- |
| `api` | UI definitions, Screen/HUD controls, components and state, resource identifiers, modifiers, and the public Element/Node SPI. | Platform-neutral; sufficient for application compilation. |
| `runtime:core` | Reconciliation, retained phases, input, semantics, and internal session orchestration. | Depends on `api`; contains no Minecraft integration. |
| `runtime:remote` | Typed binary protocol, validated declaration differences, capability registries, and authoritative/client sessions. | JVM adapter depending on API and core; no Minecraft or Paper classes. |
| `paper-api` | Public Paper/Folia opening API and lifecycle events. | Depends on `api` and compile-only Paper API; contains no transport engine. |
| `velocity-api` | Public asynchronous Velocity API and lifecycle events. | Depends on `api` and compile-only Velocity API; contains no transport engine. |
| `runtime:paper` | Plugin messaging, authenticated player ownership, plugin lifecycle, and Paper primary-thread or Folia entity-region scheduling. | Depends on remote and its platform API; bundles common runtime and Kotlin dependencies while keeping Paper API compile-only. |
| `runtime:velocity` | Authenticated proxy/backend routing, bounded UI requests, and a dedicated UI owner thread. | Depends on remote and its platform API; bundles common runtime and Kotlin while keeping Velocity API compile-only. |
| `runtime:headless` | Portable command rasterization, immutable frames, and deterministic PNG output. | Uses core contracts without a desktop graphics dependency. |
| `runtime:web` | Retained native DOM text and editors, portable image presentation, scrolling and browser input, including deterministic initial HTML adoption. | Kotlin/JS and Kotlin/Wasm browser adapter using shared API/core and caller-prepared resource snapshots. Native inventory bindings stay inert and unsupported platform drawing is omitted. |
| `runtime:minecraft` | Profile-backed component implementation, resources, bindings, and screen hosts. | Depends on public contracts and core without mapped game types. |
| `runtime:minecraft-fonts-lwjgl` | Optional CPU font decoding, rasterization, and text ordering. | Uses common font contracts and target-matched native libraries. |
| `runtime:minecraft-fabric-<version>` | Native screen, resource, input, presentation, and authenticated Fabric server adapters for one exact target. | Owns mapped Minecraft and Fabric dependencies. |
| `performance-testkit` | Shared workloads, collection and evidence validation for tests. | [Measurement code](render-monitoring.md) stays outside production runtimes. |
| `integration:*` | External API, loaded-client, and documentation verification. | Not published. |
| `detekt-rules` | Optional type-aware application authoring checks for components, modifiers, state, and UI roots. | Published build-tool plugin; Detekt API is compile-only, and Strata API/runtime modules are test dependencies only. |
| `examples:web` | Interactive browser demos and deterministic initial-document factories. | Uses public API and web runtime contracts; not published. |
| `examples:paper` | Installable external example plugin and compiled server-owned screen factory. | Compiles against public Paper/Strata APIs and depends on the installed Strata plugin; not published. |
| `examples:velocity` | Installable proxy example and compiled owner-thread screen factory. | Uses public Velocity/Strata APIs and the installed Strata plugin; not published. |

Keep this module graph acyclic and include a module only when it contains working, tested behavior.
Reusable UI declarations compile against `api`.
Host entry points can require additional dependencies, including the versioned Fabric runtime for [server openings](../guides/fabric-server.md#installation) and [world displays](../guides/world-displays.md).
Platform integration belongs at runtime and integration boundaries, and the public SPI never dispatches on a concrete component class.

Each versioned Fabric artifact owns its metadata, dependencies, native ABI, distribution, publication, and verification.
Compatible complete source roots live below `runtime/shared` and `integration/shared` without becoming Gradle projects or published artifacts.
The [shared-source ownership contract](minecraft-versions.md#shared-source-ownership) defines their responsibility and API-based naming.
The typed Minecraft target matrix records build ownership; runtime behavior uses compiled capabilities rather than reading version strings from that matrix.
The [compatibility reference](../reference/compatibility.md) lists consumer choices, while [adapter development](../development/minecraft-versions.md) records native source boundaries.

## Declaration and retained behavior

Applications build immutable descriptions and retain caller-owned state.
A one-shot `UiDefinition` transfers its callback to a host that installs the profile and evaluates exactly one root inside its execution owner.
The common host exposes lifecycle, frames, and typed input through an opt-in runtime bridge; it does not expose internal session state, coroutine facilities, or mapped Minecraft objects to application source.

The engine reconciles descriptions into retained nodes that implement the capabilities each component needs.
Measurement, layout, paint, and semantics have independent invalidation contracts, and input uses the committed tree and current retained geometry.
For a runtime component that needs a visible focus cue without becoming an input target, `RuntimeFocusPaintNode` receives the same committed logical focus used by semantics.
Core repaints those components on owner or acceptance changes and on loss of placement.
The Minecraft button can therefore use the pack's highlighted sprite for a modifier's focus while leaving activation and traversal eligibility with the modifier.
This affects only local paint, leaves measurement unchanged and keeps the retained owner private.
Modifiers act as ancestors in the pipeline while preserving the component's logical identity and subtree.
Parent data is exposed only through the layout scope that consumes it.

Descriptions may opt into [typed declaration projection](../reference/declaration-projection.md) without changing local rendering or requiring local extension registration.
Retained resource nodes can project their committed state after the shared cutoff, and the core can reconcile dynamic declarations without running presentation phases.
Transport adapters own codec and authentication policy; the core owns retained identity, action execution boundaries, and session cleanup.

For public extension points, see the [Element SPI](../reference/element-spi.md) and [Modifier SPI](../reference/modifier-spi.md).
[UI sessions](../development/ui-sessions.md) explains lifecycle, state cutoff, coroutine generations and failures.
[Rendering](rendering.md) covers how backends interpret commands, and [performance](../development/performance.md) lists the requirements for adding and retaining a cache.

## Component extension policy

Before adding a built-in, check that it has one UI responsibility, serves at least two independent uses and can work without a particular screen or application model.
Review whether existing primitives already suffice and whether the proposal solves too narrow a problem.
For example, a Minecraft player-head renderer can serve player lists, profiles, teams and ownership displays.
An entire social-entry row or advancement graph belongs in the application.

Applications and Mods can freely define purpose-specific components such as an energy gauge or social entry.
Start with an ordinary `UiScope` composition function.
If the component needs retained behavior that composition cannot provide, implement an immutable `Element`, a stable singleton `ElementType` and a `Node` with the required capabilities.
`UiScope.element` inserts that description without registration, and the retained core never dispatches on the concrete component class.
External component implementations receive the same reconciliation, key, modifier, cache, input, semantics, lifecycle, and failure contracts as Strata's built-ins.
The complete external implementation contract is documented in [Element SPI](../reference/element-spi.md).

The application handles domain state, loading and workflows in either case.

## Resources and ownership

Public resource identifiers and immutable pixels may cross common application boundaries; only a versioned client resolves mapped native resources.
Profiles retain detached immutable data, while mutable caches, native faces, subscriptions, and presentation textures have explicit host, attachment, or device owners.
Transient screen detachment preserves the common retained tree but suspends attachment-bound observations and releases platform presentation resources as their contracts require.
Terminal cleanup releases every owned resource and preserves the primary failure when cleanup also throws.

See [font resources](../guides/fonts.md), [Canvas](../guides/canvas.md) and [tiled images](../guides/tiled-images.md) for the public resource contracts.

## Verification boundaries

Use ordinary JVM tests wherever behavior does not require a loaded game.
`integration:api` compiles applications against the API alone and exercises external primitives through the public contracts.
Loaded-client tests prove native resources, rendering, input, server-authoritative bindings, packaging, and lifecycle at the exact target boundary.
Independent font comparison is required where sharing a portable renderer would otherwise hide a native mismatch.

[Build and verification](../development/build.md), [font verification](font-verification.md), and [documentation maintenance](documentation.md) define the corresponding commands and evidence ownership.
Build caches contain reusable intermediates; acceptance evidence is recreated for the revision being reviewed.
