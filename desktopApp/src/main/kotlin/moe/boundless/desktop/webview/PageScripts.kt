package moe.boundless.desktop.webview

/**
 * The few scripts the host puts in a page. A page reaches the host only through what the host reads: nothing is added to the page for
 * the browser to call back into the app, so a site cannot tell the host from an ordinary browser by a global the host would need. Each
 * script keeps its notes in a property that is not enumerable and the host drains them with the next read.
 */
internal object PageScripts {
    /**
     * Defines `window.__boundlessPost(kind, text)`, the function the shared script shim calls to end a run. The reports wait in a queue
     * until [DRAIN] takes them.
     */
    const val POST_DEFINITION =
        "(function(){if(window.__boundlessPost)return;var q=[];Object.defineProperty(window,'__bkq',{value:q});" +
            "window.__boundlessPost=function(k,t){q.push([String(k),t==null?'':String(t)]);};})();"

    /** Takes the reports queued by [POST_DEFINITION]: a JSON array of `[kind, text]`, empty when there is none. */
    const val DRAIN = "JSON.stringify(window.__bkq?window.__bkq.splice(0):[])"

    /** Notes the names Cloudflare's own challenge frame posts to the page. It never posts, clicks or touches the frame. */
    const val PROBE =
        "(function(){if(window.__bkProbe)return;window.__bkProbe=true;var e=[];Object.defineProperty(window,'__bke',{value:e});" +
            "addEventListener('message',function(m){var d=m.data;if(d&&d.source==='cloudflare-challenge'&&" +
            "typeof d.event==='string'){e.push(d.event);}});})();"

    /** One read of the page: only reads. The title, the length of the markup, and the names the check posted since the last read. */
    const val SNAPSHOT =
        "JSON.stringify({t:document.title||'',l:document.documentElement?document.documentElement.outerHTML.length:0," +
            "e:window.__bke?window.__bke.splice(0):[]})"

    /** The page, its address and the agent a cleared check reports. */
    const val COLLECT =
        "JSON.stringify({h:document.documentElement?document.documentElement.outerHTML:'',u:navigator.userAgent,l:location.href})"

    const val TITLE = "document.title"

    const val USER_AGENT = "navigator.userAgent"
}
