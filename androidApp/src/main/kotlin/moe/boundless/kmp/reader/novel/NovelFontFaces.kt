package moe.boundless.kmp.reader.novel

import android.content.Context
import android.graphics.Typeface
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.kmp.R
import java.util.concurrent.ConcurrentHashMap

/**
 * The fourteen faces of the novel reader: the system face and thirteen bundled families (design 11.6). The family resources are
 * `font-family` XML files, one per face, so the two variable faces pin their weight to 400 there, as the Flutter app does, and
 * never render at the heaviest instance. A face the build lacks, or one that fails to load, is the system face, and the layout is
 * measured with the face [typeface] actually returned.
 */
internal object NovelFontFaces {
    private val cache = ConcurrentHashMap<NovelFont, Typeface>()

    /** The bundled family of [font], or null for the system face. */
    @FontRes
    fun resOf(font: NovelFont): Int? =
        when (font) {
            NovelFont.System -> null
            NovelFont.Serif -> R.font.novel_literata
            NovelFont.LiterarySerif -> R.font.novel_eb_garamond
            NovelFont.CrimsonText -> R.font.novel_crimson_text
            NovelFont.LibreBaskerville -> R.font.novel_libre_baskerville
            NovelFont.AtkinsonHyperlegible -> R.font.novel_atkinson_hyperlegible
            NovelFont.Lexend -> R.font.novel_lexend
            NovelFont.Nunito -> R.font.novel_nunito
            NovelFont.Monospaced -> R.font.novel_courier_prime
            NovelFont.DyslexiaFriendly -> R.font.novel_opendyslexic
            NovelFont.ComingSoon -> R.font.novel_coming_soon
            NovelFont.PatrickHand -> R.font.novel_patrick_hand
            NovelFont.ComicNeue -> R.font.novel_comic_neue
            NovelFont.Kalam -> R.font.novel_kalam
        }

    /** The faces that ship with the app, in picker order. */
    val bundled: List<NovelFont> = NovelFont.entries.filter { resOf(it) != null }

    /** The typeface of [font], loaded once. */
    fun typeface(
        context: Context,
        font: NovelFont,
    ): Typeface {
        cache[font]?.let { return it }
        val res = resOf(font)
        val loaded = res?.let { runCatching { ResourcesCompat.getFont(context, it) }.getOrNull() }
        return (loaded ?: Typeface.DEFAULT).also { cache[font] = it }
    }
}
