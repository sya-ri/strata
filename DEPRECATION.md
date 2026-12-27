# Deprecation List

This document lists deprecated or replaced public Strata APIs, their replacements, and their removal schedules.
Deprecated APIs are scheduled for removal in 1.0.0; already replaced contracts identify their incompatible release.
Source deprecations warn before removal; builds that treat warnings as errors must migrate or explicitly suppress compatibility uses.
JVM-only binary bridges may be hidden from source as documented below.

| Migrating | Replacements |
| --- | --- |
| Modifier chains and handlers | [Empty chain](#modifierempty), [cycle and selection callbacks](#erased-cycle-and-selection-handlers) |
| Component calls | [Observed JVM facade](#observedcomponentskt-jvm-facade), [text styles](#textstyle-enum), [player heads](#playerhead-with-an-integer-size) |
| UI opening | [Client](#client-ui-entry-points), [Paper and Folia](#paper-ui-entry-points), [Velocity](#velocity-ui-entry-points) |

See the [changelog](CHANGELOG.md) for other changes in each release.

## Modifiers

### Modifier.Empty

- **Deprecated in**: 0.3.0
- **Scheduled for removal**: 1.0.0
- **Replacement**: `Modifier`

The `Modifier` companion object implements the empty modifier chain and starts the same extension functions as any other chain.
Use it both to start a chain and to represent no modifier in a conditional.
`Modifier.Empty` remains an alias for this same object until removal.
For mutable accumulators or `fold`, give the empty starter an explicit `Modifier` type, such as `val initial: Modifier = Modifier`, so type inference does not restrict the accumulator to `Modifier.Companion`.

#### Example Migration

```kotlin
// Before
val sized = Modifier.Empty.size(100, 40)
val optional: Modifier = if (enabled) sized else Modifier.Empty

// After
val sized = Modifier.size(100, 40)
val optional: Modifier = if (enabled) sized else Modifier
```

The interface replaces the previous public class in 0.3.0.
Recompile consumers against the new API and keep all Strata artifacts on the same version; the old compiled class calls are not binary compatible.
See the [modifier guide](docs/guides/modifiers.md) and [Modifier SPI](docs/reference/modifier-spi.md).

### Erased cycle and selection handlers

The two-argument JVM methods `ComponentActionExtensionsKt.onCycle` and `ComponentActionExtensionsKt.onSelectionChange` are deprecated as of 0.4.0.
They remain as hidden binary bridges until their scheduled removal in 1.0.0.
Previously compiled JVM callers still dispatch without a runtime type check.

When rebuilding Java code, pass the component's state before the callback.
Use the same instance that you pass to the component.

```java
// Before
Modifier cycleModifier = ComponentActionExtensionsKt.onCycle(modifier, onChoice);
Modifier listModifier = ComponentActionExtensionsKt.onSelectionChange(modifier, onSelection);

// After
Modifier cycleModifier = ComponentActionExtensionsKt.onCycle(modifier, choices, onChoice);
Modifier listModifier = ComponentActionExtensionsKt.onSelectionChange(modifier, selection, onSelection);
```

Kotlin callers can recompile a type-only handler such as `Modifier.onCycle<Int> { ... }` to enable runtime checks.
For values such as `List<String>`, the type-only overload installs no handler because it cannot verify the element type.
Pass the state for these values and in wrappers that forward a generic type parameter.
For Kotlin/JS, rebuild the libraries containing these handlers before linking your application.
Relinking a 0.3.4 library can apply the new type checks to existing calls, including skipping callbacks for erased element types.

```kotlin
// Before
val handler = Modifier.onCycle<List<String>> { showTags(it) }

// After
val handler = Modifier.onCycle(choices) { showTags(it) }
```

See [typed component actions](docs/guides/modifiers.md#typed-component-actions) for dispatch and fallback behavior.

## Components

### ObservedComponentsKt JVM facade

- **Deprecated in**: 0.3.1
- **Scheduled for removal**: 1.0.0
- **Replacement**: the per-component JVM file facades, such as `ObservedButtonComponentsKt` and `ObservedVirtualListComponentsKt`

Source-backed component declarations now live with their own component.
Kotlin source continues to call `Button`, `VirtualList`, and the other component extensions through the same package and parameter lists; recompiling selects the new facade automatically.

The old `ObservedComponentsKt` owner retains generated JVM-only forwarding methods and their default-argument helpers for already compiled callers.
These bridges are deprecated with `DeprecationLevel.HIDDEN`: they preserve binary linkage and are unavailable to new Kotlin or Java source calls.
Java source that explicitly names the old facade must use the matching per-component facade when recompiling; its signature-derived method name and arguments remain the same.

#### Example Migration

```java
// Before
ObservedComponentsKt.ButtonStatecffa97b99dc2_1(scope, label, 150, true, modifier, key);

// After
ObservedButtonComponentsKt.ButtonStatecffa97b99dc2_1(scope, label, 150, true, modifier, key);
```

At 1.0.0, remove the `JVM_BRIDGES` generator output, its `LegacyObserved*Components.kt` files, and the frozen legacy-descriptor verification.
Recompile all consumers before using that release.

### TextStyle enum

`TextStyle` changes from an enum to an immutable data class with independent foreground and shadow properties in 0.3.0.
The four preset expressions remain available as companion values; for example, `TextStyle.Inactive.copy(shadow = null)` preserves the muted foreground and removes its shadow.
Enum-specific operations such as `entries`, `values`, `valueOf`, `name`, and `ordinal`, and exhaustive enum `when` expressions must be migrated to application-owned choices or direct style properties.
Recompile consumers and keep all Strata artifacts on the same version; enum bytecode is not binary compatible with the value type.
Text, TextField, and TextArea remote schemas have also advanced, and endpoints reject the older schemas during capability validation.
See the [text guide](docs/guides/text.md#foreground-and-shadow) for the replacement contract and compiled example.

### PlayerHead with an integer size

- **Deprecated in**: 0.1.1
- **Scheduled for removal**: 1.0.0
- **Replacement**: `PlayerHead` with `PlayerHeadScale`

The typed scale overload expresses integer skin-texel scaling directly.
For an old size divisible by eight, use `PlayerHeadScale(size / 8)`.
An arbitrary size that is not divisible by eight has no exact equivalent in the typed overload; choose an integer scale when migrating.

#### Example Migration

```kotlin
// Before
PlayerHead(source = source, size = 24)

// After
PlayerHead(source = source, scale = PlayerHeadScale(3))
```

See the [component examples](docs/reference/components.md#playerhead).

## Client UI entry points

### ScreenDefinition

- **Deprecated in**: 0.2.0
- **Scheduled for removal**: 1.0.0
- **Replacement**: `UiDefinition` and its returned `UiSession`

`UiDefinition` uses the common screen and HUD session model.
Retain the session returned by opening the definition for subsequent lifecycle operations.

#### Example Migration

```kotlin
// Before
val definition = ScreenDefinition("Status") { Text("Ready") }
definition.open()

// After
val definition = UiDefinition("Status") { Text("Ready") }
val session = definition.open()
```

### Screens.open

- **Deprecated in**: 0.2.0
- **Scheduled for removal**: 1.0.0
- **Replacement**: `UiDefinition.open()`

Replace the legacy facade and its `ScreenDefinition` argument with an ordinary `UiDefinition` opening call.

#### Example Migration

```kotlin
// Before
Screens.open(ScreenDefinition("Status") { Text("Ready") })

// After
val session = UiDefinition("Status") { Text("Ready") }.open()
```

See [screens and state](docs/guides/screens-and-state.md) for definition and session ownership.

## Paper UI entry points

### PaperScreens.open with a definition

- **Deprecated in**: 0.2.0
- **Scheduled for removal**: 1.0.0
- **Replacement**: `UiDefinition.open(ownerPlugin, player)` from `dev.s7a.strata.paper`

Use the public Paper API to open a common definition and retain its `UiSession`.

#### Example Migration

```kotlin
// Before
PaperScreens.open(ownerPlugin, player, ScreenDefinition("Status") { Text("Ready") })

// After, with dev.s7a.strata.paper.open imported
val session = UiDefinition("Status") { Text("Ready") }.open(ownerPlugin, player)
```

### PaperScreens.open with a definition factory

- **Deprecated in**: 0.2.0
- **Scheduled for removal**: 1.0.0
- **Replacement**: `Strata.open(ownerPlugin, player)` from `dev.s7a.strata.paper`

The factory creates a `UiDefinition` inside the player's execution owner.
Continue to create mutable UI state inside this factory, outside the definition's reevaluated content.

#### Example Migration

```kotlin
// Before
PaperScreens.open(ownerPlugin, player) { ScreenDefinition("Status") { Text("Ready") } }

// After
val session = Strata.open(ownerPlugin, player) { UiDefinition("Status") { Text("Ready") } }
```

See the [Paper guide](docs/guides/paper.md) for ownership and scheduling.

## Velocity UI entry points

### VelocityScreens.open

- **Deprecated in**: 0.2.0
- **Scheduled for removal**: 1.0.0
- **Replacement**: `Strata.open(ownerPlugin, player)` from `dev.s7a.strata.velocity`

Return a common `UiDefinition` from the factory and retain the asynchronous session result.
Create mutable UI state inside the factory and never block the UI thread on the returned future.

#### Example Migration

```kotlin
// Before
val opened = VelocityScreens.open(ownerPlugin, player) { ScreenDefinition("Status") { Text("Ready") } }

// After
val opened = Strata.open(ownerPlugin, player) { UiDefinition("Status") { Text("Ready") } }
```

See the [platform events reference](docs/reference/platform-events.md) for the public platform APIs.
