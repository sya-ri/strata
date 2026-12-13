package dev.s7a.strata.text

import dev.s7a.strata.internal.platform.TextTable

/**
 * Structural operations on immutable compositions. Identity tables belong only to the active traversal.
 * A shared subtree and separately constructed copies have the same value.
 */
internal object UiTextValues {
    /**
     * Compares nested labels without re-entering collection equality or expanding repeated subtree pairs.
     */
    fun same(
        first: UiText,
        second: UiText,
    ): Boolean {
        if (first === second) return true
        val pending = ArrayDeque<Pair<UiText, UiText>>()
        val seen = mutableSetOf<Pair<Int, Int>>()
        val identities = TextTable<Int>()
        var next = 0

        fun id(text: UiText): Int =
            identities[text] ?: next.also {
                identities[text] = it
                next++
            }

        pending.addLast(first to second)
        while (pending.isNotEmpty()) {
            val (left, right) = pending.removeLast()
            if (left === right || seen.add(id(left) to id(right)).not()) continue
            if (compare(left, right, pending).not()) return false
        }
        return true
    }

    private fun compare(
        left: UiText,
        right: UiText,
        pending: ArrayDeque<Pair<UiText, UiText>>,
    ): Boolean =
        when (left) {
            is UiText.Literal, is UiText.Platform -> {
                left == right
            }

            is UiText.WithFont -> {
                val matches = right is UiText.WithFont && left.font == right.font
                if (matches) pending.addLast(left.text to right.text)
                matches
            }

            is UiText.Concatenated -> {
                right is UiText.Concatenated && enqueueParts(left.parts, right.parts, pending)
            }

            is UiText.Translated -> {
                right is UiText.Translated && left.key == right.key && left.fallback == right.fallback && enqueueArguments(left.arguments, right.arguments, pending)
            }
        }

    private fun enqueueParts(
        left: List<UiText>,
        right: List<UiText>,
        pending: ArrayDeque<Pair<UiText, UiText>>,
    ): Boolean {
        if (left.size != right.size) return false
        for (index in left.indices.reversed()) pending.addLast(left[index] to right[index])
        return true
    }

    private fun enqueueArguments(
        left: List<UiTextArgument>,
        right: List<UiTextArgument>,
        pending: ArrayDeque<Pair<UiText, UiText>>,
    ): Boolean {
        if (left.size != right.size) return false
        for (index in left.indices.reversed()) {
            val a = left[index]
            val b = right[index]
            if (a is UiTextArgument.Text && b is UiTextArgument.Text) {
                pending.addLast(a.value to b.value)
            } else if (a != b) {
                return false
            }
        }
        return true
    }

    /**
     * Reproduces the original data-class and list hashes in child-first order.
     */
    fun hash(root: UiText): Int {
        val completed = TextTable<Int>()
        val pending = ArrayDeque<Pair<UiText, Boolean>>()
        pending.addLast(root to false)
        while (pending.isNotEmpty()) {
            val (text, expanded) = pending.removeLast()
            if (completed[text] != null) continue
            if (expanded) {
                completed[text] = combine(text, completed)
            } else {
                pending.addLast(text to true)
                enqueueChildren(text, pending)
            }
        }
        return checkNotNull(completed[root])
    }

    private fun enqueueChildren(
        text: UiText,
        pending: ArrayDeque<Pair<UiText, Boolean>>,
    ) {
        when (text) {
            is UiText.Literal, is UiText.Platform -> Unit
            is UiText.WithFont -> pending.addLast(text.text to false)
            is UiText.Concatenated -> text.parts.forEach { pending.addLast(it to false) }
            is UiText.Translated -> text.arguments.forEach { if (it is UiTextArgument.Text) pending.addLast(it.value to false) }
        }
    }

    private fun combine(
        text: UiText,
        completed: TextTable<Int>,
    ): Int =
        when (text) {
            is UiText.Literal, is UiText.Platform -> {
                text.hashCode()
            }

            is UiText.WithFont -> {
                31 * checkNotNull(completed[text.text]) + text.font.hashCode()
            }

            is UiText.Concatenated -> {
                text.parts.fold(1) { hash, part -> 31 * hash + checkNotNull(completed[part]) }
            }

            is UiText.Translated -> {
                val arguments =
                    text.arguments.fold(1) { hash, argument ->
                        val child = if (argument is UiTextArgument.Text) checkNotNull(completed[argument.value]) else argument.hashCode()
                        31 * hash + child
                    }
                31 * (31 * text.key.hashCode() + arguments) + text.fallback.hashCode()
            }
        }
}
