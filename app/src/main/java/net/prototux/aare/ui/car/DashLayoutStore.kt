package net.prototux.aare.ui.car

import net.prototux.aare.audio.Mix
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.round

/**
 * Identifies a remembered head unit at one negotiated screen size in dp
 * (`CarSession.headUnitName`, `CarRuntime.screenWidthDp`, `CarRuntime.screenHeightDp`).
 * The same car negotiating a different resolution gets a distinct key and falls back to automatic.
 */
internal data class HeadUnitKey(
    val headUnitName: String,
    val widthDp: Int,
    val heightDp: Int,
) {
    /** Compact human-readable identifier, e.g. `"Mazda Connect@1700x640"`. */
    fun displayKey(): String = "${headUnitName.trim()}@${widthDp}x${heightDp}"

    /** Layouts can be kept for it: a named screen with a size, or [SHARED]. */
    val holdsLayouts: Boolean get() = this == SHARED || (headUnitName.isNotBlank() && widthDp > 0 && heightDp > 0)

    companion object {
        /** In place of a car: the layouts of every car without a dashboard of its own. No screen has a name and size like this. */
        val SHARED = HeadUnitKey("", -1, -1)
    }
}

/** One user-saved dashboard layout with a stable [id] and editable [name]. */
internal data class NamedDashLayout(
    val id: String,
    val name: String,
    val root: DashNode,
    /** Starred in the editor: offered by the layout switch (all saved layouts while none is). */
    val favorite: Boolean = false,
    /**
     * Its cards' corner radius in dp (0..[DASH_CORNER_MAX]); null: the theme's, so a layout saved
     * before this draws as it did. A card can have its own ([DashNode.Leaf.cornerDp]).
     */
    val cornerDp: Int? = null,
    /**
     * Hide the app rail while this layout's dashboard shows, on a car with a knob or non-touch
     * screen: its cards and Home (which opens the apps) do the rail's job there, so the cards take
     * its room. Touch-only cars keep the rail, their only way to the apps.
     */
    val hideRail: Boolean = false,
    /** The space between its cards in dp (0..[DASH_GAP_MAX]); null: the theme's gutter. */
    val gapDp: Int? = null,
    /** The space between its cards and the screen's edges (and the rail) in dp (0..[DASH_GAP_MAX]); null: the theme's gutter. */
    val marginDp: Int? = null,
    /** Its cards' background (ARGB, opacity in the alpha); null: the theme's. A card can have its own ([DashNode.Leaf.colorArgb]). */
    val cardColorArgb: Int? = null,
    /** A picture behind its cards ([CardImages] id); null: none. A card can have its own ([DashNode.Leaf.imageId]). */
    val cardImageId: String? = null,
    /**
     * The car screen's density while this layout shows, in dpi ([DASH_DENSITY_MIN]..[DASH_DENSITY_MAX]);
     * null: Auto, what the car reports. A vehicles.json dpi still wins (see [resolveCarDensity]).
     */
    val densityDpi: Int? = null,
)

/**
 * Saved layouts for a single [key]. [activeLayoutId] is null when AARE's automatic layout is
 * selected (or when no saved layout is active); it can also be a theme's layout, which isn't among
 * [layouts] ([isThemeLayoutId]).
 */
internal data class HeadUnitLayouts(
    val key: HeadUnitKey,
    val activeLayoutId: String? = null,
    val layouts: List<NamedDashLayout> = emptyList(),
    /**
     * The dashboard's own area on that screen (the screen minus the rail and margins), as last drawn
     * by the car: the phone's editor draws and checks layouts at this size. 0 = not measured yet.
     */
    val contentWidthDp: Int = 0,
    val contentHeightDp: Int = 0,
    /**
     * The density [contentWidthDp] x [contentHeightDp] are measured at: the car's own (Auto), so a
     * layout with a density of its own is drawn at `content * carDensityDpi / its density`. 0 = unknown.
     */
    val carDensityDpi: Int = 0,
    /** The car has a dashboard of its own, these layouts or the automatic one; else it follows [HeadUnitKey.SHARED]. */
    val own: Boolean = false,
    /**
     * How much of the width the cards take over a map drawn edge to edge, in percent, as set on this screen; 0: as the
     * layout says. A layout the user made keeps its own instead ([DashLayoutStore.setLayoutRoot]).
     */
    val cardsPercent: Int = 0,
) {
    /** The active saved layout, or null when automatic layout is selected. */
    val activeLayout: NamedDashLayout?
        get() = activeLayoutId?.let { id -> layouts.firstOrNull { it.id == id } }
}

/** Why [DashLayoutStore.resolveLayout] picked the returned tree. */
internal enum class DashLayoutSource {
    /** User selected a saved custom layout and it fits the current container. */
    CUSTOM,
    /** Automatic layout was selected (or no layouts saved for this head unit). */
    AUTOMATIC,
    /** A saved layout was selected, but it no longer fits the container's minimum sizes. */
    FALLBACK_TOO_SMALL,
    /** A saved layout was selected, but none of its card ids are known to this build. */
    FALLBACK_UNKNOWN_CARDS,
}

/** Final tree to render plus metadata telling the UI whether a custom layout is active. */
internal data class ResolvedDashLayout(
    val root: DashNode,
    val source: DashLayoutSource,
    val layoutId: String? = null,
)

/**
 * All saved dashboard layouts: those every car shares, under [HeadUnitKey.SHARED], and each remembered head unit's
 * own. [layoutKey] says which of them a car shows. Immutable: every mutation returns a
 * new store ready to persist with [toJson].
 */
internal data class DashLayoutStore(
    val entries: Map<HeadUnitKey, HeadUnitLayouts> = emptyMap(),
    /**
     * The setting holds layouts from a newer app (a backup restored into this one): they read as
     * none, and nothing is saved over them on its own ([rememberContentSize]). Only the user
     * saving a layout in an editor replaces them.
     */
    val fromNewerVersion: Boolean = false,
) {
    /** All remembered head units (including ones with no custom layouts yet), in insertion order. */
    fun knownHeadUnits(): List<HeadUnitKey> = entries.keys.filter { it != HeadUnitKey.SHARED }

    /** Whether the car named [headUnitName] has a dashboard of its own, at whatever screen size. */
    fun hasOwn(headUnitName: String): Boolean = headUnitsByName(headUnitName).any { forHeadUnit(it).own }

    /** Whose layouts [car] shows, and its editor changes: its own, or the shared ones. */
    fun layoutKey(car: HeadUnitKey): HeadUnitKey = if (hasOwn(car.headUnitName)) car else HeadUnitKey.SHARED

    /** Gives the car named [headUnitName] a dashboard of its own, or lets it follow the shared one. Its layouts stay saved either way. */
    fun setOwn(headUnitName: String, own: Boolean): DashLayoutStore =
        copy(entries = entries.mapValues { (key, entry) -> if (key.headUnitName == headUnitName && key != HeadUnitKey.SHARED) entry.copy(own = own) else entry })

    /** Screens with layouts of cars that have no page ([listed]: the names of those that do), as a backup brings back: they'd be out of reach. */
    fun withoutPage(listed: Set<String>): List<HeadUnitKey> =
        knownHeadUnits().filter { it.headUnitName !in listed && forHeadUnit(it).layouts.isNotEmpty() }

    /** The screen to draw the shared layouts for on the phone: the newest of a car that shows them, else of any car. */
    fun sharedScreen(): HeadUnitLayouts? =
        knownHeadUnits().let { all -> all.lastOrNull { !hasOwn(it.headUnitName) } ?: all.lastOrNull() }?.let(::forHeadUnit)

    /** All remembered screen sizes for [headUnitName], in insertion order. */
    fun headUnitsByName(headUnitName: String): List<HeadUnitKey> =
        entries.keys.filter { it.headUnitName == headUnitName }

    /** The saved layouts for [key], or an empty [HeadUnitLayouts] if unknown. */
    fun forHeadUnit(key: HeadUnitKey): HeadUnitLayouts = entries[key] ?: HeadUnitLayouts(key)

    /** Whether any head unit has a chosen (non-automatic) layout. */
    fun hasActiveLayout(): Boolean = entries.values.any { it.activeLayout != null }

    /**
     * Records a head unit's negotiated screen size so the phone app can edit layouts for it later
     * even when not connected and before any custom layout has been saved. No-op if already present
     * or if [key] has a blank name / non-positive dimensions.
     */
    fun rememberHeadUnit(key: HeadUnitKey): DashLayoutStore {
        if (key.headUnitName.isBlank() || key.widthDp <= 0 || key.heightDp <= 0) return this
        if (key in entries) return this
        return copy(entries = entries + (key to HeadUnitLayouts(key)))
    }

    /**
     * Records the dashboard area last drawn for [key] (remembering the head unit too). Returns this
     * store unchanged when nothing changed, so the caller can skip saving.
     */
    fun rememberContentSize(key: HeadUnitKey, widthDp: Int, heightDp: Int, carDensityDpi: Int = 0): DashLayoutStore {
        if (widthDp <= 0 || heightDp <= 0 || fromNewerVersion) return this
        val known = rememberHeadUnit(key)
        val current = known.entries[key] ?: return this
        val dpi = if (carDensityDpi > 0) carDensityDpi else current.carDensityDpi
        if (current.contentWidthDp == widthDp && current.contentHeightDp == heightDp && current.carDensityDpi == dpi) return known
        return known.copy(entries = known.entries + (key to current.copy(contentWidthDp = widthDp, contentHeightDp = heightDp, carDensityDpi = dpi)))
    }

    /** Sets how much of [key]'s screen the cards take over a map drawn edge to edge ([HeadUnitLayouts.cardsPercent]). */
    fun setCardsPercent(key: HeadUnitKey, percent: Int): DashLayoutStore {
        if (fromNewerVersion) return this
        val known = rememberHeadUnit(key)
        val current = known.entries[key] ?: return this
        return if (current.cardsPercent == percent) this else known.copy(entries = known.entries + (key to current.copy(cardsPercent = percent)))
    }

    /** Moves [layoutId]'s cards to the places [root] gives them. */
    fun setLayoutRoot(key: HeadUnitKey, layoutId: String, root: DashNode): DashLayoutStore = editLayout(key, layoutId) { it.copy(root = root) }

    /** Sets [layoutId]'s screen density (null: Auto), clamped to [DASH_DENSITY_MIN]..[DASH_DENSITY_MAX]. */
    fun setLayoutDensity(key: HeadUnitKey, layoutId: String, densityDpi: Int?): DashLayoutStore {
        val current = entries[key] ?: return this
        val dpi = densityDpi?.coerceIn(DASH_DENSITY_MIN, DASH_DENSITY_MAX)
        if (current.layouts.none { it.id == layoutId && it.densityDpi != dpi }) return this
        return copy(entries = entries + (key to current.copy(layouts = current.layouts.map { if (it.id == layoutId) it.copy(densityDpi = dpi) else it })))
    }

    /**
     * Removes every screen size remembered for the car named [headUnitName] (the "Your cars" name)
     * and their saved layouts: what forgetting the car does. This store when there's none.
     */
    fun forgetCar(headUnitName: String): DashLayoutStore =
        entries.filterKeys { it.headUnitName != headUnitName }.let { if (it.size == entries.size) this else copy(entries = it) }

    /** Removes a remembered head unit entry and all of its saved layouts. */
    fun forgetHeadUnit(key: HeadUnitKey): DashLayoutStore =
        if (key in entries) copy(entries = entries - key) else this

    /**
     * Saves or updates [layout] under [key]. When [activate] is true, also makes it the active
     * layout for [key]. A car with a layout saved for it has a dashboard of its own. Ignores keys
     * with blank name or non-positive dimensions ([HeadUnitKey.holdsLayouts]), or blank ids.
     */
    fun saveLayout(
        key: HeadUnitKey,
        layout: NamedDashLayout,
        activate: Boolean = true,
    ): DashLayoutStore {
        if (!key.holdsLayouts || layout.id.isBlank()) return this
        val cleanName = layout.name.trim().ifEmpty { layout.id }
        val cleanLayout = layout.copy(name = cleanName, root = deduplicateLeafIds(normalizeTree(layout.root)))
        val current = forHeadUnit(key)
        val idx = current.layouts.indexOfFirst { it.id == cleanLayout.id }
        val updatedLayouts = if (idx >= 0) {
            current.layouts.toMutableList().apply { set(idx, cleanLayout) }
        } else {
            current.layouts + cleanLayout
        }
        val activeId = if (activate) cleanLayout.id else current.activeLayoutId
        return copy(entries = entries + (key to current.copy(activeLayoutId = activeId, layouts = updatedLayouts, own = key != HeadUnitKey.SHARED)))
    }

    /**
     * Puts back a deleted [layout] at [index], under a new id if its own was given to another since. [wasActive]: the
     * car showed it, and does again unless another one was picked meanwhile.
     */
    fun restoreLayout(key: HeadUnitKey, layout: NamedDashLayout, index: Int, wasActive: Boolean): DashLayoutStore {
        // The shared layouts aren't tied to a screen that may be gone: there is always somewhere to put one back.
        val current = entries[key] ?: if (key == HeadUnitKey.SHARED) HeadUnitLayouts(key) else return this
        val ids = current.layouts.map { it.id }
        val back = if (layout.id in ids) layout.copy(id = nextLayoutId(ids)) else layout
        val layouts = current.layouts.toMutableList().apply { add(index.coerceIn(0, size), back) }
        return copy(entries = entries + (key to current.copy(activeLayoutId = current.activeLayoutId ?: back.id.takeIf { wasActive }, layouts = layouts)))
    }

    /**
     * Deletes [layoutId] from [key]. If it was active, falls back to automatic (`null`). Keeps the
     * remembered head unit and its screen size even when the last custom layout is deleted.
     */
    fun deleteLayout(key: HeadUnitKey, layoutId: String): DashLayoutStore {
        val current = entries[key] ?: return this
        val remaining = current.layouts.filterNot { it.id == layoutId }
        if (remaining.size == current.layouts.size) return this
        val nextActive = current.activeLayoutId?.takeIf { it != layoutId }
        return copy(entries = entries + (key to current.copy(activeLayoutId = nextActive, layouts = remaining)))
    }

    /** Sets whether [layoutId] hides the app rail on the dashboard ([NamedDashLayout.hideRail]). */
    fun setLayoutHideRail(key: HeadUnitKey, layoutId: String, hide: Boolean): DashLayoutStore {
        val current = entries[key] ?: return this
        if (current.layouts.none { it.id == layoutId && it.hideRail != hide }) return this
        return copy(entries = entries + (key to current.copy(layouts = current.layouts.map { if (it.id == layoutId) it.copy(hideRail = hide) else it })))
    }

    /** Sets [layoutId]'s corner radius (null: the theme's), clamped to 0..[DASH_CORNER_MAX]. */
    fun setLayoutCorner(key: HeadUnitKey, layoutId: String, cornerDp: Int?): DashLayoutStore {
        val current = entries[key] ?: return this
        val corner = cornerDp?.let { clampCorner(it, round = false) }
        if (current.layouts.none { it.id == layoutId && it.cornerDp != corner }) return this
        return copy(entries = entries + (key to current.copy(layouts = current.layouts.map { if (it.id == layoutId) it.copy(cornerDp = corner) else it })))
    }

    /** Sets [layoutId]'s gap between cards (null: the theme's), clamped to 0..[DASH_GAP_MAX]. */
    fun setLayoutGap(key: HeadUnitKey, layoutId: String, gapDp: Int?): DashLayoutStore =
        editLayout(key, layoutId) { it.copy(gapDp = gapDp?.coerceIn(0, DASH_GAP_MAX)) }

    /** Sets [layoutId]'s outer margin (null: the theme's), clamped to 0..[DASH_GAP_MAX]. */
    fun setLayoutMargin(key: HeadUnitKey, layoutId: String, marginDp: Int?): DashLayoutStore =
        editLayout(key, layoutId) { it.copy(marginDp = marginDp?.coerceIn(0, DASH_GAP_MAX)) }

    /** Sets [layoutId]'s cards' background (ARGB; null: the theme's). */
    fun setLayoutCardColor(key: HeadUnitKey, layoutId: String, colorArgb: Int?): DashLayoutStore =
        editLayout(key, layoutId) { it.copy(cardColorArgb = colorArgb) }

    /** Sets [layoutId]'s picture behind its cards ([CardImages] id; null: none). */
    fun setLayoutCardImage(key: HeadUnitKey, layoutId: String, imageId: String?): DashLayoutStore =
        if (imageId != null && !validCardImageId(imageId)) this else editLayout(key, layoutId) { it.copy(cardImageId = imageId) }

    /** Every picture a saved layout uses, so the others can be deleted ([CardImages.prune]). */
    fun imageIds(): Set<String> = entries.values.flatMap { e ->
        e.layouts.flatMap { l -> listOfNotNull(l.cardImageId) + l.root.leaves().mapNotNull { it.imageId } }
    }.toSet()

    private fun editLayout(key: HeadUnitKey, layoutId: String, change: (NamedDashLayout) -> NamedDashLayout): DashLayoutStore {
        val current = entries[key] ?: return this
        val layouts = current.layouts.map { if (it.id == layoutId) change(it) else it }
        if (layouts == current.layouts) return this
        return copy(entries = entries + (key to current.copy(layouts = layouts)))
    }

    /** Renames [layoutId] under [key]; no-op if [newName] is blank or the layout doesn't exist. */
    fun renameLayout(key: HeadUnitKey, layoutId: String, newName: String): DashLayoutStore {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return this
        val current = entries[key] ?: return this
        if (current.layouts.none { it.id == layoutId }) return this
        val updated = current.layouts.map { if (it.id == layoutId) it.copy(name = trimmed) else it }
        return copy(entries = entries + (key to current.copy(layouts = updated)))
    }

    /**
     * The layout after [currentId] for [key], cycling through Automatic (null) and the saved layouts
     * in order: what the quick switch's "Next layout" and the editor's layout button pick. Null with
     * no saved layout.
     */
    fun layoutAfter(key: HeadUnitKey, currentId: String?): String? {
        val choices = listOf<String?>(null) + forHeadUnit(key).layouts.map { it.id }
        val i = choices.indexOf(currentId).coerceAtLeast(0)
        return choices[(i + 1) % choices.size]
    }

    /** Stars [layoutId] for [key] (or takes the star off), for Home's layout picker. */
    fun setFavorite(key: HeadUnitKey, layoutId: String, favorite: Boolean): DashLayoutStore {
        val current = entries[key] ?: return this
        if (current.layouts.none { it.id == layoutId }) return this
        return copy(entries = entries + (key to current.copy(layouts = current.layouts.map { if (it.id == layoutId) it.copy(favorite = favorite) else it })))
    }

    /**
     * Moves [layoutId] [by] places in [key]'s list (negative: up), stopping at either end. The list's
     * order is the car's too: its layout switch and "Next layout" go through it ([layoutAfter]).
     */
    fun moveLayout(key: HeadUnitKey, layoutId: String, by: Int): DashLayoutStore {
        val current = entries[key] ?: return this
        val from = current.layouts.indexOfFirst { it.id == layoutId }
        if (from < 0) return this
        val to = (from + by).coerceIn(0, current.layouts.lastIndex)
        if (to == from) return this
        val layouts = current.layouts.toMutableList().apply { add(to, removeAt(from)) }
        return copy(entries = entries + (key to current.copy(layouts = layouts)))
    }

    /**
     * Copies [layout] of head unit [from] to [to] (the same or another remembered one) as a new, unstarred
     * layout named [name], made active there. Its screen density was picked for [from]'s screen, so a
     * copy on another one starts at Auto. Returns the store and the copy's id, or null when [to] can't
     * hold layouts (see [saveLayout]).
     */
    fun copyLayout(layout: NamedDashLayout, from: HeadUnitKey, to: HeadUnitKey, name: String): Pair<DashLayoutStore, String>? {
        val id = nextLayoutId(forHeadUnit(to).layouts.map { it.id })
        val density = layout.densityDpi.takeIf { to == from }
        val next = saveLayout(to, layout.copy(id = id, name = name, favorite = false, densityDpi = density), activate = true)
        return if (next === this) null else next to id
    }

    /**
     * Picks the active layout for [key]. Pass `null` to switch back to AARE's automatic layout.
     * Passing an unknown [layoutId] leaves the store unchanged. One of a theme's ([isThemeLayoutId]) is only
     * remembered by its id: with a theme that has none by that name, it is the automatic one.
     */
    fun selectLayout(key: HeadUnitKey, layoutId: String?): DashLayoutStore {
        val ofTheme = isThemeLayoutId(layoutId)
        // Every car shares the one pick, also before the first shared layout is saved.
        val current = entries[key] ?: if (ofTheme && key == HeadUnitKey.SHARED) HeadUnitLayouts(key) else return this
        if (layoutId != null && !ofTheme && current.layouts.none { it.id == layoutId }) return this
        return copy(entries = entries + (key to current.copy(activeLayoutId = layoutId)))
    }

    /**
     * Resolves the tree to render for [key] inside `[containerWidthDp] x [containerHeightDp]`.
     *
     * Falls back to [defaultDashLayout] when no custom layout is active, when the saved layout
     * fails [fits] (e.g. after a screen-size or rail change), or when none of the saved layout's
     * card ids are recognized by [isKnownCard]. Unknown card ids inside an otherwise known layout
     * are collapsed cleanly when [emptyPolicy] is [EmptyCardPolicy.COLLAPSE].
     */
    fun resolveLayout(
        key: HeadUnitKey,
        containerWidthDp: Float,
        containerHeightDp: Float,
        gutterDp: Float = DEFAULT_GUTTER_DP,
        minSizes: DashMinSizes = DEFAULT_MIN_SIZES,
        cardOrder: List<String> = DashCard.DEFAULT.map { it.id },
        isVisible: (String) -> Boolean = { true },
        isKnownCard: (String) -> Boolean = { true },
        emptyPolicy: EmptyCardPolicy = EmptyCardPolicy.COLLAPSE,
        mapBig: Boolean = false,
        /** This one instead of [key]'s active layout: a theme's, which isn't among the saved ones. */
        layout: NamedDashLayout? = null,
    ): ResolvedDashLayout {
        fun automatic(source: DashLayoutSource) = ResolvedDashLayout(
            root = defaultDashLayout(containerWidthDp, containerHeightDp, gutterDp, cardOrder, isVisible, mapBig = mapBig),
            source = source,
        )
        val saved = layout ?: entries[key]?.activeLayout ?: return automatic(DashLayoutSource.AUTOMATIC)
        val leaves = saved.root.leaves()
        if (leaves.none { it.cards.any(isKnownCard) }) {
            return automatic(DashLayoutSource.FALLBACK_UNKNOWN_CARDS)
        }
        val knownTree = if (leaves.all { it.cards.all(isKnownCard) }) {
            saved.root
        } else {
            resolveEmptyCards(keepCards(saved.root, isKnownCard), isKnownCard, EmptyCardPolicy.COLLAPSE)
        }
        // Checked at the layout's own Gap and Border, the room its cards are laid out in.
        val spacing = dashSpacing(saved.gapDp, saved.marginDp, gutterDp)
        if (!fits(knownTree, spacing.width(containerWidthDp), spacing.height(containerHeightDp), spacing.gapDp, minSizes)) {
            return automatic(DashLayoutSource.FALLBACK_TOO_SMALL)
        }
        val displayTree = resolveEmptyCards(knownTree, isVisible, emptyPolicy)
        return ResolvedDashLayout(
            root = displayTree,
            source = DashLayoutSource.CUSTOM,
            layoutId = saved.id,
        )
    }

    /** Serializes the store into a compact versioned JSON string. */
    fun toJson(): String {
        val hus = JSONArray()
        for ((key, entry) in entries) {
            if (key == HeadUnitKey.SHARED || !key.holdsLayouts) continue
            val huObj = JSONObject()
                .put("hu", key.headUnitName)
                .put("w", key.widthDp)
                .put("h", key.heightDp)
            if (entry.own) huObj.put("own", true)
            if (entry.contentWidthDp > 0 && entry.contentHeightDp > 0) huObj.put("cw", entry.contentWidthDp).put("ch", entry.contentHeightDp)
            if (entry.carDensityDpi > 0) huObj.put("dpi", entry.carDensityDpi)
            if (entry.cardsPercent > 0) huObj.put("cards", entry.cardsPercent)
            hus.put(putLayouts(huObj, entry))
        }
        return JSONObject()
            .put("v", FORMAT_VERSION)
            // Always there, also empty: it says that each car's "own" was settled ([withOwnDashboards]).
            .put(SHARED_LAYOUTS, putLayouts(JSONObject(), forHeadUnit(HeadUnitKey.SHARED)))
            .put("hus", hus)
            .toString()
    }

    companion object {
        internal const val FORMAT_VERSION = 1
        private const val SHARED_LAYOUTS = "shared"
        private const val MAX_TREE_DEPTH = 32
        private const val MAX_WEIGHT = 1_000_000f

        /**
         * Parses a JSON string produced by [toJson]. Never throws: garbage, corrupt entries, and
         * newer unsupported format versions degrade safely (returning an empty store or skipping
         * only the corrupt entries). Unknown card ids are preserved intact.
         */
        fun fromJson(raw: String?): DashLayoutStore {
            if (raw.isNullOrBlank()) return DashLayoutStore()
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return DashLayoutStore()
            val version = root.optInt("v", -1)
            if (version > FORMAT_VERSION) return DashLayoutStore(fromNewerVersion = true)
            if (version != FORMAT_VERSION) return DashLayoutStore()
            val hus = root.optJSONArray("hus") ?: return DashLayoutStore()

            val entries = LinkedHashMap<HeadUnitKey, HeadUnitLayouts>()
            root.optJSONObject(SHARED_LAYOUTS)?.let { shared ->
                val layouts = decodeLayouts(shared.optJSONArray("layouts"))
                val active = activeIn(shared, layouts)
                if (layouts.isNotEmpty() || active != null) entries[HeadUnitKey.SHARED] = HeadUnitLayouts(HeadUnitKey.SHARED, active, layouts)
            }
            for (i in 0 until hus.length()) {
                val huObj = hus.optJSONObject(i) ?: continue
                val huName = huObj.optNonBlankString("hu") ?: continue
                val w = huObj.optPositiveInt("w") ?: continue
                val h = huObj.optPositiveInt("h") ?: continue
                val layouts = decodeLayouts(huObj.optJSONArray("layouts") ?: continue)
                val key = HeadUnitKey(huName, w, h)
                entries[key] = HeadUnitLayouts(key, activeIn(huObj, layouts), layouts,
                    contentWidthDp = huObj.optPositiveInt("cw") ?: 0, contentHeightDp = huObj.optPositiveInt("ch") ?: 0,
                    carDensityDpi = huObj.optInt("dpi", 0).coerceAtLeast(0), own = huObj.optBoolean("own", false),
                    cardsPercent = huObj.optInt("cards", 0).coerceIn(0, 100))
            }
            return DashLayoutStore(entries)
        }

        /**
         * Layouts saved ([raw]) when one switch for every car said whether they show ([custom], null: never touched,
         * then they do once a car has one in use): each car with layouts now has a dashboard of its own, and shows what
         * it showed. The other cars had the automatic one, which is what the shared one starts as. Null when there is
         * nothing to settle, or nothing this AARE can read.
         */
        fun withOwnDashboards(raw: String?, custom: Boolean?): DashLayoutStore? {
            if (raw == null || runCatching { JSONObject(raw).has(SHARED_LAYOUTS) }.getOrDefault(true)) return null
            val store = fromJson(raw)
            if (store.entries.isEmpty()) return null
            val shown = custom ?: store.hasActiveLayout()
            return store.copy(entries = store.entries.mapValues { (_, entry) ->
                entry.copy(own = entry.layouts.isNotEmpty(), activeLayoutId = entry.activeLayoutId.takeIf { shown })
            })
        }

        /** Writes [entry]'s layouts, and which of them is in use, into [into]. */
        private fun putLayouts(into: JSONObject, entry: HeadUnitLayouts): JSONObject {
            val layoutsJson = JSONArray()
            for (layout in entry.layouts) {
                layoutsJson.put(
                    JSONObject()
                        .put("id", layout.id)
                        .put("name", layout.name)
                        .put("root", encodeNode(layout.root))
                        .apply { if (layout.favorite) put("fav", true) }
                        .apply { layout.cornerDp?.let { put("r", it) } }
                        .apply { if (layout.hideRail) put("norail", true) }
                        .apply { layout.gapDp?.let { put("gap", it) } }
                        .apply { layout.marginDp?.let { put("margin", it) } }
                        .apply { layout.cardColorArgb?.let { put("bg", encodeColor(it)) } }
                        .apply { layout.cardImageId?.let { put("img", it) } }
                        .apply { layout.densityDpi?.let { put("dpi", it) } },
                )
            }
            into.put("layouts", layoutsJson)
            entry.activeLayoutId?.takeIf { entry.activeLayout != null || isThemeLayoutId(it) }?.let { into.put("active", it) }
            return into
        }

        /** Every layout of [array] that can be read; one that can't doesn't take the others with it. */
        private fun decodeLayouts(array: JSONArray?): List<NamedDashLayout> {
            val seenIds = HashSet<String>()
            val layouts = ArrayList<NamedDashLayout>()
            for (j in 0 until (array?.length() ?: 0)) {
                val lObj = array?.optJSONObject(j) ?: continue
                val id = lObj.optNonBlankString("id") ?: continue
                if (!seenIds.add(id)) continue
                val name = lObj.optNonBlankString("name") ?: id
                val nodeObj = lObj.optJSONObject("root") ?: continue
                val parsedNode = decodeNode(nodeObj, depth = 0) ?: continue
                layouts.add(NamedDashLayout(id, name, deduplicateLeafIds(normalizeTree(parsedNode)), favorite = lObj.optBoolean("fav", false),
                    cornerDp = (lObj.opt("r") as? Number)?.toInt()?.let { clampCorner(it, round = false) },
                    hideRail = lObj.optBoolean("norail", false),
                    gapDp = (lObj.opt("gap") as? Number)?.toInt()?.coerceIn(0, DASH_GAP_MAX),
                    marginDp = (lObj.opt("margin") as? Number)?.toInt()?.coerceIn(0, DASH_GAP_MAX),
                    cardColorArgb = decodeColor(lObj.opt("bg")),
                    cardImageId = lObj.optNonBlankString("img")?.takeIf(::validCardImageId),
                    densityDpi = lObj.optInt("dpi", 0).takeIf { it > 0 }?.coerceIn(DASH_DENSITY_MIN, DASH_DENSITY_MAX)))
            }
            return layouts
        }

        /** The layout in use that [from] names, if it is one of [layouts] or a theme's. */
        private fun activeIn(from: JSONObject, layouts: List<NamedDashLayout>): String? =
            from.optNonBlankString("active")?.takeIf { id -> isThemeLayoutId(id) || layouts.any { it.id == id } }

        private fun encodeNode(node: DashNode): JSONObject = when (node) {
            is DashNode.Leaf -> JSONObject()
                .put("t", "l")
                .put("id", node.id)
                .put("c", node.cardId)
                .apply { if (node.hideWhenEmpty) put("hide", 1) }
                .apply { node.cornerDp?.let { put("r", if (it == DASH_CORNER_ROUND) "round" else it) } }
                .apply { node.colorArgb?.let { put("bg", encodeColor(it)) } }
                .apply { if (node.showArt) put("art", 1) }
                .apply { if (node.artOpacity != DEFAULT_ART_OPACITY) put("artA", node.artOpacity) }
                .apply { node.imageId?.let { put("img", it) } }
                .apply { when (node.channel) { Mix.LEFT -> put("ch", "l"); Mix.RIGHT -> put("ch", "r"); Mix.MONO -> Unit } }
                .apply { node.barColors?.let { put("bars", it) } }
                .apply { node.borderArgb?.let { if (node.borderDp > 0) { put("bd", encodeColor(it)); put("bdW", node.borderDp) } } }
                .apply { if (node.padDp > 0) put("pad", node.padDp) }
                // An AARE from before shared slots shows the first card alone.
                .apply { if (node.more.isNotEmpty()) put("more", JSONArray(node.more)) }
                .apply { if (node.rotateSeconds > 0) put("rot", node.rotateSeconds) }
            is DashNode.Split -> {
                val weights = JSONArray()
                for (w in node.weights) {
                    val rounded = (round(w.toDouble() * 100_000.0) / 100_000.0).coerceAtLeast(0.00001)
                    weights.put(rounded)
                }
                val children = JSONArray()
                for (child in node.children) children.put(encodeNode(child))
                JSONObject()
                    .put("t", if (node.axis == SplitAxis.HORIZONTAL) "h" else "v")
                    .put("w", weights)
                    .put("c", children)
            }
        }

        private fun decodeNode(obj: JSONObject, depth: Int): DashNode? {
            if (depth > MAX_TREE_DEPTH) return null
            return when (obj.optNonBlankString("t")) {
                "l" -> {
                    val cardId = obj.optNonBlankString("c") ?: return null
                    val id = obj.optNonBlankString("id") ?: cardId
                    val hide = when (val v = obj.opt("hide")) {
                        is Boolean -> v
                        is Number -> v.toInt() != 0
                        else -> false
                    }
                    val corner = when (val v = obj.opt("r")) {
                        "round" -> DASH_CORNER_ROUND
                        is Number -> clampCorner(v.toInt(), round = false)
                        else -> null
                    }
                    val borderColor = decodeColor(obj.opt("bd"))
                    val borderWidth = if (borderColor == null) 0 else clampCardBorder(obj.optInt("bdW", 0))
                    DashNode.Leaf(
                        id = id,
                        cardId = cardId,
                        hideWhenEmpty = hide,
                        cornerDp = corner,
                        colorArgb = decodeColor(obj.opt("bg")),
                        showArt = obj.optInt("art", 0) != 0,
                        artOpacity = clampArtOpacity(obj.optInt("artA", DEFAULT_ART_OPACITY)),
                        imageId = obj.optNonBlankString("img")?.takeIf(::validCardImageId),
                        channel = when (obj.optString("ch")) { "l" -> Mix.LEFT; "r" -> Mix.RIGHT; else -> Mix.MONO },
                        barColors = obj.optNonBlankString("bars")?.takeIf(::validBarColors),
                        padDp = clampCardPad(obj.optInt("pad", 0)),
                        borderArgb = borderColor?.takeIf { borderWidth > 0 },
                        borderDp = borderWidth,
                    ).withCards(
                        listOf(cardId) + (obj.optJSONArray("more")?.let { a -> (0 until a.length()).mapNotNull { a.opt(it) as? String } }).orEmpty(),
                        rotateSeconds = obj.optInt("rot", 0),
                    )
                }
                "h", "v" -> {
                    val axis = if (obj.optString("t") == "h") SplitAxis.HORIZONTAL else SplitAxis.VERTICAL
                    val cArr = obj.optJSONArray("c") ?: return null
                    val wArr = obj.optJSONArray("w") ?: return null
                    if (cArr.length() != wArr.length() || cArr.length() == 0) return null
                    val children = ArrayList<DashNode>(cArr.length())
                    val weights = ArrayList<Float>(wArr.length())
                    for (i in 0 until cArr.length()) {
                        val cObj = cArr.optJSONObject(i) ?: return null
                        val child = decodeNode(cObj, depth + 1) ?: return null
                        val w = (wArr.opt(i) as? Number)?.toFloat() ?: return null
                        // Weights are shares; a huge one would make the sum infinite and the sizes NaN.
                        if (!w.isFinite() || w <= 0f || w > MAX_WEIGHT) return null
                        children.add(child)
                        weights.add(w)
                    }
                    when (children.size) {
                        1 -> children[0]
                        else -> DashNode.Split(axis, children, weights)
                    }
                }
                else -> null
            }
        }

        private fun JSONObject.optNonBlankString(key: String): String? =
            (opt(key) as? String)?.takeIf { it.isNotBlank() }

        private fun JSONObject.optPositiveInt(key: String): Int? =
            (opt(key) as? Number)?.toInt()?.takeIf { it > 0 }
    }
}

/** Each slot with only the cards [keep] takes; one with none of them stays as it is, for [resolveEmptyCards] to drop. */
private fun keepCards(node: DashNode, keep: (String) -> Boolean): DashNode = when (node) {
    is DashNode.Leaf -> node.withCards(node.cards.filter(keep))
    is DashNode.Split -> node.copy(children = node.children.map { keepCards(it, keep) })
}

/** Ensures every leaf in [root] has a unique id so Compose `key(leaf.id)` never collides. */
private fun deduplicateLeafIds(root: DashNode): DashNode {
    val used = HashSet<String>()
    fun walk(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> {
            val id = if (used.add(node.id)) {
                node.id
            } else {
                val unique = nextUniqueLeafId(node.id, used)
                used.add(unique)
                unique
            }
            if (id == node.id) node else node.copy(id = id)
        }
        is DashNode.Split -> node.copy(children = node.children.map(::walk))
    }
    return walk(root)
}

/** Picks the first unused numbered layout name (`"Layout 1"`, `"Layout 2"`, …). */
internal fun nextLayoutName(existingNames: Collection<String>, format: (Int) -> String): String {
    val taken = existingNames.toSet()
    var n = 1
    while (format(n) in taken) n++
    return format(n)
}

/** Picks a unique stable layout id not currently in [existingIds]. */
internal fun nextLayoutId(existingIds: Collection<String>): String {
    val taken = existingIds.toSet()
    var n = 1
    while ("l$n" in taken) n++
    return "l$n"
}

/** A layout's screen density: the range and step of its control, in dpi. */
internal const val DASH_DENSITY_MIN = 100
internal const val DASH_DENSITY_MAX = 320
internal const val DASH_DENSITY_STEP = 10

/**
 * The car screen's density: a vehicles.json fix for this car first (an explicit per-car repair),
 * then the shown layout's own density, then what the car reports (or AARE's default for it).
 */
internal fun resolveCarDensity(vehicleDpi: Int?, layoutDpi: Int?, carDpi: Int): Int = vehicleDpi ?: layoutDpi ?: carDpi

/**
 * The density the car UI is drawn with: the display's own ([base]), untouched, unless the layout
 * shown has another than the car ([drawnDpi], [carDpi]; 0: not known yet).
 */
internal fun drawnDensity(base: Float, carDpi: Int, drawnDpi: Int): Float = if (drawnDpi <= 0 || drawnDpi == carDpi) base else drawnDpi / 160f

/**
 * The dashboard area a layout is drawn in, in dp, at its own density: the area measured at the
 * car's density, scaled. Unknown densities: as measured.
 */
internal fun contentSizeAt(widthDp: Float, heightDp: Float, carDensityDpi: Int, layoutDensityDpi: Int?): Pair<Float, Float> {
    if (layoutDensityDpi == null || carDensityDpi <= 0) return widthDp to heightDp
    val k = carDensityDpi.toFloat() / layoutDensityDpi
    return widthDp * k to heightDp * k
}

/** Ids of the ready-made layouts, so that one a car already has isn't offered again. */
internal const val STARTER_COMMUTE = "starter-commute"
internal const val STARTER_MUSIC_FIRST = "starter-music-first"

/**
 * The ready-made layouts, which the layout editors offer: Commute, map first (the map big, music
 * under it, the next event and the phone beside) and Music first (music big, the map and the next
 * event in the middle, the weather at the side).
 */
internal fun starterDashLayouts(commuteName: String, musicFirstName: String): List<NamedDashLayout> = listOf(
    NamedDashLayout(STARTER_COMMUTE, commuteName, DashNode.Split(SplitAxis.HORIZONTAL, listOf(
        DashNode.Split(SplitAxis.VERTICAL, listOf(DashNode.Leaf("cm-map", DashCard.MAP.id), DashNode.Leaf("cm-media", DashCard.MEDIA.id)), listOf(0.62f, 0.38f)),
        DashNode.Split(SplitAxis.VERTICAL, listOf(DashNode.Leaf("cm-calendar", DashCard.CALENDAR.id, hideWhenEmpty = true), DashNode.Leaf("cm-phone", DashCard.PHONE.id)), listOf(0.5f, 0.5f)),
    ), listOf(0.58f, 0.42f))),
    NamedDashLayout(STARTER_MUSIC_FIRST, musicFirstName, DashNode.Split(SplitAxis.HORIZONTAL, listOf(
        DashNode.Leaf("uf-media", DashCard.MEDIA.id),
        DashNode.Split(SplitAxis.VERTICAL, listOf(DashNode.Leaf("uf-map", DashCard.MAP.id), DashNode.Leaf("uf-calendar", DashCard.CALENDAR.id, hideWhenEmpty = true)), listOf(0.55f, 0.45f)),
        DashNode.Leaf("uf-weather", DashCard.WEATHER.id),
    ), listOf(0.42f, 0.34f, 0.24f))),
)

/** Those of [starters] to offer in an editor: the ones [layouts] doesn't have, if they fit a dashboard of [widthDp] x [heightDp]. */
internal fun offeredStarters(starters: List<NamedDashLayout>, layouts: List<NamedDashLayout>, widthDp: Float, heightDp: Float): List<NamedDashLayout> =
    starters.filter { s -> layouts.none { it.id == s.id } && fits(s.root, widthDp, heightDp, DEFAULT_GUTTER_DP, DEFAULT_MIN_SIZES) }
