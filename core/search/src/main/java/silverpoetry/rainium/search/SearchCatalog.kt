package silverpoetry.rainium.search

import java.util.UUID

enum class SearchScope { GLOBAL, HOME }

data class SearchCatalog(
    val engines: List<Engine> = Engine.defaults,
    val global: String = "google",
    val home: String? = null,
    val onlineSuggestions: Boolean = false,
) {
    init {
        require(engines.size <= 128 && engines.containsAll(Engine.defaults))
        require(engines.distinctBy { it.id }.size == engines.size)
        require(engines.distinctBy { it.name.lowercase() }.size == engines.size)
        require(engines.distinctBy { it.template }.size == engines.size)
        require(engines.any { it.id == global } && (home == null || engines.any { it.id == home }))
    }

    fun selected(scope: SearchScope): Engine {
        val id = if (scope == SearchScope.HOME) home ?: global else global
        return engines.first { it.id == id }
    }

    fun select(scope: SearchScope, id: String?) = when (scope) {
        SearchScope.HOME -> copy(home = id)
        SearchScope.GLOBAL -> copy(global = requireNotNull(id))
    }

    fun put(id: String?, name: String, template: String): SearchCatalog {
        val item = Engine(id ?: UUID.randomUUID().toString(), name.trim(), template.trim())
        require(!item.builtIn)
        if (id == null) return copy(engines = engines + item)
        require(engines.any { it.id == id })
        return copy(engines = engines.map { if (it.id == id) item else it })
    }

    fun remove(id: String): SearchCatalog {
        require(engines.any { it.id == id && !it.builtIn })
        val remaining = engines.filterNot { it.id == id }
        return copy(
            engines = remaining,
            global = if (global == id) remaining.first().id else global,
            home = home?.takeUnless { it == id },
        )
    }

    fun move(id: String, to: Int): SearchCatalog {
        val items = engines.toMutableList()
        val from = items.indexOfFirst { it.id == id }
        require(from >= 0 && to in items.indices)
        items.add(to, items.removeAt(from))
        return copy(engines = items)
    }
}

interface CatalogStore {
    fun read(): SearchCatalog
    fun write(catalog: SearchCatalog)
}
