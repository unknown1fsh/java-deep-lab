package com.javadeeplab.trace.instrumentation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.security.authentication.AuthenticationObservationContext;
import org.springframework.security.authorization.AuthorizationObservationContext;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;

/**
 * Turns Spring Security's own Micrometer observations into trace events. This is real observation of the
 * configured filter chain — we do not hard-code a list of filters and pretend they ran.
 * <ul>
 *   <li>{@code spring.security.filterchains}: one observation event per filter ("before &lt;Filter&gt;")</li>
 *   <li>{@code spring.security.authentications}: AuthenticationManager result</li>
 *   <li>{@code spring.security.authorizations}: AuthorizationManager decision (URL or method level)</li>
 * </ul>
 */
@Component
public class SecurityObservationHandler implements ObservationHandler<Observation.Context> {

    private static final String SECURITY_PACKAGE = "org.springframework.security";

    private final TraceRecorder recorder;

    public SecurityObservationHandler(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public boolean supportsContext(Observation.Context context) {
        // The observation name is not yet set when handlers are selected, so match on the context type.
        return context.getClass().getName().startsWith(SECURITY_PACKAGE);
    }

    @Override
    public void onEvent(Observation.Event event, Observation.Context context) {
        if (!recorder.isActive() || !context.getClass().getSimpleName().equals("FilterChainObservationContext")) {
            return;
        }
        // Spring Security emits e.g. name="authentication.bearer.before", contextualName="before
        // BearerTokenAuthenticationFilter".
        String contextual = event.getContextualName();
        if (contextual == null || !contextual.startsWith("before ")) {
            return;
        }
        String filter = contextual.substring("before ".length());
        recorder.record(TraceRecorder.event(EventType.SECURITY, Layer.SECURITY, filter)
                .status(TraceStatus.INFO)
                .className(filter)
                .methodName("doFilter")
                .data(Map.of("filter", filter, "observationEvent", event.getName()))
                .explanation("Spring Security filtresi çalıştı: " + filter + ".")
                .educationalNote(filterNote(filter)));
    }

    @Override
    public void onStop(Observation.Context context) {
        if (!recorder.isActive()) {
            return;
        }
        if (context instanceof AuthenticationObservationContext authContext) {
            recordAuthentication(authContext);
        } else if (context instanceof AuthorizationObservationContext<?> authzContext) {
            recordAuthorization(authzContext);
        }
    }

    private void recordAuthentication(AuthenticationObservationContext context) {
        Authentication result = context.getAuthenticationResult();
        boolean success = context.getError() == null && result != null && result.isAuthenticated();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("authenticationRequestType", typeName(context.getAuthenticationRequest()));
        data.put(
                "authenticationManager",
                context.getAuthenticationManagerClass() == null
                        ? null
                        : context.getAuthenticationManagerClass().getSimpleName());
        if (result != null) {
            data.put("principal", result.getName());
            data.put("authorities", authorities(result));
        }
        if (context.getError() != null) {
            data.put("error", context.getError().getClass().getSimpleName());
        }
        recorder.record(TraceRecorder.event(
                        EventType.SECURITY,
                        Layer.SECURITY,
                        success ? "Authentication succeeded" : "Authentication failed")
                .status(success ? TraceStatus.SUCCESS : TraceStatus.FAILED)
                .className(SECURITY_PACKAGE + ".authentication.ProviderManager")
                .methodName("authenticate")
                .data(data)
                .explanation(
                        success
                                ? "AuthenticationManager kimliği doğruladı; SecurityContext'e Authentication yerleşti."
                                : "Kimlik doğrulanamadı → bu istek 401 ile sonuçlanacak.")
                .educationalNote("Authentication = 'Sen kimsin?'. Başarısızlık 401 Unauthorized üretir; "
                        + "credential'lar asla trace'e yazılmaz."));
    }

    private void recordAuthorization(AuthorizationObservationContext<?> context) {
        AuthorizationResult decision = context.getAuthorizationResult();
        boolean granted = context.getError() == null && decision != null && decision.isGranted();
        Object secured = context.getObject();
        String target = secured == null ? "unknown" : secured.getClass().getSimpleName();
        boolean methodLevel = target.contains("MethodInvocation");
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("securedObject", target);
        data.put("level", methodLevel ? "METHOD (@PreAuthorize)" : "URL (AuthorizationFilter)");
        data.put("decision", decision == null ? null : decision.toString());
        if (context.getAuthentication() != null) {
            data.put("principal", context.getAuthentication().getName());
            data.put("authorities", authorities(context.getAuthentication()));
        }
        recorder.record(TraceRecorder.event(
                        EventType.SECURITY,
                        Layer.SECURITY,
                        (granted ? "Authorization granted" : "Authorization denied")
                                + (methodLevel ? " (method)" : " (URL)"))
                .status(granted ? TraceStatus.SUCCESS : TraceStatus.FAILED)
                .className(SECURITY_PACKAGE + ".authorization.AuthorizationManager")
                .methodName("authorize")
                .data(data)
                .explanation(
                        granted
                                ? "AuthorizationManager erişime izin verdi."
                                : "Kimlik doğrulanmış olabilir ama gerekli yetki yok → 403 Forbidden (anonimse 401).")
                .educationalNote("Authorization = 'Bunu yapmaya iznin var mı?'. URL seviyesinde AuthorizationFilter, "
                        + "method seviyesinde @PreAuthorize proxy'si karar verir."));
    }

    private static String typeName(Object value) {
        return value == null ? null : value.getClass().getSimpleName();
    }

    private static String authorities(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .sorted()
                .collect(Collectors.joining(", "));
    }

    private static String filterNote(String filter) {
        return switch (filter) {
            case "BearerTokenAuthenticationFilter" ->
                "Authorization: Bearer header'ını okur, JwtDecoder ile imza/süre doğrular, Authentication üretir.";
            case "AnonymousAuthenticationFilter" ->
                "SecurityContext hâlâ boşsa AnonymousAuthenticationToken koyar; böylece 'anonim' de bir kimliktir.";
            case "ExceptionTranslationFilter" ->
                "Sonraki filtrelerden gelen AuthenticationException → 401, AccessDeniedException → 403'e çevirir.";
            case "AuthorizationFilter" -> "URL tabanlı kuralları (authorizeHttpRequests) uygular.";
            case "SecurityContextHolderFilter" -> "SecurityContext'i request başında yükler, sonunda temizler.";
            case "CorsFilter" -> "Cross-origin isteklerde preflight ve izinli origin kontrolü yapar.";
            case "DisableEncodeUrlFilter" -> "Session id'nin URL'e (;jsessionid=) yazılmasını engeller.";
            case "WebAsyncManagerIntegrationFilter" ->
                "SecurityContext'i Spring MVC async işlemlerine (Callable, SSE) taşır.";
            case "HeaderWriterFilter" ->
                "Güvenlik header'larını ekler: X-Content-Type-Options, X-Frame-Options, Cache-Control…";
            case "LogoutFilter" -> "Logout URL'i ile eşleşirse oturumu sonlandırır; diğer isteklerde geçer.";
            case "OAuth2ProtectedResourceMetadataFilter" ->
                "RFC 9728 korumalı kaynak metadata endpoint'ini sunar; diğer isteklerde geçer.";
            case "RequestCacheAwareFilter" ->
                "Login sonrası yönlendirme için kaydedilmiş isteği geri yükler (stateless API'de etkisiz).";
            case "SecurityContextHolderAwareRequestFilter" ->
                "HttpServletRequest'i sarar: request.isUserInRole(), getRemoteUser() Spring Security'ye bağlanır.";
            case "SessionManagementFilter" ->
                "Session fixation ve eşzamanlı oturum kurallarını uygular (STATELESS'ta minimal).";
            default -> "Spring Security filter zincirinin bir halkası.";
        };
    }
}
