# Deprecation List

Strata plans to remove the deprecated APIs below in 1.0.0.
If a replacement already broke compatibility, its entry names the first affected release.
Builds that treat warnings as errors must migrate or explicitly suppress deprecation warnings.
Some JVM methods remain callable by compiled code but are hidden from new Kotlin source.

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

In 0.3.0, `Modifier` changed from a class to an interface.
Code compiled against the old class is binary incompatible.
Recompile against the new API and keep all Strata artifacts on the same version.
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

Kotlin callers only need to recompile.
`Button`, `VirtualList` and the other component extensions keep their packages and parameter lists.
The compiler selects the new facade for each component.

Existing binaries can still call the forwarding methods and default-argument helpers in `ObservedComponentsKt`.
`DeprecationLevel.HIDDEN` hides those methods from new Kotlin and Java source.
In Java, change the facade name and keep the method name and arguments.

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

`TextStyle` became an immutable data class in 0.3.0.
The four presets are companion values, and you can now change the foreground and shadow independently.
For example, `TextStyle.Inactive.copy(shadow = null)` keeps the muted foreground and removes its shadow.

If your code uses `entries`, `values`, `valueOf`, `name`, `ordinal` or an exhaustive enum `when`, define your own set of choices or read the style properties directly.
Recompile against matching Strata versions because code compiled against the enum is binary incompatible.
Remote clients and servers also need matching `Text`, `TextField` and `TextArea` schemas.
Capability checks reject the older schemas.
See the [text guide](docs/guides/text.md#foreground-and-shadow) for the replacement contract and compiled example.

### PlayerHead with an integer size

- **Deprecated in**: 0.1.1
- **Scheduled for removal**: 1.0.0
- **Replacement**: `PlayerHead` with `PlayerHeadScale`

`PlayerHeadScale(1)` draws an eight-by-eight head in logical pixels.
If the old size is divisible by eight, use `PlayerHeadScale(size / 8)`.
For other sizes, choose an integer scale and allow for the change in width.

#### Example Migration

```kotlin
// Before
PlayerHead(source = source, size = 24)

// After
PlayerHead(source = source, scale = PlayerHeadScale(3))
```

See the [component examples](docs/reference/components.md#player-head).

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

Call `open()` on the `UiDefinition` and keep the returned session.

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

The factory runs on Paper's primary thread or in the player's Folia region.
Create mutable UI state in the factory so it survives reevaluation of the definition's content.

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
