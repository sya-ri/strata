# Follow a button press through a Strata UI

In this exercise you'll change a counter, predict when a button will stop working and trace both results to one value in Kotlin.
All you need is a browser with JavaScript enabled.
The demos run without Minecraft, a server or a local build.

## 1. Find the starting value

Open the [counter](https://gh.s7a.dev/strata/demos/counter/).
The label reads **Count: 0** and **Decrease** is disabled.

Open [CounterDemo.kt](../../examples/web/src/jsMain/kotlin/dev/s7a/strata/examples/web/CounterDemo.kt) beside the demo.
Find `mutableStateOf(0)` near the top of `counterDemo()`.
The function creates the value once, before it returns a `UiDefinition`.
Inside the definition, a `Column` puts the count above a `Row` of three buttons.

## 2. Connect an action to a label

Select **Increase** twice.
The label now reads **Count: 2** and **Decrease** is available.
Select **Decrease** once to get **Count: 1**.

Find the two places in the source that explain the first click.

- The **Increase** action adds one to `count.value`.
- The first `Text` reads `count.value` when Strata evaluates the content again.

The action only changes the number.
There is no separate call to replace the label or open another screen.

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
In [ProgressDemo.kt](../../examples/web/src/jsMain/kotlin/dev/s7a/strata/examples/web/ProgressDemo.kt), find how `steps.value` feeds both the percentage and the fraction passed to `ProgressBar`.
Select **Reset** to clear both at once.

You've traced a change from an action to its visible effects.
Next, [open a confirmation screen in Minecraft](../../README.md#open-a-screen) or explore [why the value survives an update](../explanation/how-screens-update.md).
For more exercises, try the [player list walkthrough](../readme-demo/README.md) to see how the layout changes as you add controls.
