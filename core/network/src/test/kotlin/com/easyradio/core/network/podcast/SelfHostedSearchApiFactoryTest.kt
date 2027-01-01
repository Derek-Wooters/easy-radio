package com.easyradio.core.network.podcast

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SelfHostedSearchApiFactoryTest {

    @Test
    fun `no api is created without an address`() {
        assertThat(ItunesSearchApiFactory.createSelfHosted("")).isNull()
        assertThat(ItunesSearchApiFactory.createSelfHosted("   ")).isNull()
    }

    @Test
    fun `an unusable address is ignored instead of crashing the app`() {
        assertThat(ItunesSearchApiFactory.createSelfHosted("not a url")).isNull()
        // Android blocks cleartext traffic, so this could never connect.
        assertThat(ItunesSearchApiFactory.createSelfHosted("http://example.com:8443")).isNull()
    }

    @Test
    fun `an https address works with or without a trailing slash`() {
        assertThat(ItunesSearchApiFactory.createSelfHosted("https://example.com:8443")).isNotNull()
        assertThat(ItunesSearchApiFactory.createSelfHosted(" https://example.com:8443/ ")).isNotNull()
    }
}
