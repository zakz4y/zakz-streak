package com.zakz.streak

private val usernamePattern = Regex("[a-z0-9._]{1,24}")
internal fun String.isUsername() = matches(usernamePattern) && !endsWith('.')

internal val Friend.validIdentity: Boolean
    get() = if (isGroup) {
        displayName.isNotBlank() && displayName.length <= 100 && !displayName.startsWith('@') &&
            displayName.asGroupKey() == key
    } else key.isUsername()

internal val Friend.canChoose get() = validIdentity && !missing
internal val Friend.identity get() = if (isGroup) displayName else "@$key"

internal enum class RecipientFilter { ALL, SELECTED, CHECK }

internal fun List<Friend>.matching(query: String, filter: RecipientFilter): List<Friend> {
    val term = query.trim()
    return filter { row ->
        val include = when (filter) {
            RecipientFilter.ALL -> true
            RecipientFilter.SELECTED -> row.selected
            RecipientFilter.CHECK -> !row.canChoose
        }
        include && (term.isEmpty() ||
            row.username?.contains(term.removePrefix("@"), ignoreCase = true) == true ||
            row.displayName.contains(term, ignoreCase = true))
    }
}

// The source is one of the recipients. Count it once, even when reviewing a group.
internal data class RecipientSelection(val contacts: List<Friend>) {
    val selected = contacts.filter { it.selected }
    val source = selected.singleOrNull { it.isSource }
    val needsCheck = selected.filterNot { it.canChoose }
    val ready = source != null && needsCheck.isEmpty()

    fun unmatched(scanned: List<Friend>): List<Friend> {
        val seen = scanned.mapTo(hashSetOf()) { it.key }
        return selected.filterNot { it.key in seen }
    }
}

// Keep choices by stable local key. A limited scan only tells us what appeared
// within that scan. Stopped or inconclusive scans cannot flag absent contacts.
internal fun mergeScan(
    stored: List<Friend>,
    scanned: List<Friend>,
    replace: Boolean,
    compareInbox: Boolean,
): List<Friend> {
    require(scanned.isNotEmpty() && scanned.all { it.validIdentity })
    val previous = stored.associateBy { it.key }
    val incoming = scanned.associateBy { it.key }
    val updates = incoming.values.map { row ->
        val old = previous[row.key]
        row.copy(selected = old?.selected == true, isSource = old?.selected == true && old.isSource, missing = false)
    }
    if (replace || !compareInbox) return updates
    return updates + stored.filter { !it.missing && it.key !in incoming }.map { it.copy(missing = true) }
}
