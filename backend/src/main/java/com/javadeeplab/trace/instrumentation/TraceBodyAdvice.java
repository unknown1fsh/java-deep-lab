package com.javadeeplab.trace.instrumentation;

import java.lang.reflect.Type;
import java.util.Map;

import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

/**
 * Observes HTTP message conversion: JSON → request DTO (after Jackson read) and response object → JSON
 * (right before the selected HttpMessageConverter writes).
 */
public final class TraceBodyAdvice {

    private TraceBodyAdvice() {}

    private static boolean isSensitivePath(String path) {
        return path != null && path.startsWith("/api/v1/auth");
    }

    @ControllerAdvice
    public static class RequestAdvice extends RequestBodyAdviceAdapter {

        private final TraceRecorder recorder;

        public RequestAdvice(TraceRecorder recorder) {
            this.recorder = recorder;
        }

        @Override
        public boolean supports(
                MethodParameter parameter, Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
            return recorder.isActive();
        }

        @Override
        public Object afterBodyRead(
                Object body,
                HttpInputMessage inputMessage,
                MethodParameter parameter,
                Type targetType,
                Class<? extends HttpMessageConverter<?>> converterType) {
            boolean sensitive = parameter.getContainingClass().getName().contains(".identity.");
            recorder.record(TraceRecorder.event(
                            EventType.BODY_READ,
                            Layer.DISPATCHER,
                            "JSON → " + parameter.getParameterType().getSimpleName())
                    .status(TraceStatus.SUCCESS)
                    .className(parameter.getParameterType().getName())
                    .inputSummary(
                            sensitive
                                    ? "(credentials gizlendi)"
                                    : recorder.sanitizer().summarize(body))
                    .data(Map.of(
                            "converter",
                            converterType.getSimpleName(),
                            "targetType",
                            parameter.getParameterType().getSimpleName()))
                    .explanation(converterType.getSimpleName() + " gövdeyi "
                            + parameter.getParameterType().getSimpleName()
                            + " nesnesine deserialize etti (RequestResponseBodyMethodProcessor).")
                    .educationalNote("Bean Validation (@Valid) bu adımdan HEMEN SONRA, controller method'u "
                            + "çağrılmadan önce çalışır."));
            return body;
        }
    }

    @ControllerAdvice
    public static class ResponseAdvice implements ResponseBodyAdvice<Object> {

        private final TraceRecorder recorder;

        public ResponseAdvice(TraceRecorder recorder) {
            this.recorder = recorder;
        }

        @Override
        public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
            return recorder.isActive();
        }

        @Override
        public Object beforeBodyWrite(
                Object body,
                MethodParameter returnType,
                MediaType selectedContentType,
                Class<? extends HttpMessageConverter<?>> selectedConverterType,
                ServerHttpRequest request,
                ServerHttpResponse response) {
            String path = request.getURI().getPath();
            recorder.record(TraceRecorder.event(
                            EventType.SERIALIZATION,
                            Layer.SERIALIZATION,
                            (body == null ? "void" : body.getClass().getSimpleName()) + " → " + selectedContentType)
                    .status(TraceStatus.SUCCESS)
                    .className(body == null ? null : body.getClass().getName())
                    .outputSummary(
                            isSensitivePath(path)
                                    ? "(token yanıtı gizlendi)"
                                    : recorder.sanitizer().summarize(body))
                    .data(Map.of(
                            "converter",
                            selectedConverterType.getSimpleName(),
                            "contentType",
                            String.valueOf(selectedContentType)))
                    .explanation(selectedConverterType.getSimpleName() + " seçildi (content negotiation: Accept → "
                            + selectedContentType + "). Nesne şimdi JSON'a yazılacak.")
                    .educationalNote("Entity yerine DTO dönmek; lazy ilişkilerin serialization sırasında "
                            + "LazyInitializationException ya da istenmeyen SQL tetiklemesini önler."));
            return body;
        }
    }
}
