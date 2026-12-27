# Follow a button press through a Strata UI

Open the [counter](https://strata.s7a.dev/demos/counter/) alongside [CounterDemo.kt](../../examples/web/src/jsMain/kotlin/dev/s7a/strata/examples/web/CounterDemo.kt).
You only need a browser with JavaScript enabled.

## 1. Find the starting value

The label reads **Count: 0** and **Decrease** is disabled.
Near the top of `counterDemo()`, `val count = mutableStateOf(0)` sets the starting value before the function returns a `UiDefinition`.

Inside the definition, a `Column` puts the count above a `Row` of three buttons.
The first button, **Decrease**, has `enabled = 0 < count.value`, so it becomes available only when the count is positive.

## 2. Connect an action to a label

Select **Increase** twice.
The label now reads **Count: 2** and **Decrease** is available.
Select **Decrease** once to get **Count: 1**.

The **Increase** handler runs `count.value += 1` and **Decrease** runs `count.value -= 1`.
The first `Text` reads that same value in `"Count: ${count.value}"`.
When Strata [evaluates the content again](../explanation/how-screens-update.md), the label and both buttons read the updated count.
The line that sets the starting value is outside the content block, so it runs only once per call to `counterDemo()`.

## 3. Predict the limit

Find the condition `count.value < 10` on **Increase**.
Which buttons should still work at ten?

Continue pressing **Increase** until the label reaches **Count: 10**.
**Increase** is disabled, while **Decrease** and **Reset** remain available.
In [DemoActions.kt](../../examples/web/src/jsMain/kotlin/dev/s7a/strata/examples/web/DemoActions.kt), `actionButton` passes the same `enabled` value to the button and its `onActivate` modifier.
**Reset** uses the default `enabled = true`.
Select it to run `count.value = 0` and check that **Decrease** is disabled again.

## 4. Read two views of the same value

Open the [progress demo](https://strata.s7a.dev/demos/progress/) and select **Increase** three times.
The label reads **Progress: 30%** and the bar fills to three tenths.
In [ProgressDemo.kt](../../examples/web/src/jsMain/kotlin/dev/s7a/strata/examples/web/ProgressDemo.kt), the label uses `steps.value * 10` and `ProgressBar` uses `steps.value / 10.0`.
With three steps, those expressions give `30` and `0.3`.
Select **Reset** to clear both at once.

To try this in your own project, [mount a counter on a web page](../guides/web.md#mount-and-update) or [open a menu in Minecraft](../../README.md#open-a-screen).
The [scrolling player list](../readme-demo/README.md) shows how to arrange the same kinds of labels and buttons in rows.
