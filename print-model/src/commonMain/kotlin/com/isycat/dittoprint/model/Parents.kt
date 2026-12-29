package com.isycat.dittoprint.model

/** What a parent page is called: "Parent page A" for the first, then B and on. Null where [id] is no parent page. */
fun PrintDocument.parentName(id: String): String? {
    val at = parents.indexOfFirst { it.id == id }
    if (at < 0) return null
    return "Parent page " + if (at < 26) ('A' + at).toString() else "${at + 1}"
}

/** Which pages show the parent page [id], as "Pages 1, 2", "Page 3" or "No pages". */
fun PrintDocument.parentUse(id: String): String {
    val on = pages.mapIndexedNotNull { index, page -> (index + 1).takeIf { page.parent == id } }
    return when (on.size) {
        0 -> "No pages"
        1 -> "Page ${on[0]}"
        else -> "Pages " + on.joinToString(", ")
    }
}

/**
 * The document with a new, empty parent page of the first page's size, and that page. The first parent page of a
 * document shows on every page; a later one shows on none until it is given to pages.
 */
fun PrintDocument.addingParent(): Pair<PrintDocument, Page> {
    val added = pages.first().copy(id = "parent-$nextId", objects = emptyList(), groups = emptyList(), parent = null, guides = Guides())
    val first = parents.isEmpty()
    return copy(parents = parents + added, pages = if (first) pages.map { it.copy(parent = added.id) } else pages, nextId = nextId + 1) to added
}

/** The document with the page [pageId] showing the parent page [parent], or none. */
fun PrintDocument.withParent(pageId: String, parent: String?): PrintDocument =
    copy(pages = pages.map { if (it.id == pageId) it.copy(parent = parent?.takeIf { id -> parents.any { it.id == id } }) else it })

/** The document with every page showing the parent page [parent]. */
fun PrintDocument.withParentOnAll(parent: String): PrintDocument = if (parents.none { it.id == parent }) this else copy(pages = pages.map { it.copy(parent = parent) })

/** The document without the parent page [id]. Pages that showed it show none. */
fun PrintDocument.removingParent(id: String): PrintDocument =
    copy(parents = parents.filterNot { it.id == id }, pages = pages.map { if (it.parent == id) it.copy(parent = null) else it })
