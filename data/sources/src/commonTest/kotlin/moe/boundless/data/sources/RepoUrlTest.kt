package moe.boundless.data.sources

import kotlin.test.Test
import kotlin.test.assertEquals

class RepoUrlTest {
    @Test
    fun `normalize trims whitespace and trailing slashes`() {
        assertEquals("https://boundless.moe/repo", normalizeRepoUrl("  https://boundless.moe/repo//  "))
        assertEquals("", normalizeRepoUrl("   "))
    }

    @Test
    fun `derive name uses the host when there is a scheme`() {
        assertEquals("boundless.moe", deriveRepoName("https://boundless.moe/repo"))
        assertEquals("localhost:8080", deriveRepoName("http://localhost:8080/x?y=1"))
    }

    @Test
    fun `derive name falls back to the whole text`() {
        assertEquals("not a url", deriveRepoName("not a url"))
    }

    @Test
    fun `a url needs a scheme and a host`() {
        assertEquals(true, isValidRepoUrl("https://boundless.moe/repo"))
        assertEquals(true, isValidRepoUrl("http://localhost:8080"))
        assertEquals(false, isValidRepoUrl("boundless.moe/repo"))
        assertEquals(false, isValidRepoUrl("https://"))
        assertEquals(false, isValidRepoUrl(""))
    }

    @Test
    fun `only https or http to this machine is a repository`() {
        assertEquals(true, isValidRepoUrl("http://127.0.0.1:8080/repo"))
        assertEquals(false, isValidRepoUrl("http://boundless.moe/repo"))
        assertEquals(false, isValidRepoUrl("http://localhost@evil.example/repo"))
        assertEquals(false, isValidRepoUrl("ftp://boundless.moe/repo"))
        assertEquals(false, isValidRepoUrl("file://localhost/repo"))
        assertEquals(false, isValidRepoUrl("javascript://boundless.moe/repo"))
    }
}
