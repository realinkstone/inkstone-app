package moe.boundless.ui.app

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.back
import moe.boundless.ui.app.resources.languages_title
import org.jetbrains.compose.resources.stringResource
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class AppLanguageTest {
    private val device = Locale.getDefault()

    @AfterTest
    fun restore() = Locale.setDefault(device)

    @Test
    fun `a new language rewrites the words at once and keeps the state under it`() =
        runComposeUiTest {
            var language by mutableStateOf<String?>("es")
            var counter = 0
            setContent {
                ProvideAppLanguage(language) {
                    val kept = remember { mutableIntStateOf(++counter) }
                    BasicText("${stringResource(Res.string.languages_title)} ${kept.intValue}")
                }
            }
            onNodeWithText("Idiomas 1").assertExists()
            language = "fr"
            waitForIdle()
            onNodeWithText("Langues 1").assertExists()
            language = "en"
            waitForIdle()
            onNodeWithText("Languages 1").assertExists()
        }

    @Test
    fun `brazilian portuguese indonesian and russian resolve their own folders`() =
        runComposeUiTest {
            var language by mutableStateOf<String?>("pt-BR")
            setContent { ProvideAppLanguage(language) { BasicText(stringResource(Res.string.back)) } }
            onNodeWithText("Voltar").assertExists()
            language = "id"
            waitForIdle()
            onNodeWithText("Kembali").assertExists()
            language = "ru"
            waitForIdle()
            onNodeWithText("Назад").assertExists()
        }
}
