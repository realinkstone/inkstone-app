package moe.boundless.core.model.export

/**
 * A novel as one plain document: a single HTML page that opens in any browser (and prints to PDF from one), or a UTF-8 text file. The
 * writer streams them, a head, a piece for each chapter and a tail, so a long novel is never held as one string.
 */
public object NovelDocuments {
    /** The end of the HTML page, after the last chapter. */
    public const val HTML_TAIL: String = "</main>\n</body>\n</html>\n"

    private const val HTML_CSS: String =
        ":root{color-scheme:light dark;--paper:#fbf8f2;--ink:#1d1b19;--soft:#6b655d}\n" +
            "@media(prefers-color-scheme:dark){:root{--paper:#16151a;--ink:#e9e5dc;--soft:#9a948a}}\n" +
            "html{-webkit-text-size-adjust:100%}\n" +
            "body{max-width:36em;margin:0 auto;padding:0 1.2em 5em;background:var(--paper);color:var(--ink);" +
            "font:1.12em/1.7 Georgia,'Iowan Old Style','Times New Roman',serif;text-align:justify;hyphens:auto;-webkit-hyphens:auto}\n" +
            "a{color:inherit}\n" +
            ".cover-page{min-height:96vh;display:flex;align-items:center;justify-content:center;" +
            "page-break-after:always;break-after:page}\n" +
            ".cover{display:block;max-width:80%;max-height:88vh;box-shadow:0 .5em 2em rgba(0,0,0,.28);border-radius:.15em}\n" +
            ".title-page{text-align:center;padding-top:22vh;min-height:70vh;page-break-after:always;break-after:page}\n" +
            ".title-page h1{font-size:2.3em;line-height:1.15;margin:0 0 .3em}\n" +
            ".by{letter-spacing:.18em;text-transform:uppercase;font-size:.8em;color:var(--soft);margin:.8em 0 0}\n" +
            ".genres{font-size:.82em;color:var(--soft);margin:1.6em 0 0}\n" +
            ".summary{font-style:italic;text-align:center;font-size:.95em;margin:2em 6% 0;color:var(--soft)}\n" +
            ".made{font-size:.7em;color:var(--soft);margin:4em 0 0;opacity:.8}\n" +
            "hr.orn{width:3em;border:0;border-top:1px solid currentColor;opacity:.4;margin:1em auto}\n" +
            "nav.toc{padding-top:12vh;page-break-after:always;break-after:page}\n" +
            "nav.toc h2{text-align:center;font-size:1.2em;letter-spacing:.2em;text-transform:uppercase;margin:0}\n" +
            "nav.toc ol{list-style:none;margin:2em 0 0;padding:0}\n" +
            "nav.toc li{margin:.55em 0;text-align:start}\n" +
            "nav.toc a{text-decoration:none}nav.toc a:hover .t{text-decoration:underline}\n" +
            "nav.toc .n{display:inline-block;min-width:2.8em;color:var(--soft);font-variant-numeric:tabular-nums}\n" +
            "section.chapter{page-break-before:always;break-before:page;padding-top:1px}\n" +
            ".opener{text-align:center;margin:16vh 0 2.4em;page-break-after:avoid;break-after:avoid}\n" +
            ".eyebrow{font-size:.75em;letter-spacing:.22em;text-transform:uppercase;color:var(--soft);margin:0}\n" +
            "h1.title{font-size:1.75em;line-height:1.2;margin:.4em 0 0;text-align:center}\n" +
            "p{margin:0;text-indent:1.35em;orphans:2;widows:2}\n" +
            "p.first,p.break+p{text-indent:0}\n" +
            "p.first::first-letter{font-size:2.9em;font-weight:bold;float:left;line-height:.82;padding:.05em .08em 0 0}\n" +
            "[dir=rtl] p.first::first-letter{float:right;padding:.05em 0 0 .08em}[dir=rtl] .eyebrow,[dir=rtl] p.break{letter-spacing:0}\n" +
            "p.break{text-align:center;text-indent:0;margin:1.3em 0;letter-spacing:.6em;color:var(--soft)}\n" +
            "p.up{text-align:center;text-indent:0;font-size:.8em;margin:3em 0 0}p.up a{color:var(--soft);text-decoration:none}\n" +
            "@page{margin:2.2cm 2cm}\n" +
            "@media print{body{max-width:none;padding:0;background:#fff;color:#000;font-size:11.5pt}" +
            ".cover{box-shadow:none}p.up{display:none}.opener{margin-top:5cm}.title-page{padding-top:6cm}}\n"

    /**
     * The top of the page: the cover when [coverDataUri] is given (an image already as a `data:` address), a title page with the
     * title, author, genres and summary, and a contents list that links to each chapter when there is more than one.
     */
    public fun htmlHead(
        title: String,
        author: String?,
        summary: String?,
        language: String,
        coverDataUri: String?,
        chapterLabels: List<String>,
        genres: List<String> = emptyList(),
        rightToLeft: Boolean = false,
    ): String {
        val out = StringBuilder()
        val name = author?.trim()?.takeIf { it.isNotEmpty() }
        val about = summary?.trim()?.takeIf { it.isNotEmpty() }
        val direction = if (rightToLeft) " dir=\"rtl\"" else ""
        out.append("<!DOCTYPE html>\n<html lang=\"${ExportMarkup.xmlEscape(language)}\"$direction>\n<head>\n")
        out.append("<meta charset=\"UTF-8\">\n<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">\n")
        out.append("<meta name=\"generator\" content=\"Boundless\">\n")
        name?.let { out.append("<meta name=\"author\" content=\"${ExportMarkup.xmlEscape(it)}\">\n") }
        about?.let { out.append("<meta name=\"description\" content=\"${ExportMarkup.xmlEscape(it)}\">\n") }
        out.append("<title>${ExportMarkup.xmlEscape(title)}</title>\n<style>\n$HTML_CSS</style>\n</head>\n<body>\n")
        if (coverDataUri != null) {
            out.append(
                "<section class=\"cover-page\"><img class=\"cover\" src=\"${ExportMarkup.xmlEscape(coverDataUri)}\" alt=\"\"></section>\n",
            )
        }
        out.append("<header class=\"title-page\">\n<h1>${ExportMarkup.xmlEscape(title)}</h1>\n<hr class=\"orn\">\n")
        name?.let { out.append("<p class=\"by\">${ExportMarkup.xmlEscape(it)}</p>\n") }
        val tags = genres.map { it.trim() }.filter { it.isNotEmpty() }
        if (tags.isNotEmpty()) out.append("<p class=\"genres\">${ExportMarkup.xmlEscape(tags.joinToString("  \u00B7  "))}</p>\n")
        about?.let { out.append("<p class=\"summary\">${ExportMarkup.xmlEscape(it)}</p>\n") }
        out.append("<p class=\"made\">Exported from Boundless</p>\n</header>\n")
        if (chapterLabels.size > 1) {
            out.append("<nav class=\"toc\" id=\"toc\">\n<h2>Contents</h2>\n<hr class=\"orn\">\n<ol>\n")
            for ((i, label) in chapterLabels.withIndex()) {
                out.append(
                    "<li><a href=\"#c${i + 1}\"><span class=\"n\">${i + 1}</span><span class=\"t\">${ExportMarkup.xmlEscape(
                        label,
                    )}</span></a></li>\n",
                )
            }
            out.append("</ol>\n</nav>\n")
        }
        out.append("<main>\n")
        return out.toString()
    }

    /** One chapter, [number] counting from 1 as the contents list links to it. It starts a new page and opens with its number, name and a drop cap. */
    public fun htmlChapter(
        number: Int,
        label: String,
        paragraphs: List<String>,
        hasContents: Boolean = true,
    ): String {
        val out = StringBuilder()
        out.append("<section class=\"chapter\" id=\"c$number\">\n")
        out.append(ExportMarkup.chapterOpenerHtml(label).replace("/>", ">"))
        out.append(ExportMarkup.chapterParagraphsHtml(paragraphs))
        if (hasContents) out.append("<p class=\"up\"><a href=\"#toc\">Contents</a></p>\n")
        out.append("</section>\n")
        return out.toString()
    }

    /**
     * The top of a text file: the title with a rule under it, the author, the genres, the summary and, when there is more than one
     * chapter, the numbered contents. Blocks are a blank line apart.
     */
    public fun textHead(
        title: String,
        author: String?,
        summary: String? = null,
        genres: List<String> = emptyList(),
        chapterLabels: List<String> = emptyList(),
    ): String {
        val blocks = ArrayList<String>()
        val rule = "=".repeat(title.length.coerceIn(3, TEXT_RULE_MAX))
        blocks += "$title\n$rule"
        author?.trim()?.takeIf { it.isNotEmpty() }?.let { blocks += "by $it" }
        val tags = genres.map { it.trim() }.filter { it.isNotEmpty() }
        if (tags.isNotEmpty()) blocks += tags.joinToString(", ")
        summary?.trim()?.takeIf { it.isNotEmpty() }?.let { blocks += it }
        if (chapterLabels.size > 1) {
            val width = chapterLabels.size.toString().length
            blocks += "Contents\n--------\n" +
                chapterLabels.withIndex().joinToString("\n") { (i, label) ->
                    "${(i + 1).toString().padStart(width)}. $label"
                }
        }
        return blocks.joinToString("\n\n") + "\n"
    }

    /** One chapter of a text file: three blank lines, its label under a rule, then its paragraphs a blank line apart, a scene break as `* * *`. */
    public fun textChapter(
        label: String,
        paragraphs: List<String>,
    ): String {
        val rule = "-".repeat(label.length.coerceIn(3, TEXT_RULE_MAX))
        val body = paragraphs.joinToString("\n\n") { if (ExportMarkup.isSceneBreak(it)) "* * *" else it }
        return "\n\n\n$label\n$rule\n\n$body\n"
    }

    private const val TEXT_RULE_MAX = 60
}
