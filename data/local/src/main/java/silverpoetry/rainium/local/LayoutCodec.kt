package silverpoetry.rainium.local

import org.json.JSONArray
import org.json.JSONObject
import silverpoetry.rainium.browser.*

/** The live files and imported layouts must pass exactly the same schema and migration rules. */
internal object LayoutCodec {
    fun home(json: JSONObject): HomeLayout {
        val version = json.getInt("version")
        require(version in 1..7)
        val positions = if (version < 3) emptyMap() else {
            val byDevice = json.getJSONObject("anchors")
            byDevice.keys().asSequence().associate { device ->
                val points = byDevice.getJSONObject(device)
                ToolbarKind.valueOf(device) to points.keys().asSequence().associate {
                    HomeBlock.valueOf(it) to points.getInt(it)
                }
            }
        }
        val style = if (version == 1) HomeStyle() else with(json.getJSONObject("style")) {
            fun JSONObject.wallpaper() = WallpaperStyle(getString("picture").ifEmpty { null }, getString("credit"),
                getInt("x"), getInt("y"), getInt("shade"),
                if (version < 6) WallpaperSet.DUSK else WallpaperSet.valueOf(getString("artwork")),
                if (version >= 7 && has("solid")) getInt("solid") else null,
                if (version >= 7 && has("darkSolid")) getInt("darkSolid") else null)
            HomeStyle(wallpaper(), if (version < 6) WallpaperStyle() else getJSONObject("incognito").wallpaper(),
                ClockFace.valueOf(getString("face")), getInt("clockSize"), getInt("spacing"))
        }
        fun blocks(key: String): List<HomeBlock> {
            val array = json.getJSONArray(key)
            require(array.length() <= HomeBlock.entries.size)
            return List(array.length()) { HomeBlock.valueOf(array.getString(it)) }
        }
        val sites = json.getJSONArray("sites")
        require(sites.length() <= HomeLayout.MAX_SITES)
        return HomeLayout(blocks("order"), blocks("hidden").toSet(), List(sites.length()) {
            val site = sites.getJSONObject(it)
            val icon = if (version < 5) ShortcutIcon.Automatic else when (site.getString("icon")) {
                "auto" -> ShortcutIcon.Automatic
                "text" -> ShortcutIcon.Letter(ShortcutTone.valueOf(site.getString("tone")))
                "picture" -> ShortcutIcon.Picture(site.getString("image"))
                else -> throw IllegalArgumentException("Unrecognized shortcut icon")
            }
            HomeSite(site.getString("name"), site.getString("url"), if (version >= 4) site.getString("folder") else "", icon)
        }, style, positions)
    }

    fun home(layout: HomeLayout): JSONObject {
        val style = layout.style
        val anchors = JSONObject()
        layout.anchors.forEach { (kind, points) ->
            val entries = JSONObject()
            points.forEach { (block, y) -> entries.put(block.name, y) }
            anchors.put(kind.name, entries)
        }
        val version = when {
            style.regular.solid != null || style.incognito.solid != null -> 7
            style.regular.artwork != WallpaperSet.DUSK || style.incognito != WallpaperStyle() -> 6
            layout.sites.any { it.icon != ShortcutIcon.Automatic } -> 5
            else -> 4
        }
        fun WallpaperStyle.json() = JSONObject().put("picture", picture.orEmpty()).put("credit", credit)
            .put("x", horizontal).put("y", vertical).put("shade", shade).apply {
                if (version >= 6) put("artwork", artwork.name)
            solid?.let { put("solid", it) }
            darkSolid?.let { put("darkSolid", it) }
            }
        val sites = layout.sites.map { site ->
            JSONObject().put("name", site.name).put("url", site.url).put("folder", site.folder).apply {
                if (version >= 5) when (val icon = site.icon) {
                    ShortcutIcon.Automatic -> put("icon", "auto")
                    is ShortcutIcon.Letter -> put("icon", "text").put("tone", icon.tone.name)
                    is ShortcutIcon.Picture -> put("icon", "picture").put("image", icon.key)
                }
            }
        }
        return JSONObject().put("version", version).put("anchors", anchors)
            .put("style", style.regular.json().apply {
                if (version >= 6) put("incognito", style.incognito.json())
            }
                .put("face", style.face.name).put("clockSize", style.clockSize).put("spacing", style.spacing))
            .put("order", JSONArray(layout.order.map { it.name }))
            .put("hidden", JSONArray(layout.hidden.map { it.name }))
            .put("sites", JSONArray(sites))
    }

    fun toolbar(json: JSONObject, kind: ToolbarKind): Toolbar {
        require(json.getInt("version") == 1)
        val entries = json.getJSONArray("buttons")
        val custom = json.optBoolean("customized", false)
        val limit = if (custom) DockLayout.LIMIT else kind.limit
        require(entries.length() <= limit)
        val holds = mutableMapOf<BrowserCommand, BrowserCommand>()
        val pageButtons = mutableSetOf<BrowserCommand>()
        val buttons = List(entries.length()) {
            val row = entries.getJSONObject(it)
            val button = requireNotNull(BrowserCommand.fromKey(row.getString("tap")))
            if ((custom || kind == ToolbarKind.TABLET) && row.optBoolean("page", false)) pageButtons.add(button)
            if (row.has("hold")) holds[button] = requireNotNull(BrowserCommand.fromKey(row.getString("hold")))
            button
        }
        val pins = if (json.has("menu")) {
            val array = json.getJSONArray("menu")
            require(array.length() <= MenuPins.LIMIT)
            val tools = List(array.length()) { requireNotNull(BrowserCommand.fromKey(array.getString(it))) }
            // Stored add-on positions are indices into this exact command list.
            // A shorter default grid must never invalidate a customized extension order.
            if (json.has("menuZones") || (json.optJSONArray("menuExtensions")?.length() ?: 0) > 0)
                MenuPins(tools) else MenuPins.migrate(tools)
        } else MenuPins()
        val extensions = json.optJSONArray("extensions")?.let { values ->
            require(values.length() <= ToolbarKind.TABLET.extensionLimit)
            List(values.length()) { values.getString(it) }
        }.orEmpty()
        val gaps = json.optJSONArray("gaps")?.let { a -> List(a.length()) { a.getInt(it) }.toSet() }.orEmpty()
        val shortcuts = json.optJSONArray("menuExtensions")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()
        val positions = json.optJSONArray("menuPositions")?.let { a ->
            require(a.length() <= shortcuts.size)
            List(a.length()) { a.getInt(it) }
        }.orEmpty()
        val overflow = json.optJSONArray("overflow")?.let { a ->
            require(a.length() <= limit)
            List(a.length()) { a.getInt(it) }.toSet()
        }.orEmpty()
        val swipes = if (!json.has("swipeUp")) Toolbar.defaultSwipes(kind) else {
            val mapping = json.getJSONObject("swipeUp")
            require(mapping.length() <= DockLayout.choices.size)
            mapping.keys().asSequence().associate { key ->
                requireNotNull(BrowserCommand.fromKey(key)) to
                    requireNotNull(BrowserCommand.fromKey(mapping.getString(key)))
            }
        }
        val header = if (json.has("menuHeader")) {
            val buttons = json.getJSONArray("menuHeader")
            require(buttons.length() <= MenuShortcut.LIMIT)
            MenuShortcut.decode(List(buttons.length()) { buttons.getString(it) })
        } else MenuShortcut.defaults.filter { it.command == BrowserCommand.MENU_SETTINGS || it.command in pins.items }
        val base = Toolbar(kind, buttons, holds, json.optBoolean("autoHide", true),
            pins, extensions, gaps, shortcuts, positions, overflow,
            dock = if ((kind == ToolbarKind.PHONE || custom) && json.has("dock")) dock(json.getJSONObject("dock")) else DockLayout(),
            hiddenMenuExtensions = json.optJSONArray("hiddenMenuExtensions")?.let { a ->
                List(a.length()) { a.getString(it) }.toSet()
            }.orEmpty(), pageButtons = pageButtons, swipes = swipes, customized = custom, menuHeader = header).compactTablet()
        val decoded = if (!json.has("order27")) {
            val order = if (pins.items == MenuPins.legacy) MenuPins()
                else MenuPins((pins.items + MenuPins.defaults).distinct())
            val previous = Toolbar.defaults(kind)
            if (base.buttons == previous.buttons && base.holds == previous.holds) {
                val initial = Toolbar.initial(kind)
                base.copy(buttons = initial.buttons, holds = initial.holds, pins = order, overflow = emptySet(), pageButtons = emptySet())
            } else base.copy(pins = order)
        } else base
        // Older builds stored their generated long-press action along with the menu.
        // Leave explicit gesture bindings alone, including a deliberate refresh.
        val current = if (!custom && !json.has("menuHeader")) {
            fun upgrade(keys: Map<BrowserCommand, BrowserCommand>) =
                if (keys[BrowserCommand.ADDRESS] == BrowserCommand.REFRESH)
                    keys + (BrowserCommand.ADDRESS to BrowserCommand.SITE) else keys
            decoded.copy(holds = upgrade(decoded.holds), dock = decoded.dock.copy(holds = upgrade(decoded.dock.holds)))
        } else decoded
        return if (json.has("customized")) current else current.fromLegacyLayout()
    }

    private fun dock(json: JSONObject): DockLayout {
        val holds = mutableMapOf<BrowserCommand, BrowserCommand>()
        fun group(key: String, zone: DockZone): List<DockSlot> {
            val rows = json.getJSONArray(key)
            require(rows.length() <= DockLayout.LIMIT + 1)
            return List(rows.length()) { index ->
                val row = rows.getJSONObject(index)
                val pin = row.optBoolean("pin", false)
                val gap = row.optBoolean("gap", false)
                require(listOf(pin, gap, row.has("tap")).count { it } == 1)
                val tap = if (pin || gap) null else requireNotNull(BrowserCommand.fromKey(row.getString("tap")))
                if (row.has("hold")) holds[requireNotNull(tap)] = requireNotNull(BrowserCommand.fromKey(row.getString("hold")))
                DockSlot(zone, tap, pin)
            }
        }
        val slots = group("navigation", DockZone.NAVIGATION) + group("page", DockZone.PAGE) +
            group("tools", DockZone.TOOLS)
        val preferred = if (json.has("preferred")) requireNotNull(BrowserCommand.fromKey(json.getString("preferred"))) else null
        val overflow = json.optJSONArray("overflow")?.let { a ->
            require(a.length() <= DockLayout.LIMIT + 1)
            List(a.length()) { a.getInt(it) }.toSet()
        }.orEmpty()
        return DockLayout(slots, holds, preferred, overflow)
    }

    private fun dock(layout: DockLayout): JSONObject {
        fun rows(zone: DockZone) = JSONArray(layout.slots.filter { it.zone == zone }.map { slot ->
            val button = slot.command
            when {
                slot.extension -> JSONObject().put("pin", true)
                button == null -> JSONObject().put("gap", true)
                else -> JSONObject().put("tap", button.key).put("hold", layout.holds[button]?.key)
            }
        })
        return JSONObject().put("navigation", rows(DockZone.NAVIGATION)).put("page", rows(DockZone.PAGE))
            .put("tools", rows(DockZone.TOOLS)).put("preferred", layout.preferred?.key)
            .put("overflow", JSONArray(layout.overflow.sorted()))
    }

    fun toolbar(saved: Toolbar): JSONObject {
        val toolbar = saved.compactTablet()
        val rows = toolbar.buttons.map { button ->
            JSONObject().put("tap", button.key).put("hold", toolbar.holds[button]?.key)
                .apply { if (button in toolbar.pageButtons) put("page", true) }
        }
        return JSONObject().put("version", 1).put("buttons", JSONArray(rows))
            .put("order27", true).put("gaps", JSONArray(toolbar.gaps))
            .put("customized", toolbar.customized)
            .apply { if (toolbar.kind == ToolbarKind.PHONE || toolbar.customized) put("dock", dock(toolbar.dock)) }
            .put("menuExtensions", JSONArray(toolbar.menuExtensions))
            .put("hiddenMenuExtensions", JSONArray(toolbar.hiddenMenuExtensions.toList()))
            .put("menuPositions", JSONArray(toolbar.menuPositions))
            .put("overflow", JSONArray(toolbar.overflow.sorted()))
            .put("extensions", JSONArray(toolbar.extensions))
            .put("menu", JSONArray(toolbar.pins.items.map { it.key }))
            .put("menuZones", true)
            .put("menuHeader", JSONArray(toolbar.menuHeader.map(MenuShortcut::key)))
            .put("swipeUp", JSONObject().apply { toolbar.swipes.forEach { (key, action) -> put(key.key, action.key) } })
            .put("autoHide", toolbar.autoHide)
    }
}
