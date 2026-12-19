package moe.boundless.desktop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import org.koin.core.Koin
import org.koin.core.parameter.ParametersDefinition
import kotlin.reflect.KClass

/** The state holders of the window, kept for as long as the window lives so a screen that leaves and returns finds its state. */
internal class ScreenHolders : AutoCloseable {
    private val store = ViewModelStore()

    // Holders that exist once per title, each in a store of its own so the oldest can be cleared alone. Main thread only.
    private val titleStores = LinkedHashMap<String, ViewModelStore>()

    /** The holder stored under [key], made by [create] the first time. */
    fun <T : ViewModel> of(
        type: KClass<T>,
        key: String,
        create: () -> T,
    ): T = ViewModelProvider.create(store, viewModelFactory { addInitializer(type) { create() } })[key, type]

    /**
     * Like [of], for a holder that exists once per title. The [MAX_TITLE_HOLDERS] newest stay, and a title opened after that
     * clears the oldest, so paging through many titles never leaves a crowd of holders watching the database for pages nobody sees.
     * A page that comes back after it was cleared simply starts again.
     */
    fun <T : ViewModel> ofTitle(
        type: KClass<T>,
        key: String,
        create: () -> T,
    ): T {
        val own = titleStores.remove(key) ?: ViewModelStore()
        titleStores[key] = own
        while (titleStores.size > MAX_TITLE_HOLDERS) {
            val oldest = titleStores.keys.first()
            titleStores.remove(oldest)?.clear()
        }
        return ViewModelProvider.create(own, viewModelFactory { addInitializer(type) { create() } })[key, type]
    }

    override fun close() {
        store.clear()
        titleStores.values.forEach { it.clear() }
        titleStores.clear()
    }

    private companion object {
        const val MAX_TITLE_HOLDERS = 12
    }
}

internal val LocalHolders = staticCompositionLocalOf<ScreenHolders> { error("The window provides no state holders.") }

internal val LocalKoin = staticCompositionLocalOf<Koin> { error("The window provides no object graph.") }

/** The object graph where a part may be absent: null in a page drawn without a window, as the tests of a single page do. */
internal val LocalKoinOrNull = staticCompositionLocalOf<Koin?> { null }

/** The state holder of type [T] from the graph, one per [key] for the life of the window. */
@Composable
internal inline fun <reified T : ViewModel> rememberHolder(
    key: String = T::class.java.name,
    noinline parameters: ParametersDefinition? = null,
): T {
    val holders = LocalHolders.current
    val koin = LocalKoin.current
    return remember(holders, koin, key) { holders.of(T::class, key) { koin.get<T>(parameters = parameters) } }
}

/** The state holder of a title page: one per [key], and only the newest few are kept (see [ScreenHolders.ofTitle]). */
@Composable
internal inline fun <reified T : ViewModel> rememberTitleHolder(
    key: String,
    noinline parameters: ParametersDefinition? = null,
): T {
    val holders = LocalHolders.current
    val koin = LocalKoin.current
    return remember(holders, koin, key) { holders.ofTitle(T::class, key) { koin.get<T>(parameters = parameters) } }
}

/** A state holder that lives as long as the dialog or page that asks for it, and is cleared when that leaves. */
@Composable
internal inline fun <reified T : ViewModel> rememberScopedHolder(
    key: String,
    noinline parameters: ParametersDefinition? = null,
): T {
    val koin = LocalKoin.current
    val own = remember { ViewModelStore() }
    DisposableEffect(own) { onDispose { own.clear() } }
    return remember(own, koin, key) {
        ViewModelProvider.create(own, viewModelFactory { addInitializer(T::class) { koin.get<T>(parameters = parameters) } })[key, T::class]
    }
}

/** The folders of the install, for the pages that show or open them. */
internal val LocalDesktopPaths =
    staticCompositionLocalOf<moe.boundless.desktop.platform.DesktopPaths> { error("The window provides no folders.") }
