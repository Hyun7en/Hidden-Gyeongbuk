package com.hiddengyeongbuk.backend.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ExternalApiHttpTest {

    @Test
    void 응답_원문은_최대_길이까지만_남긴다() {
        assertThat(ExternalApiHttp.abbreviate(null, 3)).isEqualTo("null");
        assertThat(ExternalApiHttp.abbreviate("abc", 3)).isEqualTo("abc");
        assertThat(ExternalApiHttp.abbreviate("abcd", 3)).isEqualTo("abc");
    }
}
