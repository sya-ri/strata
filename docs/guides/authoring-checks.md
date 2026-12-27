# Strata authoring checks

The optional `strata-detekt-rules` plugin flags code that can reset a scroll position, drop a modifier or give two rows the same key.
The [rule index](#rules-at-a-glance) links each diagnostic to a failing example and its fix.

Strata has published the plugin since 0.2.2 under the `strata` rule set.
The unpublished `strata-internal` profile checks Strata's own source style.

## Installation

Apply Detekt to the application's JVM build and enable Maven Central.
Replace `<strata-version>` with the same Strata release as your application API.
The [generated setup example](../../skills/strata/references/setup.md#detekt-authoring-checks) shows the coordinate for this checkout.

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    detektPlugins("dev.s7a.strata:strata-detekt-rules:<strata-version>")
}
```

Use the Detekt version selected in Strata's [version catalog](../../gradle/libs.versions.toml).
The host supplies Detekt's analysis API, so verify compatibility before loading the plugin with another version.
The plugin does not install a Strata runtime in the application.

Merge these settings into the project's `detekt.yml`.

```yaml
strata:
  StateCreatedDuringComposition:
    active: true
  UnusedComponentModifier:
    active: true
  DiscardedModifier:
    active: true
  MultipleModifierApplications:
    active: true
  ParentDataOnWrongParent:
    active: true
  StateMutationDuringComposition:
    active: true
  SubscriptionDuringComposition:
    active: true
  HostAccessDuringComposition:
    active: true
  InvalidRootCount:
    active: true
  DuplicateSiblingKey:
    active: true
  InvalidComponentArgument:
    active: true
  IncompatibleComponentAction:
    active: true
```

These rules need type analysis with `strata-api` and the application's dependencies on the analysis classpath.
A syntax-only run skips them.
Configure a JVM source-set task such as `detektMain` to run with `check`.

```kotlin
detekt {
    config.setFrom(files("detekt.yml"))
}

tasks.named("check") {
    dependsOn("detektMain")
}
```

Run `./gradlew detektMain` on its own or `./gradlew check` to include the other project checks.
For a different source set or module, select its corresponding type-aware task.
Consult [Detekt's Gradle integration](https://detekt.dev/docs/gettingstarted/gradle) for custom source sets and [custom rule configuration](https://detekt.dev/docs/introduction/extensions) for plugin loading.

## Rules at a glance

| Rule | Problem detected |
| --- | --- |
| [`StateCreatedDuringComposition`](#statecreatedduringcomposition) | Retained state or a source projection is recreated during declaration evaluation. |
| [`UnusedComponentModifier`](#unusedcomponentmodifier) | A component accepts the caller's modifier and never reads it. |
| [`DiscardedModifier`](#discardedmodifier) | An immutable modifier operation returns a chain that is discarded. |
| [`MultipleModifierApplications`](#multiplemodifierapplications) | The caller's modifier is forwarded to several component boundaries on compatible paths. |
| [`ParentDataOnWrongParent`](#parentdataonwrongparent) | Parent data is attached below a layout that does not consume it. |
| [`StateMutationDuringComposition`](#statemutationduringcomposition) | A declaration attempts to write retained state while evaluating the UI. |
| [`SubscriptionDuringComposition`](#subscriptionduringcomposition) | A declaration acquires a manual subscription during reevaluation. |
| [`HostAccessDuringComposition`](#hostaccessduringcomposition) | A declaration opens a UI or invokes a concrete runtime during evaluation. |
| [`InvalidRootCount`](#invalidrootcount) | A definition has zero or multiple roots, or an observed region has multiple roots. |
| [`DuplicateSiblingKey`](#duplicatesiblingkey) | Two direct children of a standard layout have the same constant element key. |
| [`IncompatibleComponentAction`](#incompatiblecomponentaction) | A typed handler cannot receive the choice or row key emitted by its component. |
| [`InvalidComponentArgument`](#invalidcomponentargument) | A resolved constant violates an argument or constructor precondition. |

The examples below omit imports for readability.
Their valid and invalid forms are compiled against the public API and checked with the plugin during publication verification.

## StateCreatedDuringComposition

In `ResettingScroll`, each evaluation creates a `ScrollState`, so a change to the declaration's inputs can send the player back to the top.
The same problem affects editing, selection and navigation state, `mutableStateOf` and source `map` projections created during evaluation.

<!-- checked-example: invalid -->

```kotlin
fun UiScope.ResettingScroll() {
    ScrollArea(ScrollState()) { Text("Content") }
}
```

The screen owner can create the state once and pass it to `RetainedScroll`.

<!-- checked-example: valid -->

```kotlin
fun UiScope.RetainedScroll(scroll: ScrollState) {
    ScrollArea(scroll) { Text("Content") }
}
```

The rule recognizes standard state constructors and factories through resolved symbols, including aliases.
It follows selected immediate standard-library callbacks, such as collection `forEach`, `map`, and scope functions.
Owner field initializers and deferred events are allowed.
It does not infer arbitrary helper execution or lazy sequence callbacks, and it does not prove that the owner retains a state for the correct lifetime.

## UnusedComponentModifier

`IgnoringPanel` drops every size, placement, decoration, input or semantics modifier passed by the caller.
The `Column` never reads `modifier`.

<!-- checked-example: invalid -->

```kotlin
fun UiScope.IgnoringPanel(modifier: Modifier = Modifier) {
    Column { Text("Title") }
}
```

Passing `modifier` to the outer `Column` applies the caller's choices to the whole panel.

<!-- checked-example: valid -->

```kotlin
fun UiScope.ForwardingPanel(modifier: Modifier = Modifier) {
    Column(modifier = modifier) { Text("Title") }
}
```

The rule checks resolved `Modifier` parameters in Strata declaration functions and reports parameters that are never read.
Aliases and shadowed names are resolved.
A read satisfies this check even if the modifier only reaches an inner label, so review its placement separately.

## DiscardedModifier

`modifier.padding(8)` returns a new chain.
`UnpaddedPanel` discards it and passes the original `modifier` to the column.

<!-- checked-example: invalid -->

```kotlin
fun UiScope.UnpaddedPanel(modifier: Modifier = Modifier) {
    modifier.padding(8)
    Column(modifier = modifier) { Text("Title") }
}
```

Here the column gets the chain returned by the selected branch.

<!-- checked-example: valid -->

```kotlin
fun UiScope.ConditionalPanel(enabled: Boolean, modifier: Modifier = Modifier) {
    val applied = if (enabled) {
        modifier.padding(4)
    } else {
        modifier.padding(8)
    }
    Column(modifier = applied) { Text("Title") }
}
```

Kotlin's expression analysis tells the rule which `Modifier` results go unused.
Returned factory values, assigned or passed chains, used `if` / `when` / `try` branch results, and intermediate results used by another operation are allowed.
Unused branches, nonterminal operations in a used block, `finally` results, and Unit callbacks are still checked, including branches without braces.
Unrelated application methods with the same name are not treated as Modifier operations.

## MultipleModifierApplications

`RepeatedPanel` passes the same modifier to the column and its label.
That can apply padding twice or duplicate input handlers, semantics or parent data.

<!-- checked-example: invalid -->

```kotlin
fun UiScope.RepeatedPanel(modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text("Title", modifier = modifier)
    }
}
```

Give the label its own padding and leave the caller's modifier on the column.

<!-- checked-example: valid -->

```kotlin
fun UiScope.SingleBoundaryPanel(modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text("Title", modifier = Modifier.padding(2))
    }
}
```

The rule follows the parameter and immutable local aliases into Unit-returning `UiScope` declaration calls.
Applications in mutually exclusive `if` or `when` branches are allowed, as are applications belonging to separate `UiDefinition` trees.
It does not prove helper emission, mutable-alias flow, loop iteration counts, or that a single application is on the outer root.

## ParentDataOnWrongParent

`Row` and `Column` read weights from their direct children.
Capturing the outer `Row` scope makes this code compile, but the weighted `Text` belongs to a `Stack` that ignores the weight.

<!-- checked-example: invalid -->

```kotlin
fun UiScope.MisplacedWeight() {
    Row {
        val row = this
        Stack {
            Text("Content", modifier = row.run { Modifier.weight(1f) })
        }
    }
}
```

The `Row` can read the weight on its direct child, `Stack`.

<!-- checked-example: valid -->

```kotlin
fun UiScope.DirectChildWeight() {
    Row {
        Stack(modifier = Modifier.weight(1f)) {
            Text("Content")
        }
    }
}
```

The rule checks weight, scoped alignment, and tiled-image placement in directly passed modifiers under known built-in parents.
Row and Column both consume weight, while their alignment contracts differ.
The same rule applies when `Observe` is a direct child of `Row`.
Put the weight on `Observe` itself.
The rule does not infer retained modifier aliases, custom forwarding, or explicitly selected outer receivers.

## StateMutationDuringComposition

Writing `state.value = 0` during declaration attempts to reset the counter every time the UI updates.
Strata rejects this write during evaluation to prevent updates from overwriting user input or depending on evaluation order.

<!-- checked-example: invalid -->

```kotlin
fun UiScope.ResettingCounter(state: MutableState<Int>) {
    state.value = 0
    Text("Counter")
}
```

Move the reset to a press handler or have the owner perform it outside evaluation.

<!-- checked-example: valid -->

```kotlin
fun UiScope.CounterAction(state: MutableState<Int>) {
    Text("Reset", modifier = Modifier.onPress { state.value = 0 })
}
```

The rule recognizes direct and compound assignments, increments and decrements of known public mutable state properties, and standard selection or navigation mutation calls.
Queries and deferred events are allowed.
Immediate `run` or collection `forEach` does not move a write out of evaluation.
The rule does not trace application-specific publishers or indirect helper writes.

## SubscriptionDuringComposition

Each evaluation of `SubscribingLabel` can register another listener.
The function discards the handle, so it has no way to close the earlier subscriptions.

<!-- checked-example: invalid -->

```kotlin
fun UiScope.SubscribingLabel(source: StateSource<String>) {
    source.subscribe { }
    Text("Label")
}
```

Passing the source to `Text` lets the component manage the subscription.

<!-- checked-example: valid -->

```kotlin
fun UiScope.ManagedLabel(source: StateSource<String>) {
    Text(source)
}
```

The rule recognizes `StateSource.subscribe`, including calls through implementing receivers, and standard state observation methods during evaluation.
Managed component bindings and `Observe` are allowed.
For manual observation, acquire the handle outside composition and close it on replacement or disposal.
Cleanup still needs review, and internal observation APIs still require an explicit integration opt-in.

## HostAccessDuringComposition

`OpeningLabel` calls `next.open()` as soon as the label is declared.
A later evaluation can attempt to open the same one-shot definition again.

<!-- checked-example: invalid -->

```kotlin
fun UiScope.OpeningLabel(next: UiDefinition) {
    next.open()
    Text("Next")
}
```

Moving the call into `onPress` waits for the player to choose **Next**.

<!-- checked-example: valid -->

```kotlin
fun UiScope.NavigationLabel(next: UiDefinition) {
    Text("Next", modifier = Modifier.onPress { next.open() })
}
```

The rule reports resolved `UiDefinition.open` calls and calls or constructors declared in Strata's concrete runtime namespace during evaluation.
Definition construction, deferred events, and composition through the public Element/Node SPI are allowed.
Calls through application services still need review.

## InvalidRootCount

`UiDefinition` needs exactly one root and `Observe` accepts zero or one.
Here both `Text` calls create roots.

<!-- checked-example: invalid -->

```kotlin
fun siblingRoots() = UiDefinition {
    Text("One")
    Text("Two")
}
```

A `Column` can hold both labels as children under one root.

<!-- checked-example: valid -->

```kotlin
fun groupedRoot() = UiDefinition {
    Column {
        Text("One")
        Text("Two")
    }
}
```

The rule reports empty definitions and excessive roots only when the block consists entirely of known standard component calls.
Count the roots yourself when a block contains unknown helpers, declarations or control flow.

## DuplicateSiblingKey

A key identifies a single child among its direct siblings, even when the components have different types.

<!-- checked-example: invalid -->

```kotlin
fun UiScope.duplicateChildKeys() {
    Row {
        Text("Current", key = ElementKey("value"))
        Button("Change", key = ElementKey("value"))
    }
}
```

Assign each child its own stable key.
A different parent can reuse the same keys.

<!-- checked-example: valid -->

```kotlin
fun UiScope.distinctChildKeys() {
    Row {
        Text("Current", key = ElementKey("value"))
        Button("Change", key = ElementKey("change"))
    }
}
```

The check compares constant `ElementKey` values in direct, unconditional calls under Row, Column, Stack, Grid and FlowRow.
It leaves conditional content, custom helpers and dynamic values to the runtime's sibling validation.

## IncompatibleComponentAction

`CycleButton` emits an option value and `SelectionList` emits the stable key of a row.
The type parameter on a standalone handler can differ from the state type.

<!-- checked-example: invalid -->

```kotlin
fun UiScope.wrongChoice(state: CycleButtonState<Int>) {
    CycleButton(state, modifier = Modifier.onCycle<String> { println(it.length) })
}
```

Bind the handler to the state to infer the option type and preserve it through generic helpers.

<!-- checked-example: valid -->

```kotlin
fun UiScope.typedChoice(state: CycleButtonState<Int>) {
    CycleButton(state, modifier = Modifier.onCycle(state) { println(it) })
}
```

The rule checks direct chains, appended modifiers and immutable local aliases.
It reports a mismatch only when every handler in the chain is known to reject the value.
An unresolved branch, a custom wrapper or a matching `onAction` can supply another handler.
For a parameterized type such as `List<String>`, use the state overload because runtime checks cannot verify its erased argument.
See [typed component actions](modifiers.md#typed-component-actions) for dispatch and upgrade behavior.

## InvalidComponentArgument

`width = 0` is invalid even if the parent has plenty of space for the button.

<!-- checked-example: invalid -->

```kotlin
fun UiScope.zeroWidthButton() {
    Button("Apply", width = 0)
}
```

The button needs a positive preferred width, such as 24.
The parent can still allocate a narrower or empty viewport.

<!-- checked-example: valid -->

```kotlin
fun UiScope.compactButton() {
    Button("Apply", width = 24)
}
```

This check covers constant dimensions, ranges, layout spacing, scroll and zoom parameters, slot indices, delays, list geometry and simple literal cycle options.
For example, `SliderState(0.0, 1.0..1.0)` has no travel and `PanZoomState(minimumZoom = 2.0)` excludes the default initial zoom.
The rule uses zoom defaults only for omitted arguments and checks slider endpoints only for the standard Kotlin range operator.
It also checks known resource names and paths, blank translation keys and initial editor text, including UTF-16 limits after line break normalization.
For input supplied later, use `ResourceId.createOrNull` or the editor's `trySetValue` to handle a rejected value explicitly.

If a control width, row height, spacing or tooltip delay becomes invalid at runtime, the screen keeps its last accepted declaration and actions.
An initial rejected declaration has no interactive content.
A subsequent valid update can replace it.
The [session contract](../development/ui-sessions.md) explains how observed regions and list rows handle rejected declarations.

A single-line label that clips to its allocation is valid.
The rule never infers glyph widths from character counts or treats shared editor and list states as ownership errors.

## Scope of the checks

The plugin resolves calls against the analysis classpath, so aliases work and unrelated methods with the same spelling are ignored.
Before suppressing a finding, check which call Detekt resolved and whether it runs during declaration or in a later callback.
Keep any suppression local to the reviewed exception.

Decisions about component reuse, application responsibilities and whether a custom primitive is necessary still need human review.
Compare the actual tree with the [Strata skill](../../skills/strata/SKILL.md) and verify state, input, semantics, scrolling and drawing behavior.

Contributors can run `:detekt-rules:check` for rule tests and the bounded performance fixture, and `:verifyPublishedAuthoringChecks` to verify the Maven-published plugin against every example above.
The performance fixture times a warm, already-compiled rule pass through the shared testkit, excluding compiler startup and file I/O.
It has no absolute timing threshold and provides no repeated regression comparison.
