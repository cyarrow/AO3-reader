package io.github.cyarrow.ao3reader.ui.common

import io.github.cyarrow.ao3reader.data.LibraryEntry

/** Binding cloth and the foil stamped on it, as ARGB. */
enum class Cloth(val color: Long, val foil: Long) {
    Wine(0xFF8A2B38, 0xFFEBCF94),
    Teal(0xFF27566A, 0xFFDCE3D8),
    Ochre(0xFFA9661F, 0xFFFBE9C4),
    Forest(0xFF3A6141, 0xFFE6D9A6),
    Navy(0xFF33457D, 0xFFE6D3A0),
    Plum(0xFF694577, 0xFFEBD9E6),
    Rust(0xFFA8472D, 0xFFFBE1BE),
    Olive(0xFF6B692E, 0xFFF1E8BC),
    Slate(0xFF566370, 0xFFE4E8EA),
    Rose(0xFFA84F6A, 0xFFFBE3E3),
    Umber(0xFF654535, 0xFFEACBA0),
    Jade(0xFF2A7566, 0xFFDDEFD9),
}

/** Repeating pattern stamped on the lower part of a cover. */
enum class Motif { Lattice, Rain, Waves, Diamonds, Leaves, Letters, Stars, Bricks }

data class CoverDesign(val cloth: Cloth, val motif: Motif)

/**
 * AO3 works have no cover art, so one is derived from the work's own data: the first fandom picks the
 * cloth (works of one fandom look like a series) and the first ship picks the pattern. Pass AO3's original
 * tag text, not the converted one, so a work looks the same on every screen.
 * [cloths] comes from [assignCloths].
 */
fun coverDesign(
    fandoms: List<String>, relationships: List<String>, authors: List<String>, cloths: Map<String, Cloth> = emptyMap(),
): CoverDesign {
    val fandom = fandoms.firstOrNull().orEmpty()
    val pattern = relationships.firstOrNull() ?: (fandom + authors.firstOrNull().orEmpty())
    return CoverDesign(cloths[key(fandom)] ?: pick(fandom, Cloth.entries), pick(pattern, Motif.entries))
}

/**
 * Gives each fandom in the library its own cloth: its hashed choice, or the next unused one when an earlier
 * fandom has that already. Colors only repeat once there are more fandoms than cloths.
 */
fun assignCloths(entries: Collection<LibraryEntry>): Map<String, Cloth> {
    val taken = LinkedHashMap<String, Cloth>()
    entries.sortedWith(compareBy({ it.addedAt }, { it.workId })).forEach { e ->
        val fandom = e.fandoms.firstOrNull().orEmpty()
        taken.getOrPut(key(fandom)) {
            val first = pick(fandom, Cloth.entries)
            val free = Cloth.entries - taken.values.toSet()
            free.firstOrNull { it >= first } ?: free.firstOrNull() ?: first
        }
    }
    return taken
}

private fun key(name: String) = name.trim().lowercase()

/** String.hashCode is specified, so the choice survives restarts and updates; the multiply spreads similar names. */
private fun <T> pick(name: String, from: List<T>): T =
    from[((key(name).hashCode() * -0x61c88647) ushr 16) % from.size]

/** Cover title size as a fraction of the cover width, smaller for longer titles. Latin letters count as about half a Han character. */
fun coverTitleScale(title: String): Float {
    val length = title.sumOf { if (it.code < 0x2E80) 0.55 else 1.0 }
    return when {
        length <= 8 -> 0.105f
        length <= 16 -> 0.085f
        length <= 30 -> 0.068f
        else -> 0.058f
    }
}
