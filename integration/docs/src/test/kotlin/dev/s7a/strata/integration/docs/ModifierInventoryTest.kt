package dev.s7a.strata.integration.docs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * Verifies that the public skill sees the complete compiled modifier surface.
 */
internal class ModifierInventoryTest {
    @Test
    fun compiledInventoryContainsEveryTopLevelAndParentScopeOverload() {
        val inventory = ModifierInventory.discover(listOf(apiClasses()))

        assertEquals(44, inventory.modifiers.size)
        assertEquals(74, inventory.modifiers.values.sum())
        assertEquals(2, inventory.modifiers.getValue("onCycle"))
        assertEquals(2, inventory.modifiers.getValue("onSelectionChange"))
        assertEquals(ModifierDocumentationCatalog.entries.keys, inventory.modifiers.keys)
        assertEquals(ModifierInventory.ParentScopeModifier.entries.toSet(), inventory.parentScopeModifiers.keys)
        assertEquals(9, inventory.parentScopeModifiers.values.sum())
        assertEquals(4, inventory.modifiers.getValue("padding"))
        assertEquals(2, inventory.modifiers.getValue("imageBackground"))
        assertEquals(5, inventory.modifiers.getValue("tooltip"))
        assertEquals(3, inventory.modifiers.getValue("onActivate"))
    }

    private fun apiClasses(): Path {
        val classes = CompiledApiFixture.classes
        assertTrue(Files.isDirectory(classes))
        return classes
    }
}
