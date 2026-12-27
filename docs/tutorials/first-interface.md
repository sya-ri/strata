# Follow a button press through a Strata UI

Why is **Decrease** disabled at zero?
You can follow the button press from the Kotlin source to the counter in any browser with JavaScript enabled.
The demos run without Minecraft, a server or a local build.

## 1. Find the starting value

Open the [counter](https://gh.s7a.dev/strata/demos/counter/) alongside [CounterDemo.kt](../../examples/web/src/jsMain/kotlin/dev/s7a/strata/examples/web/CounterDemo.kt).
The label reads **Count: 0** and **Decrease** is disabled.

Near the top of `counterDemo()`, `mutableStateOf(0)` creates the count once, before the function returns a `UiDefinition`.
Inside the definition, a `Column` puts the count above a `Row` of three buttons.
**Decrease** becomes available only when `0 < count.value`.

## 2. Connect an action to a label

Select **Increase** twice.
The label now reads **Count: 2** and **Decrease** is available.
Select **Decrease** once to get **Count: 1**.

In `CounterDemo.kt`, the **Increase** action adds one to `count.value`.
The next time Strata evaluates the content, the first `Text` reads that new value.
The action never has to replace the label or reopen the screen.

## 3. Predict the limit

Find the condition `count.value < 10` on **Increase**.
Which buttons should still work at ten?

Continue pressing **Increase** until the label reaches **Count: 10**.
**Increase** is disabled, while **Decrease** and **Reset** remain available.
In [DemoActions.kt](../../examples/web/src/jsMain/kotlin/dev/s7a/strata/examples/web/DemoActions.kt), the helper passes the same `enabled` value to the button and its `onActivate` modifier.
Select **Reset** and check that you're back at zero with **Decrease** disabled.

## 4. Read two views of the same value

Open the [progress demo](https://gh.s7a.dev/strata/demos/progress/) and select **Increase** three times.
The label reads **Progress: 30%** and the bar fills to three tenths.
In [ProgressDemo.kt](../../examples/web/src/jsMain/kotlin/dev/s7a/strata/examples/web/ProgressDemo.kt), the label uses `steps.value * 10` and `ProgressBar` uses `steps.value / 10.0`.
With three steps, those expressions give `30` and `0.3`.
Select **Reset** to clear both at once.

To see [why the count survives each update](../explanation/how-screens-update.md), follow an edit through a frame.
You can also [open a menu in Minecraft](../../README.md#open-a-screen) or [build a scrolling player list](../readme-demo/README.md).
