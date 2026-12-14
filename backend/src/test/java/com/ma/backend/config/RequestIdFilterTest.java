package com.ma.backend.config;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class RequestIdFilterTest {

    private final RequestIdFilter filter = new RequestIdFilter();

    @Test
    void preservesValidRequestIdSetsMdcAndClearsAfterRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestIdFilter.REQUEST_ID_HEADER, "req-checkout_123.45");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                assertEquals("req-checkout_123.45", MDC.get(RequestIdFilter.MDC_KEY));
            }
        });

        assertEquals("req-checkout_123.45", response.getHeader(RequestIdFilter.REQUEST_ID_HEADER));
        assertNull(MDC.get(RequestIdFilter.MDC_KEY));
    }

    @Test
    void replacesUnsafeHeaderAndGeneratesUuidWhenMissing() throws Exception {
        MockHttpServletRequest badRequest = new MockHttpServletRequest();
        badRequest.addHeader(RequestIdFilter.REQUEST_ID_HEADER, "bad\ninjection");
        MockHttpServletResponse badResponse = new MockHttpServletResponse();

        filter.doFilter(badRequest, badResponse, new MockFilterChain());

        String generated = badResponse.getHeader(RequestIdFilter.REQUEST_ID_HEADER);
        assertNotNull(generated);
        assertNotEquals("bad\ninjection", generated);
        assertDoesNotThrow(() -> UUID.fromString(generated));
        assertNull(MDC.get(RequestIdFilter.MDC_KEY));
    }
}
