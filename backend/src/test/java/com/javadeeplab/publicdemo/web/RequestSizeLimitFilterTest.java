package com.javadeeplab.publicdemo.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.javadeeplab.publicdemo.config.PublicDemoProperties;
import com.javadeeplab.shared.exception.RequestBodyTooLargeException;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;

class RequestSizeLimitFilterTest {

    private final ProblemResponseWriter problems = mock(ProblemResponseWriter.class);
    private final RequestSizeLimitFilter filter = new RequestSizeLimitFilter(
            new PublicDemoProperties(true, Duration.ofMinutes(15), 10, null, null), problems);

    /** A chunked body has no Content-Length to reject up front; reading past the limit must fail as "too large". */
    @Test
    void aBodyWithoutLengthIsCutOffWhileItIsRead() throws Exception {
        MockHttpServletRequest request = chunked("01234567890123456789");
        MockFilterChain chain = new MockFilterChain() {
            @Override
            public void doFilter(ServletRequest req, ServletResponse res) {
                assertThatThrownBy(() -> {
                            try (InputStream in = ((HttpServletRequest) req).getInputStream()) {
                                in.readAllBytes();
                            }
                        })
                        .isInstanceOf(RequestBodyTooLargeException.class);
            }
        };

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        verifyNoInteractions(problems);
    }

    @Test
    void aSmallBodyWithoutLengthPassesUnchanged() throws Exception {
        MockFilterChain chain = new MockFilterChain() {
            @Override
            public void doFilter(ServletRequest req, ServletResponse res) throws IOException {
                assertThat(((HttpServletRequest) req).getInputStream().readAllBytes())
                        .hasSize(10);
            }
        };

        filter.doFilter(chunked("0123456789"), new MockHttpServletResponse(), chain);
    }

    private static MockHttpServletRequest chunked(String body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/products") {
            @Override
            public long getContentLengthLong() {
                return -1;
            }
        };
        request.setContent(body.getBytes());
        return request;
    }
}
