package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class ExtensionInventoryTest {
    private val saved = PrivateExtension("a".repeat(32), "Paper", "1.2", PrivateExtension.Access.ALLOWED)
    private val record = listOf(saved.id, saved.version, "drp", "bundled", "storage", "tabs\nhistory",
        "storage\ntabs", "https://example.test/*", "*://example.org/*", "https://held.test/*",
        "https://optional.test/*", "https://example.test/*", "allow", "Paper tools", "", "Writer")

    @Test fun breadthUsesHostPatternsAndActivePermissions() {
        assertEquals(AccessScope.LIMITED, AccessScope.of(listOf("storage"), emptyList()))
        assertEquals(AccessScope.SENSITIVE, AccessScope.of(listOf("tabs"), emptyList()))
        assertEquals(AccessScope.SENSITIVE, AccessScope.of(emptyList(), listOf("*://*.example.org/*")))
        assertEquals(AccessScope.BROAD, AccessScope.of(emptyList(), listOf("https://*/*")))
        assertEquals(AccessScope.BROAD, AccessScope.of(emptyList(), listOf("<all_urls>")))
        assertEquals(AccessScope.BROAD, AccessScope.of(listOf("proxy"), emptyList()))
    }

    @Test fun onlyUntouchedExtensionsFollowTheDefault() {
        for (on in listOf(false, true)) {
            for (choice in PrivateChoice.entries) {
                val expected = choice == PrivateChoice.ALLOW || choice == PrivateChoice.DEFAULT && on
                val raw = listOf(if (on) "on" else "off") + record.toMutableList().apply {
                    set(12, choice.name.lowercase())
                }
                val denied = saved.copy(status = PrivateExtension.Access.BLOCKED)
                val entry = requireNotNull(ExtensionInventory.decode(raw,
                    listOf(if (expected) saved else denied))).items.single()
                assertEquals(choice, entry.privateChoice)
                assertNull(ExtensionInventory.decode(raw, listOf(if (expected) denied else saved)))
            }
        }
    }

    @Test fun savedGrantIsSeparateFromDefaultAndFromOptionalPermissions() {
        val registry = requireNotNull(ExtensionInventory.decode(listOf("off") + record, listOf(saved)))
        assertFalse(registry.privateEnabled)
        val entry = registry.items.single()
        assertTrue(entry.item.allowed && entry.canChange && entry.canRemove && entry.canAllowPrivate)
        assertEquals(setOf("storage"), entry.required)
        assertEquals(setOf("history"), entry.ungrantedOptional)
        assertEquals(setOf("tabs"), entry.grantedOptional)
        assertEquals(setOf("https://held.test/*"), entry.withheld)
        assertEquals(setOf("*://example.org/*"), entry.scripts)
    }

    @Test fun rejectPartialOrMismatchedSnapshotsAndStaleVersions() {
        val items = listOf(saved)
        assertNull(ExtensionInventory.decode(listOf("unknown") + record, items))
        assertNull(ExtensionInventory.decode(listOf("on") + record.dropLast(1), items))
        assertNull(ExtensionInventory.decode(listOf("on") + record + record, items))
        assertNull(ExtensionInventory.decode(listOf("on") + record, listOf(saved.copy(version = "2"))))
        assertNull(ExtensionInventory.decode(listOf("on") + record, emptyList()))
        assertNull(ExtensionInventory.decode(listOf("off"), items))
        assertEquals(emptyList<ManagedExtension>(), ExtensionInventory.decode(listOf("on"), emptyList())?.items)
    }

    @Test fun registryMayDenyReenablingOrRemovingAnExtension() {
        val item = saved.copy(status = PrivateExtension.Access.DISABLED_ALLOWED)
        val policy = record.toMutableList().apply { set(2, "") }
        val entry = requireNotNull(ExtensionInventory.decode(listOf("on") + policy, listOf(item))).items.single()
        assertFalse(entry.enabled || entry.canChange || entry.canRemove || entry.canAllowPrivate)
    }
}
