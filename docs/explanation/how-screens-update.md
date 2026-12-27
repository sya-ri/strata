# How a screen changes without reopening

In the [counter](../tutorials/first-interface.md), a single button press changes a label and can disable a control.
The screen stays open because the application value, the description of the interface and the running session have different lifetimes.

## A definition describes the current view

The [counter factory](../../examples/web/src/jsMain/kotlin/dev/s7a/strata/examples/web/CounterDemo.kt) creates the count before it creates the definition.
Each call starts an independent counter.
Strata can evaluate the definition's content many times during one opening, and each evaluation sees the same state object.
Creating that object inside the content would give the next evaluation a fresh zero.

Reading `count.value` in the label and button conditions tells Strata which content depends on it.
The action runs later, when the player activates a button.
A changed value makes that content eligible for reevaluation.
Several changes can appear in one update, so counting evaluations would give a poor account of how many times the player clicked.

## A session keeps the parts that still belong

A new description can change the text of an existing button.
The runtime reconciles it with the previous tree and keeps compatible nodes.
That continuity matters most when a control has something to lose, such as keyboard focus or an editing position.

In the [keyed list](https://gh.s7a.dev/strata/demos/keyed-list/), **Reverse** puts item 3 where item 1 used to be.
The [row key](../../examples/web/src/jsMain/kotlin/dev/s7a/strata/examples/web/KeyedListDemo.kt) identifies the item among its siblings even though its position has changed.
Removing an item ends that row's lifetime.
A key cannot store a draft across removal, so a draft that must survive belongs in application state outside the row.

## The host determines where changes happen

For a local screen, the application and the renderer can share an execution owner.
For a [server or proxy UI](../reference/remote-protocol.md), the host runs the action and owns the authoritative value.
The Fabric client handles immediate feedback such as hover and draws the updated declaration when it arrives.
That separation explains why receiving a session handle and [learning that the client applied a screen](../reference/platform-events.md#application-and-terminal-boundaries) are different events.

Data can also arrive from outside the UI owner.
A [state source](../reference/state-sources.md) pairs each observation with a revision so the runtime can queue it and use a consistent value during a frame.
Two independent sources can advance at different times.
For a balance and its currency that must always agree, one snapshot can carry both.

See [screens and state](../guides/screens-and-state.md#own-component-state) to choose a state holder, [keys and reconciliation](../reference/element-spi.md#keys-and-reconciliation) for the matching rules, or [UI sessions](../development/ui-sessions.md#local-and-external-state) for the runtime update order.
