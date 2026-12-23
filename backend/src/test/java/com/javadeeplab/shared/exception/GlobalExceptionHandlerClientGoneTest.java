package com.javadeeplab.shared.exception;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;

import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

import com.javadeeplab.trace.service.TraceRecorder;

/** A client that closed its SSE stream is not a server error: nothing is written, logged as an error or traced. */
class GlobalExceptionHandlerClientGoneTest {

    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new ClientGoneController())
            .setControllerAdvice(
                    new GlobalExceptionHandler(recorder, new ProblemDetailFactory(new StaticMessageSource())))
            .build();

    @Test
    void clientDisconnectIsResolvedQuietly() throws Exception {
        mvc.perform(get("/gone")).andExpect(status().isOk()).andExpect(content().string(""));
        verifyNoInteractions(recorder);
    }

    @RestController
    static class ClientGoneController {
        @GetMapping("/gone")
        String gone() throws AsyncRequestNotUsableException {
            throw new AsyncRequestNotUsableException(
                    "ServletResponse failed to flushBuffer", new IOException("Broken pipe"));
        }
    }
}
