package net.prototux.aare.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import net.prototux.aare.R
import net.prototux.aare.ui.theme.LayoutScreen
import net.prototux.aare.ui.theme.ThemeLayout
import net.prototux.aare.ui.theme.themeLayoutsFor

/** In front of the ids of a theme's layouts: one can be picked and remembered, without being among the saved ones. */
private const val THEME_LAYOUT = "theme:"

internal fun themeLayoutId(name: String): String = THEME_LAYOUT + name

internal fun isThemeLayoutId(id: String?): Boolean = id != null && id.length > THEME_LAYOUT.length && id.startsWith(THEME_LAYOUT)

/** Those of a theme's [layouts] for a screen that is [screen], as the dashboard draws them; one that can't be cut is left out. */
internal fun themeDashLayouts(layouts: List<ThemeLayout>, screen: LayoutScreen): List<NamedDashLayout> =
    themeLayoutsFor(layouts, screen).mapNotNull { l -> cutIntoCards(l.cards).root?.let { NamedDashLayout(themeLayoutId(l.name), l.name, it) } }

/** The last theme's layouts, cut once: the bar and every card ask for them as they are drawn. */
private class CutLayouts(val layouts: List<ThemeLayout>, val screen: LayoutScreen, val cut: List<NamedDashLayout>)

@Volatile private var lastCut: CutLayouts? = null

/** What this car's screen is among them; an ordinary one until its size is known. */
internal val CarUiState.layoutScreen: LayoutScreen
    get() = if (screenWidthDp <= 0 || screenHeightDp <= 0) LayoutScreen.ANY else LayoutScreen.of(screenWidthDp.toFloat(), screenHeightDp.toFloat())

/** The layouts the theme brings for this screen; none for most themes. */
internal val CarUiState.themeDashLayouts: List<NamedDashLayout>
    get() {
        val layouts = theme.layouts.ifEmpty { return emptyList() }
        val screen = layoutScreen
        lastCut?.let { if (it.layouts === layouts && it.screen == screen) return it.cut }
        return themeDashLayouts(layouts, screen).also { lastCut = CutLayouts(layouts, screen, it) }
    }

/**
 * The theme's layout in use: the one picked in this car, else its first. Null with a theme that brings none, or while
 * the user's own shows. The classic layout has no dashboard for the user's own, so there only the theme's count.
 */
internal fun CarUiState.themeLayoutInUse(): NamedDashLayout? {
    if (layout != CarLayout.CLASSIC && shownDashLayout != null) return null
    val offered = themeDashLayouts.ifEmpty { return null }
    val picked = layoutKey?.let { dashLayouts.forHeadUnit(it).activeLayoutId }
    return offered.firstOrNull { it.id == picked } ?: offered.first()
}

/** The layout that says where the cards go: the user's, else the theme's, else null for the automatic one. */
internal fun CarUiState.dashLayoutInUse(): NamedDashLayout? =
    themeLayoutInUse() ?: shownDashLayout.takeIf { layout != CarLayout.CLASSIC }

/** The layout with this id, the user's or the theme's; null for the automatic one. */
internal fun CarUiState.dashLayoutById(id: String?): NamedDashLayout? =
    if (id == null) null else (savedDashLayouts() + themeDashLayouts).firstOrNull { it.id == id }

/** What the car calls [layout] (null: the automatic one). */
@Composable
internal fun dashLayoutTitle(state: CarUiState, layout: NamedDashLayout?): String {
    if (layout == null) return stringResource(R.string.dash_layout_automatic)
    val res = if (isThemeLayoutId(layout.id)) state.theme.layouts.firstOrNull { it.name == layout.name }?.nameRes ?: 0 else 0
    return if (res != 0) stringResource(res) else layout.name
}
