package dev.s7a.strata.runtime.spi

import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.KeyboardEvent
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.input.PointerGesture
import dev.s7a.strata.input.TextInputEvent
import dev.s7a.strata.runtime.FrameTime
import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Narrow owner-thread bridge for a retained runtime UI session.
 *
 * The construction thread owns this session, and lifecycle and frame operations are synchronous on that thread.
 * Operations reject reentrancy except that recursive [close] from its own cleanup is an idempotent no-op.
 * The first successful [frame] gates pointer dispatch.
 * This synchronous bridge does not expose local-state declarations, source bindings, or task launch.
 * Its content is evaluated during the first [attach] and reevaluated before a later [frame] when caller-owned observed state changes.
 * The bridge retains the content lambda while created, attached, or detached and releases it before cleanup callbacks after failure or close.
 *
 * Content, reconciliation, pipeline, input, and cleanup failures preserve the exact primary [Throwable] and suppression order defined by the core session.
 * A failed session has already performed cleanup; closing it records the closed terminal state without repeating cleanup.
 */
@InternalStrataRuntimeApi
@Suppress("TooManyFunctions") // One bridge owns lifecycle, frames and all committed input protocols.
public sealed interface RuntimeUiSession : AutoCloseable {
    /**
     * Commits the shared declaration cutoff and calls [project] without measuring or painting.
     * The callback is owner-thread confined, read-only, and cannot reenter session operations.
     * Its failure poisons and cleans the session exactly like a frame failure.
     * This operation does not enable geometry-based pointer or keyboard dispatch.
     */
    public fun <T> projectDeclarations(project: (RuntimeDeclaration) -> T): T

    /**
     * Runs an authenticated remote action on the session owner thread.
     * The adapter must validate connection ownership, endpoint generation, and event data first.
     * State mutations are allowed; failures poison the session and preserve cleanup failure ordering.
     */
    public fun dispatchAction(action: () -> Unit)

    /**
     * Detached identity of the current editable focus interval in the most recently committed attached tree.
     *
     * The value is null before a successful frame, while detached, or without an accepting target that requires text input.
     * Its identity remains stable across unchanged frames and input; changing the editable owner or target identities, losing focus, or detaching ends the interval.
     * Native adapters synchronize input-method focus after a frame or input operation returns, because native focus notification may synchronously dispatch preedit.
     *
     * @throws IllegalStateException when read from another thread, reentrantly, or after terminal failure or close.
     */
    public val textInputFocus: RuntimeTextInputFocus?

    /**
     * Attaches this session on its owner thread.
     *
     * A created or detached session becomes attached, and the first attach evaluates and reconciles the content once.
     * Attachment starts a new frame lifetime, so the first frame after reattachment reruns the retained pipeline even when content and constraints are unchanged.
     * Invalid lifecycle transitions leave state unchanged; content and reconciliation failures poison the session and perform cleanup before rethrowing the exact primary failure.
     *
     * @throws IllegalStateException when called from the wrong thread, reentrantly, or from an invalid lifecycle state.
     * @throws Throwable when content, reconciliation, lifecycle, or cleanup fails; the first failure remains primary with later distinct failures suppressed.
     */
    public fun attach()

    /**
     * Detaches this attached session on its owner thread while retaining its tree and content ownership.
     *
     * Reattachment preserves the retained tree and requires another successful frame before input resumes.
     * Detachment releases the last immutable frame and resets layout-dependent input ownership.
     * Invalid lifecycle transitions leave state unchanged.
     *
     * @throws IllegalStateException when called from the wrong thread, reentrantly, or when the session is not attached.
     */
    public fun detach()

    /**
     * Produces one immutable frame synchronously on the owner thread.
     *
     * Pending content changes are reconciled before measurement, layout, paint, and semantics run in order on the retained tree.
     * When content was not rebuilt and both constraints and the whole-tree revision are unchanged, implementations may return the same immutable frame instance without rerunning the pipeline.
     * The returned frame owns detached read-only snapshots and does not retain the session or source collections.
     * A pipeline failure poisons the session and performs cleanup before rethrowing the exact primary failure.
     *
     * @param constraints the root measurement constraints for this frame.
     * @return an immutable frame snapshot from the successful owner-thread pass.
     * @throws IllegalStateException when called from the wrong thread, reentrantly, or while the session is not attached.
     * @throws Throwable when content, reconciliation, measurement, layout, paint, semantics, or cleanup fails; the first failure remains primary with later distinct failures suppressed.
     */
    public fun frame(constraints: Constraints): RuntimeUiFrame

    /**
     * Produces one immutable frame after delivering an explicit monotonic timestamp to time-aware nodes.
     *
     * Equal timestamps are legal, and nodes invalidate output only when their discrete presentation changes.
     *
     * @param constraints root measurement constraints.
     * @param time timestamp from the owning platform clock.
     * @return immutable frame snapshot, potentially the previous instance when no output changed.
     */
    public fun frame(
        constraints: Constraints,
        time: FrameTime,
    ): RuntimeUiFrame

    /**
     * Dispatches one pointer event synchronously through the most recently committed attached tree on the owner thread.
     *
     * Input before the first successful frame, or after a newly reconciled frame has not committed, returns [InputResult.Ignored].
     * Between events, dirty retained measurement and layout synchronize against the last successful frame's constraints.
     * Dirty measurement refreshes retained dynamic children, but does not apply queued sources, rebuild session content, notify time, paint, collect semantics, or commit a new frame.
     * Geometry failures prevent event delivery and use the same terminal failure boundary as dispatch.
     * A pointer pipeline failure poisons the session and performs cleanup before rethrowing the exact primary failure.
     *
     * @param event the pointer event in session coordinates.
     * @return the retained tree result, or [InputResult.Ignored] when no successful frame is committed.
     * @throws IllegalStateException when called from the wrong thread, reentrantly, or while the session is not attached.
     * @throws Throwable when pointer dispatch or cleanup fails; the first failure remains primary with later distinct failures suppressed.
     */
    public fun dispatchPointer(event: PointerEvent): InputResult

    /**
     * Returns tree-local identities and primary button eligibility for the pointer candidates at [position] in dispatch order.
     * Compare the complete lists on contact and release before dispatching a deferred tap.
     * A candidate can ignore the press and pass it to the next one.
     * Each identity survives a keyed move and expires on removal.
     * The list is empty before the first frame or when no input node matches.
     * Geometry, ownership and failure handling follow [dispatchPointer].
     */
    public fun pointerTargetsAt(position: IntOffset): List<RuntimePointerTarget>

    /**
     * Delivers adapter-recognized navigation without a press, activation or focus transition.
     * Uses the committed attached tree and ordinary pointer input ownership and failure rules.
     */
    public fun dispatchPointerGesture(gesture: PointerGesture): InputResult

    /**
     * Synchronizes native focus at committed coordinates without activation.
     * Ownership, geometry preparation and failure rules follow dispatchPointer.
     */
    public fun focusAt(position: IntOffset)

    /**
     * Acquires a visible semantic owner from the committed frame without activation.
     * Stale, hidden or nonaccepting identities return Ignored; dispatchPointer owns failure rules.
     */
    public fun focusSemantics(identity: Long): InputResult

    /**
     * Dispatches one keyboard event synchronously to the focused component in the most recently committed frame.
     * When focused handlers ignore a Tab press, the retained tree traverses visible accepting owners in cyclic paint order, with Shift reversing direction.
     * Pending geometry uses the same pre-input synchronization as [dispatchPointer].
     *
     * @param event immutable keyboard event.
     * @return focused or traversal result, or [InputResult.Ignored] without a committed frame or eligible behavior.
     * @throws IllegalStateException when called from the wrong thread, reentrantly, or while detached.
     * @throws Throwable when focused behavior or cleanup fails; the first failure remains primary.
     */
    public fun dispatchKeyboard(event: KeyboardEvent): InputResult

    /**
     * Dispatches one committed-character or preedit event synchronously to the focused component in the most recently committed frame.
     * Pending geometry uses the same pre-input synchronization as [dispatchPointer].
     *
     * @param event immutable text-input event.
     * @return focused retained result, or [InputResult.Ignored] without a committed frame or focus target.
     * @throws IllegalStateException when called from the wrong thread, reentrantly, or while detached.
     * @throws Throwable when focused behavior or cleanup fails; the first failure remains primary.
     */
    public fun dispatchTextInput(event: TextInputEvent): InputResult

    /**
     * Cancels pointer capture and clears hover and focused input after window blur or an explicit platform input reset.
     *
     * This synchronous owner-thread operation preserves the attached session and its committed immutable frame.
     * It is a no-op before the first successful frame, and cancellation clears ownership before callbacks run.
     *
     * @throws IllegalStateException when called from another thread, reentrantly, or while the session is not attached.
     * @throws Throwable when input cleanup fails; the exact first failure remains primary while remaining cleanup is attempted.
     */
    public fun resetInputState()

    /**
     * Closes this session synchronously on its owner thread.
     *
     * Close is idempotent after completion and transitions to closed before finalizer work begins.
     * Cleanup visits bindings and retained tree ownership exactly once, continues after failures, and rethrows the exact first cleanup failure with later distinct failures suppressed.
     * Closing a failed session only records the closed state because failure cleanup already ran.
     *
     * @throws IllegalStateException when called from the wrong thread or from another active operation; recursive close from close cleanup is a no-op.
     * @throws Throwable when finalizer cleanup fails; the first failure remains primary with later distinct failures suppressed.
     */
    override fun close()
}
