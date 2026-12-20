package app.inkstone.ios.web.sniff

/**
 * The scripts a player page runs, as text. WKWebView lets an app see no request a page makes, so the page reports what it asks for
 * itself: before its own scripts run, in every frame, the addresses it fetches, the sources it gives a video and the resources it
 * loaded are passed to a message handler when they look like media. The run decides what counts ([SniffRequests]).
 *
 * Playback is started muted, as on Android: every `<video>` is muted and played, and a play button is clicked at most once. Nothing
 * is done in the frame of a security check or on a page that shows one, and the centre of the page is never clicked on a link or a
 * frame.
 */
internal object SniffScripts {
    /** The play buttons of the common players, in the order they are looked for. Only the first that exists is clicked. */
    private val PLAY_BUTTONS: List<String> =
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

    /** The message handler the page reports media to. */
    const val HANDLER: String = "inkstoneSniff"

    /** The type a playlist found by its first bytes is reported under. */
    private const val PLAYLIST_TYPE: String = "application/vnd.apple.mpegurl"

    /** Most answers one frame has read the start of, to tell a playlist the address and type do not tell. */
    private const val PEEK_LIMIT = 80

    /** How many times, a second apart, a frame looks over its videos and loaded resources. */
    private const val SCANS = 60

    /** How many times a frame that is not the top one runs the start script itself. */
    private const val FRAME_RUNS = 8

    // The title of a check page: nothing is started or clicked while one shows.
    private const val CHECK_TITLE = "/just a moment|browser verification|not a bot|security checkpoint/i"

    // Mutes and plays every video. When none plays, clicks the first play button once, else the centre of the page once. A button is
    // never clicked while a video plays (it would pause it), and the centre never when a button was clicked, nor on a link or a frame.
    private val BODY =
        """
        if($CHECK_TITLE.test(document.title||''))return;
        var s=window.__inkPlay||(window.__inkPlay={button:false,center:false});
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
        if(t&&!(t.closest&&t.closest('a[href],iframe'))){
        t.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true,view:window,clientX:x,clientY:y}));}}}catch(e){}
        """.trimIndent().replace("\n", "")

    /** The script that starts playback in the top frame. The run calls it when the page finished and again every [RUN_EVERY_MILLIS]. */
    fun start(): String = "(function(){$BODY})();"

    // Reporting. An address is passed on when its path ends in a media extension, or with the content type its answer named when
    // that is a video or playlist type, or as a video when it was given to a <video>. A fetch or XHR answer that starts with #EXTM3U
    // is a playlist whatever its address and type say, so the start of a few answers is read (never of an asset address). Nothing
    // the page sees changes.
    private val REPORT =
        """
        var H=null;try{H=window.webkit.messageHandlers.$HANDLER;}catch(e){}
        var L=location,seen={},peeks=0;
        var EXT=/\.(m3u8|mpd|mp4|m4v|webm)${'$'}/i;
        var TYPE=/^\s*(video\/|application\/(vnd\.apple\.mpegurl|x-mpegurl|dash\+xml))/i;
        function abs(u){try{return new URL(String(u),document.baseURI||L.href).href;}catch(e){return '';}}
        function post(a,t){try{if(!H||!/^https?:/i.test(a))return;var k=t+' '+a;if(seen[k])return;seen[k]=1;
        H.postMessage({u:a.slice(0,4096),t:t});}catch(e){}}
        function cand(u,t){try{if(!u)return;var a=abs(u);if(!a)return;t=t?String(t).slice(0,200):'';
        if(TYPE.test(t)){post(a,t);return;}var p='';try{p=new URL(a).pathname;}catch(e){}if(EXT.test(p))post(a,'');}catch(e){}}
        function asset(u){return /\.(js|mjs|css|woff2?|ttf|otf|eot|svg|ico|json|html?|wasm|map)(\?|${'$'})/i.test(u);}
        function head(b){var s='';for(var i=0;i<b.length&&i<16;i++)s+=String.fromCharCode(b[i]);return s;}
        function list(s){return /^(?:\xEF\xBB\xBF)?\s*#EXTM3U/.test(s);}
        function peekFetch(r,a){try{if(peeks>=$PEEK_LIMIT||r.type==='opaque'||(!r.ok&&r.status!==206)||asset(a))return;
        var l=r.headers&&r.headers.get('content-length');if(l&&parseInt(l,10)>2097152)return;
        var c=r.clone();if(!c.body||!c.body.getReader)return;peeks++;var rd=c.body.getReader();
        rd.read().then(function(x){try{rd.cancel();}catch(e){}if(x&&x.value&&list(head(x.value)))cand(a,'$PLAYLIST_TYPE');},function(){});
        }catch(e){}}
        function onFetch(r,u){try{if(!r)return;var a=r.url||u;var t='';try{t=r.headers.get('content-type')||'';}catch(e){}
        if(TYPE.test(t)){cand(a,t);return;}peekFetch(r,a);}catch(e){}}
        function onXhr(x){try{if(x.status!==200&&x.status!==206)return;var a=x.responseURL||x.__inkU;if(!a)return;var t='';
        try{t=x.getResponseHeader('content-type')||'';}catch(e){}if(TYPE.test(t)){cand(a,t);return;}
        if(peeks>=$PEEK_LIMIT||asset(a))return;peeks++;var rt=x.responseType,s='';
        if(rt===''||rt==='text')s=String(x.responseText||'').slice(0,16);
        else if(rt==='arraybuffer'&&x.response)s=head(new Uint8Array(x.response,0,Math.min(16,x.response.byteLength)));
        if(list(s))cand(a,'$PLAYLIST_TYPE');}catch(e){}}
        try{var of=window.fetch;if(of){window.fetch=function(i,n){var u='';
        try{u=(typeof i==='string')?i:((i&&i.url)||String(i));}catch(e){}cand(u,'');
        var p=of.apply(this,arguments);try{p.then(function(r){onFetch(r,u);},function(){});}catch(e){}return p;};}}catch(e){}
        try{var X=window.XMLHttpRequest;if(X&&X.prototype){var oo=X.prototype.open;X.prototype.open=function(m,u){
        try{this.__inkU=u;cand(u,'');
        if(!this.__inkL){this.__inkL=true;var x=this;x.addEventListener('loadend',function(){onXhr(x);});}}catch(e){}
        return oo.apply(this,arguments);};}}catch(e){}
        function kind(el){try{if(el instanceof HTMLVideoElement)return 'video/*';
        if(el instanceof HTMLSourceElement&&el.parentElement instanceof HTMLVideoElement)return 'video/*';}catch(e){}return '';}
        function hook(P){try{var d=Object.getOwnPropertyDescriptor(P,'src');if(!d||!d.set)return;
        Object.defineProperty(P,'src',{configurable:true,enumerable:d.enumerable,get:d.get,
        set:function(v){cand(v,kind(this));return d.set.call(this,v);}});}catch(e){}}
        try{hook(HTMLMediaElement.prototype);hook(HTMLSourceElement.prototype);}catch(e){}
        try{var sa=Element.prototype.setAttribute;Element.prototype.setAttribute=function(n,v){
        try{if(String(n).toLowerCase()==='src'&&(this instanceof HTMLMediaElement||this instanceof HTMLSourceElement))cand(v,kind(this));}
        catch(e){}return sa.apply(this,arguments);};}catch(e){}
        function scan(){try{var m=document.querySelectorAll('video,video source');for(var i=0;i<m.length;i++){var x=m[i];
        cand(x.currentSrc||x.src||x.getAttribute('src'),'video/*');}}catch(e){}
        try{var es=performance.getEntriesByType('resource');for(var j=0;j<es.length;j++)cand(es[j].name,'');}catch(e){}}
        try{new PerformanceObserver(function(l){try{l.getEntries().forEach(function(x){cand(x.name,'');});}catch(e){}})
        .observe({type:'resource',buffered:true});}catch(e){}
        var sn=0,st=setInterval(function(){scan();if(++sn>=$SCANS)clearInterval(st);},1000);
        """.trimIndent().replace("\n", "")

    // A frame that is not the top one runs the start script itself a few times, because the app reaches only the top frame.
    private val FRAME_RUNNER =
        "try{if(window.top!==window){var run=function(){$BODY};var n=0;" +
            "var t=setInterval(function(){try{run();}catch(e){}if(++n>=$FRAME_RUNS)clearInterval(t);},$RUN_EVERY_MILLIS);}}catch(e){}"

    /**
     * Runs before the page's own scripts, in every frame but a security check's own: a `play()` call mutes the element first, a new
     * window is refused, and what the page asks for is reported ([REPORT]). A page the viewer works on ([assisted]) has no frame
     * runner: nothing is started or clicked for the viewer there, and the page's own taps work.
     */
    fun documentStart(assisted: Boolean): String =
        "(function(){try{if(window.__inkSniff)return;window.__inkSniff=true;}catch(e){return;}" +
            "var h='';try{h=String(location.hostname||'').toLowerCase();}catch(e){}" +
            "if(/(^|\\.)(challenges\\.cloudflare\\.com|hcaptcha\\.com|recaptcha\\.net)$/.test(h)||" +
            "(/(^|\\.)google\\.com$/.test(h)&&/^\\/recaptcha\\//.test(location.pathname)))return;" +
            "try{var m=window.HTMLMediaElement&&HTMLMediaElement.prototype;" +
            "if(m&&!m.__inkMuted){m.__inkMuted=true;var o=m.play;" +
            "m.play=function(){try{this.muted=true;this.volume=0;}catch(e){}return o.apply(this,arguments);};}}catch(e){}" +
            "try{window.open=function(){return null;};}catch(e){}" +
            REPORT +
            (if (assisted) "" else FRAME_RUNNER) +
            "})();"

    private fun quoted(selector: String): String = "'" + selector.replace("\\", "\\\\").replace("'", "\\'") + "'"
}
