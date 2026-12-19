package dev.relay.music.extension

import dev.relay.music.source.api.BaseRelaySource
import dev.relay.music.source.api.RelaySource
import dev.relay.music.source.api.RelaySourceAccount
import dev.relay.music.source.api.RelaySourceAccountSpec
import dev.relay.music.source.api.RelaySourceApi
import dev.relay.music.source.api.RelaySourceFactory
import dev.relay.music.source.api.RelaySourcePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SourceAccountDiscoveryTest {
    @Test
    fun findsAccountImplementedByAFactoryCreatedSource() {
        val source = AccountSource()
        val factory = object : RelaySourceFactory {
            override fun getApiVersion() = RelaySourceApi.ACCOUNT_VERSION
            override fun createSources(): List<RelaySource> = listOf(source)
        }

        val accounts = relaySourceAccounts(listOf(factory), listOf(source))

        assertEquals(1, accounts.size)
        assertSame(source, accounts.single())
    }

    @Test
    fun findsAccountImplementedByTheFactory() {
        val source = PlainSource()
        val factory = object : RelaySourceFactory, RelaySourceAccount {
            override fun getApiVersion() = RelaySourceApi.ACCOUNT_VERSION
            override fun createSources(): List<RelaySource> = listOf(source)
            override fun getAccountSpec(): RelaySourceAccountSpec? = null
            override fun applyAccessToken(accessToken: String?, expiresAtEpochMs: Long) = Unit
        }

        val accounts = relaySourceAccounts(listOf(factory), listOf(source))

        assertEquals(1, accounts.size)
        assertSame(factory, accounts.single())
    }

    @Test
    fun countsADirectSourceAccountOnlyOnce() {
        val source = AccountSource()

        val accounts = relaySourceAccounts(listOf(source), listOf(source))

        assertEquals(1, accounts.size)
        assertSame(source, accounts.single())
    }

    private class AccountSource : TestSource(), RelaySourceAccount {
        override fun getAccountSpec(): RelaySourceAccountSpec? = null
        override fun applyAccessToken(accessToken: String?, expiresAtEpochMs: Long) = Unit
    }

    private open class TestSource : BaseRelaySource() {
        override fun getId() = "test"
        override fun getName() = "Test"
        override fun search(query: String, page: Int): RelaySourcePage = RelaySourcePage(emptyList(), false)
    }

    private class PlainSource : TestSource()
}
