package com.neversolvetwice.common.filter;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CorrelationIdFilterTest {

    private CorrelationIdFilter filter;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        filter = new CorrelationIdFilter();
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();

        MDC.remove(CorrelationIdFilter.MDC_KEY);
    }

    @AfterEach
    void tearDown() {
        MDC.remove(CorrelationIdFilter.MDC_KEY);
    }

    @Test
    void shouldPreserveValidIncomingCorrelationId() throws Exception {
        String correlationId = "request-123.abc_X";

        request.addHeader(CorrelationIdFilter.HEADER_NAME, correlationId);

        filter.doFilterInternal(request, response, (req, res) -> {
            assertThat(MDC.get(CorrelationIdFilter.MDC_KEY))
                    .isEqualTo(correlationId);
        });

        assertThat(response.getHeader(CorrelationIdFilter.HEADER_NAME))
                .isEqualTo(correlationId);
        assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();
    }

    @Test
    void shouldGenerateCorrelationIdWhenIncomingHeaderIsMissing() throws Exception {
        filter.doFilterInternal(request, response, (req, res) -> {
            assertThat(MDC.get(CorrelationIdFilter.MDC_KEY))
                    .isNotBlank();
        });

        String generatedId = response.getHeader(CorrelationIdFilter.HEADER_NAME);

        assertThat(generatedId).isNotNull();
        assertThat(UUID.fromString(generatedId)).isNotNull();
        assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();
    }

    @Test
    void shouldGenerateCorrelationIdWhenIncomingHeaderIsInvalid() throws Exception {
        request.addHeader(
                CorrelationIdFilter.HEADER_NAME,
                "invalid correlation id with spaces");

        filter.doFilterInternal(request, response, (req, res) -> {
            assertThat(MDC.get(CorrelationIdFilter.MDC_KEY))
                    .isNotBlank();
        });

        String generatedId = response.getHeader(CorrelationIdFilter.HEADER_NAME);

        assertThat(generatedId).isNotNull();
        assertThat(UUID.fromString(generatedId)).isNotNull();
        assertThat(generatedId)
                .isNotEqualTo("invalid correlation id with spaces");
        assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();
    }

    @Test
    void shouldGenerateCorrelationIdWhenIncomingHeaderExceedsMaximumLength() throws Exception {
        String invalidId = "a".repeat(65);

        request.addHeader(CorrelationIdFilter.HEADER_NAME, invalidId);

        filter.doFilterInternal(request, response, (req, res) -> {
            assertThat(MDC.get(CorrelationIdFilter.MDC_KEY))
                    .isNotBlank();
        });

        String generatedId = response.getHeader(CorrelationIdFilter.HEADER_NAME);

        assertThat(UUID.fromString(generatedId)).isNotNull();
        assertThat(generatedId).isNotEqualTo(invalidId);
        assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();
    }

    @Test
    void shouldClearMdcWhenFilterChainThrowsException() {
        request.addHeader(CorrelationIdFilter.HEADER_NAME, "request-456");

        FilterChain failingChain = (req, res) -> {
            assertThat(MDC.get(CorrelationIdFilter.MDC_KEY))
                    .isEqualTo("request-456");

            throw new IllegalStateException("Simulated request failure");
        };

        assertThatThrownBy(() -> filter.doFilterInternal(request, response, failingChain))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Simulated request failure");

        assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();
    }
}