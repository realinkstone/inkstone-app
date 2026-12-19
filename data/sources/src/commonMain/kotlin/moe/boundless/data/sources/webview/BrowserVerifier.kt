package moe.boundless.data.sources.webview

/** `App.requestBrowserVerification`: shows a page to the reader and returns when they close it or after three minutes. */
internal interface BrowserVerifier {
    suspend fun verify(url: String)
}
