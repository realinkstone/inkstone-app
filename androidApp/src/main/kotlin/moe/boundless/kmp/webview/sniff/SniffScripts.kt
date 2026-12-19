package moe.boundless.kmp.webview.sniff

/**
 * The scripts the hidden player page runs, as text. Muted playback only: every `<video>` is muted and played, and a play button is
 * clicked at most once. Nothing else on the page is clicked, and a link under the centre of the page never is.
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

    /** The object a page's scripts find in every frame to report a playlist by ([SniffBridge]). */
    const val BRIDGE: String = "BoundlessSniff"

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
    // an address with no extension, which `shouldInterceptRequest` cannot tell from a page). Only the start of an answer is read, at
    // most PEEK_LIMIT answers per frame, never of an asset address, and the page is told nothing. The frame that asked is named when it
    // is not the top one, since the media host answers that frame.
    private val PEEK =
        """
        var B=null;try{B=window.$BRIDGE;}catch(e){}
        var F='';try{if(window.top!==window&&/^https?:/i.test(location.href))F=location.href.slice(0,2048);}catch(e){}
        var seen={},peeks=0;
        function report(u){try{if(!B||!u)return;u=String(u);if(/^(blob|data|javascript|about):/i.test(u))return;
        var a=new URL(u,document.baseURI||location.href).href;if(seen[a])return;seen[a]=1;B.playlist(a.slice(0,4096),F);}catch(e){}}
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
        try{var ofetch=window.fetch;if(ofetch){window.fetch=function(i,n){var u='';
        try{u=(typeof i==='string')?i:((i&&i.url)||String(i));}catch(e){}
        var p=ofetch.apply(this,arguments);
        try{p.then(function(r){try{peekFetch(r,u);}catch(e){}},function(){});}catch(e){}return p;};}}catch(e){}
        try{var X=window.XMLHttpRequest;if(X&&X.prototype){var oo=X.prototype.open;X.prototype.open=function(m,u){
        try{this.__bkU=u;if(!this.__bkL){this.__bkL=true;var x=this;x.addEventListener('loadend',function(){peekXhr(x);});}}catch(e){}
        return oo.apply(this,arguments);};}}catch(e){}
        """.trimIndent().replace("\n", "")

    /**
     * Runs before the page's own scripts, in every frame: a `play()` call (the page's own autoplay too) mutes the element first, a
     * playlist the page fetches is reported by its first bytes (see [PEEK]), and a frame that is not the top one runs the start script
     * itself a few times, because only the top frame is reached from outside.
     */
    fun documentStart(): String =
        "(function(){try{var m=window.HTMLMediaElement&&HTMLMediaElement.prototype;" +
            "if(m&&!m.__bkMuted){m.__bkMuted=true;var o=m.play;" +
            "m.play=function(){try{this.muted=true;this.volume=0;}catch(e){}return o.apply(this,arguments);};}}catch(e){}" +
            PEEK +
            "try{if(window.top!==window){var run=function(){$BODY};var n=0;" +
            "var t=setInterval(function(){try{run();}catch(e){}if(++n>=$FRAME_RUNS)clearInterval(t);},$RUN_EVERY_MILLIS);}}catch(e){}})();"

    private const val FRAME_RUNS = 8

    private fun quoted(selector: String): String = "'" + selector.replace("\\", "\\\\").replace("'", "\\'") + "'"
}
