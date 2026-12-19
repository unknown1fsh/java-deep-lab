package com.javadeeplab.trace.instrumentation;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Observes the DispatcherServlet after HandlerMapping resolved a handler (preHandle).
 * Runs only if Spring Security let the request through.
 */
@Component
public class TraceHandlerInterceptor implements HandlerInterceptor {

    private final TraceRecorder recorder;

    public TraceHandlerInterceptor(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!recorder.isActive() || !(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        Object uriVariables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        String controller = handlerMethod.getBeanType().getName();
        String method = handlerMethod.getMethod().getName();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("pattern", pattern);
        data.put("uriVariables", uriVariables);
        data.put("handler", handlerMethod.getBeanType().getSimpleName() + "#" + method);

        recorder.record(TraceRecorder.event(
                        EventType.HANDLER,
                        Layer.DISPATCHER,
                        "DispatcherServlet → " + handlerMethod.getBeanType().getSimpleName() + "#" + method)
                .status(TraceStatus.INFO)
                .className(controller)
                .methodName(method)
                .data(data)
                .explanation("DispatcherServlet, RequestMappingHandlerMapping ile '" + pattern
                        + "' kalıbını eşleştirdi ve handler method'u buldu. HandlerInterceptor.preHandle çalışıyor.")
                .educationalNote("HandlerInterceptor, Filter'dan farklı olarak hangi controller method'unun "
                        + "çalışacağını bilir; ama method argümanları henüz çözülmemiştir."));
        recorder.record(
                TraceRecorder.event(EventType.HANDLER, Layer.DISPATCHER, "HandlerAdapter: RequestMappingHandlerAdapter")
                        .observationType(ObservationType.INFERRED)
                        .className("org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter")
                        .methodName("handle")
                        .explanation(
                                "Handler bir HandlerMethod olduğu için onu RequestMappingHandlerAdapter çağırır: "
                                        + "argument resolver'lar (@RequestBody, @PathVariable…) ve return value handler'lar burada devrededir.")
                        .educationalNote(
                                "INFERRED: adapter seçimini doğrudan hook'lamıyoruz; HandlerMethod tipinden kesin olarak çıkarıyoruz."));
        return true;
    }
}
