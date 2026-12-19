package moe.boundless.data.sources.embed

/**
 * The embed players the app opens itself, found by the page's host. The first resolver whose host matches is used.
 */
public class EmbedResolvers internal constructor(
    private val all: List<EmbedResolver>,
) {
    internal fun forHost(host: String): EmbedResolver? = all.firstOrNull { it.matches(host) }

    public companion object {
        /**
         * Every domain an embed address may have for the app to open it, subdomains included. A source lists these (the embed
         * page's host and the hosts of the streams it leads to) in its own `hosts`.
         */
        public val supportedHosts: List<String> =
            DailymotionResolver.HOSTS + RumbleResolver.HOSTS + OkRuResolver.HOSTS + Mp4UploadResolver.HOSTS + VidHideResolver.HOSTS +
                VidmolyResolver.HOSTS + StreamtapeResolver.HOSTS + MixDropResolver.HOSTS + FilemoonResolver.HOSTS +
                StreamWishResolver.HOSTS + VoeResolver.HOSTS + DoodResolver.HOSTS

        internal fun standard(): EmbedResolvers =
            EmbedResolvers(
                listOf(
                    DailymotionResolver(),
                    RumbleResolver(),
                    OkRuResolver(),
                    Mp4UploadResolver(),
                    VidHideResolver(),
                    VidmolyResolver(),
                    StreamtapeResolver(),
                    MixDropResolver(),
                    FilemoonResolver(),
                    StreamWishResolver(),
                    VoeResolver(),
                    DoodResolver(),
                    // Not in supportedHosts: it opens nothing, it only says at once why a Byse page gives no stream.
                    ByseResolver(),
                ),
            )
    }
}
