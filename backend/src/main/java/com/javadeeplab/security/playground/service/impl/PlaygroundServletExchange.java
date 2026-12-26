package com.javadeeplab.security.playground.service.impl;

import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletMapping;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.MappingMatch;

/** Supplies only the servlet operations used by the playground's matcher, firewall and CORS processor. */
final class PlaygroundServletExchange {
    private static final HttpServletMapping DEFAULT_MAPPING = new HttpServletMapping() {
        @Override
        public String getMatchValue() {
            return "";
        }

        @Override
        public String getPattern() {
            return "/";
        }

        @Override
        public String getServletName() {
            return "playground";
        }

        @Override
        public MappingMatch getMappingMatch() {
            return MappingMatch.DEFAULT;
        }
    };

    private PlaygroundServletExchange() {}

    static HttpServletRequest request(String method, String path, HttpHeaders headers) {
        Map<String, Object> attributes = new HashMap<>();
        return (HttpServletRequest) Proxy.newProxyInstance(
                HttpServletRequest.class.getClassLoader(),
                new Class<?>[] {HttpServletRequest.class},
                (proxy, called, args) -> switch (called.getName()) {
                    case "getMethod" -> method;
                    case "getRequestURI", "getServletPath" -> path;
                    case "getContextPath" -> "";
                    case "getPathInfo", "getQueryString", "getContentType", "getCharacterEncoding" -> null;
                    case "getContentLength" -> -1;
                    case "getContentLengthLong" -> -1L;
                    case "getHttpServletMapping" -> DEFAULT_MAPPING;
                    case "getRequestURL" -> new StringBuffer("https://lab.javadeeplab.dev").append(path);
                    case "getScheme" -> "https";
                    case "getServerName" -> "lab.javadeeplab.dev";
                    case "getServerPort" -> 443;
                    case "getHeader" -> headers.getFirst((String) args[0]);
                    case "getHeaderNames" -> Collections.enumeration(headers.headerNames());
                    case "getHeaders" -> Collections.enumeration(headers.getOrDefault((String) args[0], List.of()));
                    case "getAttribute" -> attributes.get((String) args[0]);
                    case "setAttribute" -> {
                        attributes.put((String) args[0], args[1]);
                        yield null;
                    }
                    case "removeAttribute" -> {
                        attributes.remove((String) args[0]);
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(called.getName());
                });
    }

    static final class Response {
        private final HttpHeaders headers = new HttpHeaders();
        private int status = HttpServletResponse.SC_OK;

        HttpHeaders headers() {
            return headers;
        }

        int status() {
            return status;
        }

        HttpServletResponse servletResponse() {
            return (HttpServletResponse) Proxy.newProxyInstance(
                    HttpServletResponse.class.getClassLoader(),
                    new Class<?>[] {HttpServletResponse.class},
                    (proxy, called, args) -> switch (called.getName()) {
                        case "getHeader" -> headers.getFirst((String) args[0]);
                        case "getHeaders" -> headers.getOrDefault((String) args[0], List.of());
                        case "getHeaderNames" -> headers.headerNames();
                        case "addHeader" -> {
                            headers.add((String) args[0], (String) args[1]);
                            yield null;
                        }
                        case "setHeader" -> {
                            headers.set((String) args[0], (String) args[1]);
                            yield null;
                        }
                        case "setStatus" -> {
                            status = (int) args[0];
                            yield null;
                        }
                        case "getOutputStream" -> new DiscardingOutputStream();
                        case "flushBuffer" -> null;
                        default -> throw new UnsupportedOperationException(called.getName());
                    });
        }
    }

    private static final class DiscardingOutputStream extends ServletOutputStream {
        @Override
        public void write(int value) {
            // The playground only observes status and headers.
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setWriteListener(WriteListener listener) {
            throw new UnsupportedOperationException("Asynchronous writes are unused in the playground");
        }
    }
}
