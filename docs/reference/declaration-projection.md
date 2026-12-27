# Declaration projection

A remote client needs the properties of each element and modifier and a way to send actions back to the server.
Declaration projection encodes those properties and assigns endpoints to the actions.
Projection extends the [Element SPI](element-spi.md) and [Modifier SPI](modifier-spi.md) without inspecting concrete component classes.
Local primitives and modifiers need neither projection nor registration.

For the connection rules, see [extension registration and ownership](remote-protocol.md#extensions-and-ownership).
The [platform events](platform-events.md) distinguish a negotiated connection from an applied UI.

## Descriptions and retained resources

An `Element` or `ModifierElement` can provide a `DeclarationProjection<P>` with an exact `ProjectionType`, immutable local properties, and an encoder.
`ProjectionType` combines a namespaced resource identifier with a positive schema version.
Both endpoints must agree on the exact identifier and version.
Changing a record or event schema requires a new version.
`ProjectionValue` permits absent values, booleans, integers, finite reals, text, defensive byte snapshots, and ordered sequences.
Application models, functions, class names, native handles, and executable code are not wire values.

If a resource belongs to a node attachment, the component or modifier node can implement `DeclarationProjectionNode`.
After the shared source cutoff, the runtime reads that node's projection in preference to the one on its immutable description.
`prepareDeclaration` may publish geometry implied by explicit viewport properties before dynamic rows are materialized.
It must not measure, draw, mutate session state, or invoke business handlers.
For example, CPU Canvas reads its committed source binding without a second subscription.
Virtual lists use the same bounded row generation and keyed reconciliation as local lists.

Modifier-owned root content is exposed through `RuntimeDeclaration.Modifier.content`, separately from a component's logical children.
The remote tree links each auxiliary root to its owning modifier and applies the same identity, depth, size, and capability checks as ordinary descendants.
Component tooltips require `strata:profile/tooltip_content` and include `decorated` in that schema.
Existing text-only calls keep the version 1 wire format of `strata:profile/tooltip`.
Specifying text decoration explicitly requires version 2.
Auxiliary tooltip actions are disabled on the server, and hover timing and placement remain client-owned.

## Scoped actions and bindings

The encoder can use `ProjectionScope` only during its callback.
It can register a `ProjectionAction<T>`, project a `ProjectionBinding<T>`, encode unresolved text or immutable CPU images, and require a nested client capability.
Encoding must leave authoritative state unchanged.
Runtime adapters validate negotiated bounds and types before transmitting a complete declaration.

An action decoder validates external input before its typed handler can execute.
The adapter associates endpoints with the authenticated connection, current retained owner, and declared action position.
Setting `inputEnabled` to false disables actions on the declaration and its descendants.
Before dispatch, the server checks that flag again on the current declaration.
Synchronous input propagation, focus, and pointer capture remain client behavior and require a client-installed contract when they are application-specific.

Bindings identify caller-owned state by referential identity, which is never serialized.
The remote adapter owns source IDs, replacement generations, and edit acknowledgements while the authoritative value stays in the binding.
Replacing a source retires its old ID.
Changing the value outside an accepted edit advances its replacement generation.
Client controls keep unacknowledged newer edits when older confirmations arrive and avoid assigning unchanged confirmed values to native editors.
An explicit newer replacement generation overrides pending local edits.

`SemanticsRole.projectionType` optionally identifies an immutable accessibility role installed by a client extension.
The declaration requires that nested capability before the screen can open.
Local application roles may leave it absent.

## Session ownership

Projection runs through the core's existing retained session and source cutoff, described in [UI sessions](../development/ui-sessions.md).
`RuntimeDeclaration` is a callback-local snapshot containing application descriptions and must never be serialized as an object graph or retained as a transport history.
Its positive node and modifier IDs survive compatible reconciliation and are never reused by that tree.
Only the encoder's detached result belongs to the transport.

The adapter performs authentication, sequence and generation checks, input decoding, and capability admission before calling the core's `dispatchAction` input boundary.
A projection or handler failure follows ordinary session failure and cleanup behavior, releasing subscriptions, handlers, and resource bindings.
When a description disappears, the adapter retires its action endpoints.
Closing the session releases the current projection and all pending transfers.
