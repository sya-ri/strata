# Independent reactive screen exercise

To run a new evaluation, use the [authoring procedure](#repeating-independent-authoring-exercises) or [design comparison](#comparing-design-guidance).
The preserved submissions below document the baseline.

## Original submission

An independent implementation agent received a messaging-screen task and the Strata skill/API references without the intended API-selection answer or runtime tests. The task supplied a minute clock, sending/loading flags, immutable message history with stable IDs, a caller-owned multiline draft, and a send callback. It required automatic updates and preserved editing/scroll ownership within a 200 by 180 screen.

The first result is preserved unchanged in [the original InboxMessage](../../integration/docs/src/skillForwardFirst/kotlin/InboxMessage.kt) and compiled in a source set with only `strata-api`. It correctly retained clock/label/enabled projections and list state, used direct source inputs, and restricted Observe to loading structure. No whole-screen observation, polling, screen recreation, or runtime imports were introduced.

The original submission passed fixed 160 by 12 constraints to default single-line Text, including inside the loading Observe.
The first render failed under the former natural-size requirement.
`SkillForwardTest` now renders the unchanged submission and verifies the clock inside its allocation.
Use `TextLayout.Multiline()` when the design calls for wrapping or explicit lines.

The corrected [InboxMessage example](../../integration/docs/src/skillExamples/kotlin/dev/s7a/strata/integration/docs/skill/InboxMessage.kt) keeps the original update structure and uses multiline text in the two reserved rectangles. Its deterministic runtime test measures clock/sending update boundaries, equal clock projection, row construction bounds for 10,000 messages, stable prepend anchors, and draft/focus/composition retention. Both source sets compile against API alone; the independent runtime harness alone imports diagnostics. Agent availability and nondeterministic code generation are not CI requirements.

## Fresh-author recheck

The API-only first submissions under `integration/docs/src/skillRecheckFirst/kotlin/dev/s7a/strata/integration/docs/recheck` implement a message editor and player search in a 200 by 180 viewport.
Both receive changing status, caller-owned editing state, and 10,000 keyed rows; their initial outputs compile and render without author corrections.
Keep these submissions unchanged as evidence.

`SkillRecheckTest` checks equal minute projections, independent clock/action updates, focus during composition, prepend/append semantics, and bounded visible-row creation.
The history and search viewports materialize at most nine and eleven rows respectively, including partial and overscan rows.
All accepted and original-example source sets compile against `:api` alone.
This is evidence for these tasks, not a general model success rate; CI does not require an agent run.

## Repeating independent authoring exercises

Use a fresh empty consumer project and a fresh author for each recheck.
Provide only the application task, the packaged skill and linked public contracts, and the selected API dependency.
Do not supply a reference implementation, expected API choices, previous failures, reviewer notes, or runtime assertions to the author.
The author may compile and test its own models before submitting; snapshot the complete first submission and its report before external review, with source and supplied-skill hashes.

Review the resulting component tree and state ownership, then execute the unchanged submission in a separate production-host harness.
Exercise supported viewport endpoints, structural states, editing, focus/composition, keyed updates, scrolling, detach/reattach, and idle/update diagnostics as applicable.
For a retained primitive, also test local coordinates, clipping and tiny/zero geometry, confirmed pointer capture, keyboard behavior, semantics, update invalidation, and resource lifetime.
Keep host instrumentation outside the API-only application source set.
Use the shared Performance testkit when collecting timings; render assertions and diagnostic work counts do not establish a timing improvement.

Distinguish application failures from mistakes in the external harness.
Preserve both original reports and corrections instead of modifying an independent submission to make it pass.
Refine the skill only for a general contract exposed by the failure, then repeat the affected task with a new author.
Do not add blanket architecture heuristics to static rules when resolved symbols cannot establish the contract.

The broader exercises include a handheld application router, a large activity dashboard, a workshop form using standard controls and an independently updated Canvas, two applications sharing content-slot compositions, and two uses of a custom retained time-series primitive.
The fresh workshop and reusable-component rechecks rendered at both supported viewport endpoints after the geometry guidance was clarified.
The custom primitive exercised capture outside its bounds, keyboard selection, 100,000-sample updates, stable node reuse, and tiny/zero leaf geometry.
These finite exercises cover selected components and modifiers; they do not establish exhaustive API, platform, accessibility, or model coverage.

The preserved failures reinforced three existing contracts: explicit list viewports and fixed control sizes must satisfy allocated constraints; a single-child Observe passes constraints to its child; profile-specific controls can impose additional geometry limits.
`SkillViewportContractTest` and the API-only `ListViewportExample` provide deterministic checks for viewport allocation and the Minecraft control-width boundary.
The opt-in [authoring checks](../guides/authoring-checks.md) separately test component-tree, modifier, retained-state, subscription, and integration-boundary contracts against the real public API.
Positive fixtures include mutually exclusive roots, deferred events, immutable aliases, explicitly selected outer scopes, and separate future definitions; unsupported control flow and arbitrary helpers remain review responsibilities.
Keep independent author runs out of CI; deterministic examples and rule regressions remain ordinary checks.

## Comparing design guidance

Use this exercise to decide whether a change to the [screen design guide](../guides/screen-design.md), a recipe or a runtime default helps a fresh author.
Keep the intended design and the acceptance checks separate from the task given to the author.

1. Write the player decision, what must remain visible and a simple sketch of the intended hierarchy before seeing submissions.
   Describe the screen family, the primary subject, the next action, any safety or recovery information and the places where the game remains visible.
   Record the failure that would disprove the proposed improvement.
2. Give fresh authors the same brief, API, assets, locale, tools and time allowance. Change only the package being tested.
   Pair submissions within each model and reasoning setting. Reset context between tasks and freeze the first result before feedback.
   For a runtime change, run **the same compiled submissions** against both runtimes.
3. Render each first result with the real font and resource resolver.
   Include the smallest supported rectangle, an odd intermediate size and a roomy one.
   Begin at rest with the pointer outside. Capture keyboard focus before each activation, pointer hover, a blocked action and its recovery without reopening.
   Save the exact viewport, GUI scale, state transitions and input sequence with the images.
4. Replace filenames with opaque IDs and counterbalance the order.
   Give each independent viewer the same short [task scenario](https://www.nngroup.com/articles/task-scenarios-usability-testing/). Include the preceding action, relevant knowledge and goal.
   For example, a player knows that a machine retains power and has returned from a trip to charge a tool. Leave the position and meaning of the meter for them to discover.
   Ask what they would do next, where, what they expect to happen and which details support that reading. Save the first answer before showing criteria, zooms, source or alternatives.
   If exact text matters, have the viewer transcribe an unfamiliar value or name at its physical display size. Choose a case where misreading one character would change the decision. Withhold the answer and plausible alternatives.
   Record omissions and substitutions separately from the chosen action. A correct count can accompany a wrong destination.
   Use a new reader for a different scale of the same content, or rotate equivalent content across scales and record the assignment.
   When comparing first impressions, give a viewer only one variant of a task. A second reading after comparison measures something else.
5. Reveal the intended decision and compare each reading with the plan. Require a location and an observable reason for each verdict.
   Confirm predicted actions against event logs and compare actual draw bounds with hit targets.
   For [temporary overlap](../guides/screen-design.md#test-a-floating-shortcut), retain a sequence showing the covered item, the same item in clear view after input and the boundary where further movement stops.
   Record whether a reader mistook the shortcut for an action on the item, even if they picked the right target.
   Record alternate interpretations separately from wrong decisions. Check whether the ambiguity matters when the state changes, such as after inserting an item.
   If new and experienced players both use the screen, test each with their own prior knowledge.
   Record failures even when both candidates compile or the viewer guessed the right noun.
6. Change one suspected cause in a paired follow-up. For example, remove a duplicate line while keeping the price, or vary the cue beside a meter without changing its value.
   Try the new rule on an unrelated task and a deliberate exception, such as a full menu or an overlay with a specified art direction.
   Keep a finding scoped to its evidence if the effect reverses.

A reusable brief can be as short as this.

> A player at a workbench can spend three levels to repair the held tool or leave.
> The balance can change while the screen is open.
> Use the supplied observable balance and callbacks. Support pointer and keyboard input.
> Fit the supplied viewport range. Return the complete screen source and the checks you performed.

Keep the evaluator's expected layout out of this brief.
For example, verify the cost at two levels, the exact threshold, a long balance, zero and a funded recovery.
Read the screen before pointing. Compare the state that accepts input with the one that refuses it.
A button style can identify the available action. A hidden requirement, an irreversible consequence or two different meanings of a bar can still warrant a short visible label.

### Evidence to keep

| Evidence | What it can establish |
| --- | --- |
| Source, package, compiler inputs and hashes | The authoring conditions and whether the first submission compiled unchanged |
| Full captures and input logs | Visibility, placement, activation and recovery on the tested path |
| A paired render with one change | Whether that change affected the same pixels or interaction |
| Independent first readings, individual verdicts and disagreements | Where an interpretation was consistent or uncertain |
| A known damaged control and its intact parent | Whether a reviewer can locate a specific fault without condemning the original for the same reason |

For small artwork, write the part relationships before drawing. Check the smallest real placement in play, then isolate the crop to inspect the drawing.
A connected outline can hide a gap in an inner pipe. A symmetric wheel can sit off its axle.
Try a small deliberate break or shift, keep the intact image and require the reviewer to locate the changed relationship.
The [artwork recipes and optional checks](../../integration/docs/artwork/README.md) illustrate these distinctions.
Keep source geometry, visual quality and layout as separate decisions.

Treat a changed prompt, an author revision, a corrected renderer and a runtime fix as separate interventions.
Count independent submissions separately from their many screenshots. A preference in one task does not establish a general success rate.
Use the compiled examples and host tests for repeatable regressions. A new model run is an additional observation.
Model readers can flag likely mistakes. For conclusions about players, observe people doing the task.
