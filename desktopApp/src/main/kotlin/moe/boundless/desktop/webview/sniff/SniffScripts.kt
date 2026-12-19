package moe.boundless.desktop.webview.sniff

import moe.boundless.core.model.parseWebUrl

/**
 * The scripts the hidden player page runs, as text. Muted playback only: every `<video>` is muted and played, and a play button is
 * clicked at most once. Nothing else on the page is clicked, and a link under the centre of the page never is.
 *
 * They are the scripts of the Android app (`SniffScripts.kt`) with one change: Android's page reports a playlist it found by its first
 * bytes through an object the app adds to the page, and a browser driven over DevTools has none (adding one needs the Runtime domain,
 * which a page can tell is switched on). The page reports through a request instead: a request to [BRIDGE_PATH] on its own origin,
 * which the run answers itself with an empty 204 before it can reach any server ([SniffBridge]).
 */
internal object SniffScripts {
    /** The play buttons of the common players, in the order they are looked for. Only the first that exists is clicked. */
    val PLAY_BUTTONS: List<String> =
        listOf(
            ".jw-icon-display",
            ".vjs-big-play-button",
            ".plyr__control--overlay",
            "button[aria-label*=play i]",
            "[class*=play-btn]",
            "#play",
        )

    /** How often the start script runs again while no media was seen. */
    const val RUN_EVERY_MILLIS = 2_000L

    /** The path a page reports a playlist at, on its own origin. The run answers it and never lets it out. */
    const val BRIDGE_PATH: String = "/__boundless_sniff__/playlist"

    /** The type a playlist found by its first bytes is looked at under. */
    const val PLAYLIST_TYPE: String = "application/vnd.apple.mpegurl"

    /** Most answers one frame has read the start of, to tell a playlist the address and type do not tell. */
    private const val PEEK_LIMIT = 80

    // Mutes and plays every video. When none plays, clicks the first play button once, else the centre of the page once. A button is
    // never clicked while a video plays (it would pause it), and the centre never when a button was clicked.
    private val BODY =
        """
        var s=window.__bkSniff||(window.__bkSniff={button:false,center:false});
        var playing=false;
        try{var v=document.querySelectorAll('video');
        for(var i=0;i<v.length;i++){try{v[i].muted=true;v[i].volume=0;var p=v[i].play();if(p&&p.catch)p.catch(function(){});
        if(!v[i].paused)playing=true;}catch(e){}}}catch(e){}
        var sel=${PLAY_BUTTONS.joinToString(",", "[", "]") { quoted(it) }};
        var clicked=s.button;
        try{if(!playing&&!s.button){for(var j=0;j<sel.length;j++){var b=document.querySelector(sel[j]);
        if(b){s.button=true;clicked=true;b.click();break;}}}}catch(e){}
        try{if(!playing&&!clicked&&!s.center){s.center=true;
        var x=Math.floor(window.innerWidth/2),y=Math.floor(window.innerHeight/2);var t=document.elementFromPoint(x,y);
        if(t&&!(t.closest&&t.closest('a[href]'))){
        t.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true,view:window,clientX:x,clientY:y}));}}}catch(e){}
        """.trimIndent().replace("\n", "")

    /** The script that starts playback, once. The caller runs it when the page finished and again every [RUN_EVERY_MILLIS]. */
    fun start(): String = "(function(){$BODY})();"

    // A fetch or XHR answer that starts with #EXTM3U is a playlist whatever its address and type say (hosts serve one as text/plain from
    // an address with no extension, which a request hook cannot tell from a page). Only the start of an answer is read, at most
    // PEEK_LIMIT answers per frame, never of an asset address, and the page is told nothing. The frame that asked is named when it is
    // not the top one, since the media host answers that frame. The report is a request to the frame's own origin (see BRIDGE_PATH): a
    // fetch first, a picture request when the page's policy refuses the fetch. The page's own fetch is wrapped after the report's copy
    // of it is taken, so a report is never read as an answer.
    private val PEEK =
        """
        var NF=window.fetch;
        var O='';try{if(/^https?:/i.test(location.href))O=location.origin;}catch(e){}
        var F='';try{if(window.top!==window&&/^https?:/i.test(location.href))F=location.href.slice(0,2048);}catch(e){}
        var seen={},peeks=0;
        function send(p){try{if(NF)NF.call(window,p,{mode:'no-cors',credentials:'omit',cache:'no-store',keepalive:true})
        .catch(function(){try{new Image().src=p;}catch(e){}});else new Image().src=p;}catch(e){try{new Image().src=p;}catch(x){}}}
        function report(u){try{if(!O||!u)return;u=String(u);if(/^(blob|data|javascript|about):/i.test(u))return;
        var a=new URL(u,document.baseURI||location.href).href;if(seen[a])return;seen[a]=1;
        send(O+'$BRIDGE_PATH?u='+encodeURIComponent(a.slice(0,4096))+'&f='+encodeURIComponent(F));}catch(e){}}
        function asset(u){return /\.(js|mjs|css|woff2?|ttf|otf|eot|svg|ico|json|html?|wasm|map)(\?|${'$'})/i.test(u);}
        function head(b){var s='';for(var i=0;i<b.length&&i<16;i++)s+=String.fromCharCode(b[i]);return s;}
        function list(s){return /^(?:\xEF\xBB\xBF)?\s*#EXTM3U/.test(s);}
        function peekFetch(r,u){try{if(peeks>=$PEEK_LIMIT||!r||r.type==='opaque'||(!r.ok&&r.status!==206))return;var a=r.url||u;if(asset(a))return;
        var l=r.headers&&r.headers.get('content-length');if(l&&parseInt(l,10)>2097152)return;
        var c=r.clone();if(!c.body||!c.body.getReader)return;peeks++;var rd=c.body.getReader();
        rd.read().then(function(x){try{rd.cancel();}catch(e){}if(x&&x.value&&list(head(x.value)))report(a);},function(){});}catch(e){}}
        function peekXhr(x){try{if(peeks>=$PEEK_LIMIT||(x.status!==200&&x.status!==206))return;var a=x.responseURL||x.__bkU;if(!a||asset(a))return;
        peeks++;var rt=x.responseType,s='';
        if(rt===''||rt==='text')s=String(x.responseText||'').slice(0,16);
        else if(rt==='arraybuffer'&&x.response)s=head(new Uint8Array(x.response,0,Math.min(16,x.response.byteLength)));
        if(list(s))report(a);}catch(e){}}
        try{if(NF){window.fetch=function(i,n){var u='';
        try{u=(typeof i==='string')?i:((i&&i.url)||String(i));}catch(e){}
        var p=NF.apply(this,arguments);
        try{p.then(function(r){try{peekFetch(r,u);}catch(e){}},function(){});}catch(e){}return p;};}}catch(e){}
        try{var X=window.XMLHttpRequest;if(X&&X.prototype){var oo=X.prototype.open;X.prototype.open=function(m,u){
        try{this.__bkU=u;if(!this.__bkL){this.__bkL=true;var x=this;x.addEventListener('loadend',function(){peekXhr(x);});}}catch(e){}
        return oo.apply(this,arguments);};}}catch(e){}
        """.trimIndent().replace("\n", "")

    /**
     * Runs before the page's own scripts, in every frame: a `play()` call (the page's own autoplay too) mutes the element first, a
     * window the page opens is none (`window.open` answers null, as the app answers a popup on the phones), a playlist the page
     * fetches is reported by its first bytes (see [PEEK]), and a frame that is not the top one runs the start script itself a few
     * times, because only the top frame is reached from outside. A page the viewer works on ([frames] false) has no such runner:
     * nothing is started or clicked for the viewer there, and the page's own taps work.
     */
    fun documentStart(frames: Boolean = true): String =
        "(function(){try{var m=window.HTMLMediaElement&&HTMLMediaElement.prototype;" +
            "if(m&&!m.__bkMuted){m.__bkMuted=true;var o=m.play;" +
            "m.play=function(){try{this.muted=true;this.volume=0;}catch(e){}return o.apply(this,arguments);};}}catch(e){}" +
            "try{window.open=function(){return null;};}catch(e){}" +
            PEEK +
            (if (frames) frameRunner() else "") +
            "})();"

    private fun frameRunner(): String =
        "try{if(window.top!==window){var run=function(){$BODY};var n=0;" +
            "var t=setInterval(function(){try{run();}catch(e){}if(++n>=$FRAME_RUNS)clearInterval(t);},$RUN_EVERY_MILLIS);}}catch(e){}"

    private const val FRAME_RUNS = 8

    private fun quoted(selector: String): String = "'" + selector.replace("\\", "\\\\").replace("'", "\\'") + "'"
}

/**
 * What a page's request to [SniffScripts.BRIDGE_PATH] says. The page can ask for anything, so only a web address of a sane length
 * passes, and a frame address only when it is one too: what the run makes of a report is the same as for a request it saw itself.
 */
internal object SniffBridge {
    private const val MAX_LENGTH = 4096

    /** A playlist a page reported: its address and the frame that fetched it ("" when that was the page itself). */
    data class Report(
        val url: String,
        val frame: String,
    )

    /** Whether [url] is a report to the bridge: the bridge path, on any origin, since each frame reports to its own. */
    fun isBridge(url: String): Boolean {
        if (parseWebUrl(url) == null) return false
        val rest = url.substringAfter("://")
        val path = rest.substring(rest.takeWhile { it != '/' && it != '?' && it != '#' }.length).substringBefore('?').substringBefore('#')
        return path == SniffScripts.BRIDGE_PATH
    }

    /** The report in [url], or null when it carries no usable address. */
    fun read(url: String): Report? {
        if (!isBridge(url)) return null
        val query = url.substringAfter('?', "").substringBefore('#')
        val values =
            query.split('&').mapNotNull { part ->
                part.substringBefore('=').takeIf { it.isNotEmpty() }?.let { it to part.substringAfter('=', "") }
            }
        val address = values.firstOrNull { it.first == "u" }?.second?.let(::decode) ?: return null
        val frame =
            values
                .firstOrNull { it.first == "f" }
                ?.second
                ?.let(::decode)
                .orEmpty()
        if (address.length > MAX_LENGTH || frame.length > MAX_LENGTH) return null
        if (parseWebUrl(address) == null) return null
        return Report(address, frame.takeIf { parseWebUrl(it) != null }.orEmpty())
    }

    private fun decode(text: String): String? = runCatching { java.net.URLDecoder.decode(text, Charsets.UTF_8) }.getOrNull()
}
