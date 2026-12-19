package moe.boundless.data.sources.integration

/**
 * The JavaScript fixtures of `js_extension_engine_test.dart`, with one change of plumbing: the Dart tests handed a request
 * map straight to the engine, while here a search query reaches the source as `request.title` and `request.feed` with the
 * paging state as `metadata`, so a fixture that read `request.action` or `request.value` reads those instead.
 */
internal object DartSources {
    private const val OTHER_METHODS =
        """
        async getMangaDetails(mangaId) { return { mangaInfo: {} }; }
        async getChapters(mangaId) { return []; }
        async getChapterDetails(mangaId, chapterId) { return { pages: [] }; }
        """

    /** Asks for `https://<feed>/probe` and returns nothing. */
    val probe: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            await App.createRequestManager({}).schedule({ url: 'https://' + request.feed + '/probe', headers: {} });
            return { results: [], metadata: null };
          }
          $OTHER_METHODS
        };
        """.trimIndent()

    /** Asks for `https://<feed>/probe` and returns the status it got. */
    val statusProbe: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            const response = await App.createRequestManager({}).schedule({ url: 'https://' + request.feed + '/probe' });
            return { results: [], metadata: { status: response.status } };
          }
          $OTHER_METHODS
        };
        """.trimIndent()

    /** Posts a JSON body to a login address and returns what came back. The user is `request.title`. */
    val login: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            const manager = App.createRequestManager({});
            const response = await manager.schedule(App.createRequest({
              url: 'https://example.com/login',
              method: 'POST',
              headers: { 'Content-Type': 'application/json' },
              body: JSON.stringify({ user: request.title }),
            }));
            return { results: [], metadata: { status: response.status, echoed: response.data } };
          }
          $OTHER_METHODS
        };
        """.trimIndent()

    /** Stores `metadata` under `session` when `request.title` is `store`, else returns what is stored. */
    val state: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            if (request.title === 'store') {
              await App.createSourceStateManager().store('session', metadata);
              return { results: [], metadata: null };
            }
            const value = await App.createSourceStateManager().retrieve('session');
            return { results: [], metadata: { session: value === undefined ? null : value } };
          }
          $OTHER_METHODS
        };
        """.trimIndent()

    val settings: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            return { results: [], metadata: { serverUrl: App.getSourceSetting('serverUrl') ?? null } };
          }
          $OTHER_METHODS
        };
        """.trimIndent()

    /** Runs a script in a web view for `request.feed`'s host and throws the error it comes back with. */
    val webView: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            const result = await App.executeInWebView({
              url: 'https://' + request.feed + '/page',
              baseUrl: 'https://' + request.feed + '/',
              script: '',
              timeoutMs: 50,
              runBeforePageScripts: false,
            });
            if ('error' in result) throw new Error(result.error);
            return { results: [], metadata: result };
          }
          $OTHER_METHODS
        };
        """.trimIndent()

    /** Decrypts a ciphertext made by the unbundled crypto-js package, so the bundled copy must agree with another build. */
    val cryptoJs: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            const plaintext = CryptoJS.AES.decrypt(
              'U2FsdGVkX199mT3VLF8sf3QW7cmaA92M+tBbK972hEP7pBolDYTCIAhN6f6p' +
              '/iIFb04mrZDHYq8slb1QEYEpv5n1qGjG4Mok3XE1FjLyRKfa8B3GuSu3IqT0' +
              'nNtXLDr1',
              'test-nonce-123',
            ).toString(CryptoJS.enc.Utf8);
            return { results: [], metadata: { plaintext: plaintext, md5: CryptoJS.MD5('hello').toString() } };
          }
          $OTHER_METHODS
        };
        """.trimIndent()

    /** A source with the four required methods and [extra] after them. */
    fun withMethods(extra: String): String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) { return { results: [] }; }
          $OTHER_METHODS
          $extra
        };
        """.trimIndent()
}
