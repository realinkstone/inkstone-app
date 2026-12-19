package moe.boundless.integration

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Small sources written to probe one thing the script engine promises, the fixtures of the Dart engine tests
 * (`js_extension_engine_test.dart`). Each answers `getSearchResults` with the thing it probes in its metadata.
 */
internal object EngineProbeSources {
    private const val OTHER_METHODS =
        """
        async getMangaDetails(mangaId) { return { mangaInfo: {} }; }
        async getChapters(mangaId) { return []; }
        async getChapterDetails(mangaId, chapterId) { return { pages: [] }; }
        """

    /** Asks for `https://<feed>/probe`, the Dart `_sourceCode`. */
    private val probeCode: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            await App.createRequestManager({}).schedule({ url: 'https://' + request.feed + '/probe', headers: {} });
            return { results: [], metadata: null };
          }
          $OTHER_METHODS
        };
        """

    /** Sends a POST with a JSON body and reports what came back, the Dart `_loginSourceCode`. */
    private val loginCode: String =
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
        """

    /** Reads the setting `serverUrl`, the Dart `_settingsSourceCode`. */
    private val settingsCode: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            return { results: [], metadata: { serverUrl: App.getSourceSetting('serverUrl') ?? null } };
          }
          $OTHER_METHODS
        };
        """

    /** Keeps a value in its own state when the title says `store:<value>`, and reports what it holds otherwise. */
    private val stateCode: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            if (request.title && request.title.startsWith('store:')) {
              await App.createSourceStateManager().store('session', request.title.substring(6));
              return { results: [], metadata: null };
            }
            const value = await App.createSourceStateManager().retrieve('session');
            return { results: [], metadata: { session: value === undefined ? null : value } };
          }
          $OTHER_METHODS
        };
        """

    /** Decrypts the ciphertext in the title with the password in the feed, and hashes a word, the Dart `_cryptoJsSourceCode`. */
    private val cryptoCode: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            const plaintext = CryptoJS.AES.decrypt(request.title, request.feed).toString(CryptoJS.enc.Utf8);
            return { results: [], metadata: { plaintext: plaintext, md5: CryptoJS.MD5('hello').toString() } };
          }
          $OTHER_METHODS
        };
        """

    private fun methodsCode(extra: String): String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) { return { results: [] }; }
          $OTHER_METHODS
          $extra
        };
        """

    private val serverUrlSetting: JsonArray =
        buildJsonArray {
            add(
                buildJsonObject {
                    put("type", "text")
                    put("key", "serverUrl")
                    put("label", "Server")
                },
            )
        }

    /** A source that may reach only `allowed.example`. */
    fun probe(
        id: String = "probe",
        hosts: List<String> = listOf("allowed.example"),
    ) = PublishedSource(id = id, code = probeCode, hosts = hosts)

    /** A source with no declared hosts, which may reach any. */
    val login = PublishedSource(id = "login", code = loginCode)

    val settings = PublishedSource(id = "settings", code = settingsCode, settingsSchema = serverUrlSetting)

    fun state(id: String) = PublishedSource(id = id, code = stateCode)

    val crypto = PublishedSource(id = "crypto", code = cryptoCode)

    /** A source with extra methods after the required four: [extra] is the text of a method such as `getChapterDates`. */
    fun withMethods(
        id: String,
        extra: String,
    ) = PublishedSource(id = id, code = methodsCode(extra))
}
