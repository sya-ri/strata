# Architecture

Strata separates application declarations from retained UI behavior and platform presentation.
This document defines module responsibilities and extension boundaries for contributors.
For the application perspective, start with [how screens update](../explanation/how-screens-update.md).
For a change that crosses modules, trace the [declaration](#declaration-and-retained-behavior), [resource ownership](#resources-and-ownership) and [verification boundary](#verification-boundaries).

The API and retained core share their implementation between JVM and JavaScript; platform-specific synchronization, identity, and coroutine-context adapters preserve the same observable contracts.
Headless and Minecraft integration remain JVM adapters.
Prefer Kotlin standard-library facilities in shared code: `toList()` and `toMap()` copy caller-owned collections into read-only snapshots, and standard atomics preserve cross-thread ownership with implementation-local experimental opt-ins.
Collection snapshots are shallow: they detach collection membership from the input but retain the element references.
Consumers must respect the read-only collection types; mutation through casts or Java collection methods is unsupported and is not required to throw.
Element immutability is defined by each element contract.
Keep custom platform adapters only where the standard library cannot supply the required contract.
Synchronous evaluation contexts restore the caller's value on every exit and isolate JVM owners with a private thread local; JavaScript stores only the value currently executing in its agent.
Coroutine generation propagation belongs to the session implementation described in [UI sessions](ui-sessions.md#coroutine-generations).
Use ordinary arithmetic when validated input bounds guarantee representable results; check coordinate, extent, and allocation boundaries before narrowing or accepting external values.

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
| `runtime:web` | Retained native DOM text and editors, portable image presentation, scrolling and browser input, including deterministic initial HTML adoption. | JavaScript browser adapter using shared API/core and caller-prepared resource snapshots. Native inventory bindings stay inert and unsupported platform drawing is omitted. |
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

The engine reconciles descriptions into retained capability-bearing nodes.
Measurement, layout, paint, and semantics have independent invalidation contracts, and input uses the committed tree and current retained geometry.
For a runtime component that needs a visible focus cue without becoming an input target, `RuntimeFocusPaintNode` receives the same committed logical focus used by semantics.
Core repaints those components on owner or acceptance changes and on loss of placement.
The Minecraft button can therefore use the pack's highlighted sprite for a modifier's focus while leaving activation and traversal eligibility with the modifier.
The capability applies to the component's local paint pass. It does not change measurement or expose the retained owner to a painter.
Modifiers are active nodes in an effective pipeline ancestry; they preserve the component's logical identity and subtree.
Parent data is exposed only through the layout scope that consumes it.

Descriptions may opt into [typed declaration projection](../reference/declaration-projection.md) without changing local rendering or requiring local extension registration.
Retained resource nodes can project their committed state after the shared cutoff, and the core can reconcile dynamic declarations without running presentation phases.
Transport adapters own codec and authentication policy; the core owns retained identity, action execution boundaries, and session cleanup.

The [Element SPI](../reference/element-spi.md) and [Modifier SPI](../reference/modifier-spi.md) own those public contracts.
[UI sessions](../development/ui-sessions.md) owns shared lifecycle, state cutoff, coroutine generations, and failure handling.
[Rendering](rendering.md) owns command interpretation and platform presentation; [performance](../development/performance.md) owns cache admission and retention.

## Component extension policy

Strata standardizes only focused primitives that serve at least two natural independent uses and do not encode one screen or application-domain model.
Every proposal for a standard built-in is reviewed for excessive specialization and for whether an ordinary composition of existing primitives is sufficient.
Minecraft-specific primitives remain eligible when their responsibility is broadly reusable across Minecraft UI; a player-head renderer can serve social lists, player lists, profiles, teams, and ownership displays, while a social-entry row or an advancement graph remains application composition.

This standard-library gate does not constrain downstream code.
An application or Mod may define a purpose-specific component such as an energy gauge or social entry as an ordinary `UiScope` composition function, or implement new retained behavior with a custom immutable `Element`, stable singleton `ElementType`, and capability-bearing `Node`.
`UiScope.element` inserts that description without registration, and the retained core never dispatches on the concrete component class.
External component implementations receive the same reconciliation, key, modifier, cache, input, semantics, lifecycle, and failure contracts as Strata's built-ins.
The complete external implementation contract is documented in [Element SPI](../reference/element-spi.md).

Keep domain state, loading, and workflows in the consuming application.
Use a retained primitive only when existing composition cannot supply the required UI responsibility.

## Resources and ownership

Public resource identifiers and immutable pixels may cross common application boundaries; only a versioned client resolves mapped native resources.
Profiles retain detached immutable data, while mutable caches, native faces, subscriptions, and presentation textures have explicit host, attachment, or device owners.
Transient screen detachment preserves the common retained tree but suspends attachment-bound observations and releases platform presentation resources as their contracts require.
Terminal cleanup releases every owned resource and preserves the primary failure when cleanup also throws.

[Font resources](../guides/fonts.md), [Canvas](../guides/canvas.md), and [tiled images](../guides/tiled-images.md) describe the public integration contracts.
Their internal cache and native presentation rules belong in the shared development documents rather than in this overview.

## Verification boundaries

Use ordinary JVM tests wherever behavior does not require a loaded game.
`integration:api` mechanically checks API-only application compilation and exercises external primitives through the public contracts.
Loaded-client tests prove native resources, rendering, input, server-authoritative bindings, packaging, and lifecycle at the exact target boundary.
Independent font comparison is required where sharing a portable renderer would otherwise hide a native mismatch.

[Build and verification](../development/build.md), [font verification](font-verification.md), and [documentation maintenance](documentation.md) define the corresponding commands and evidence ownership.
Build caches contain reusable intermediates; acceptance evidence is recreated for the revision being reviewed.
