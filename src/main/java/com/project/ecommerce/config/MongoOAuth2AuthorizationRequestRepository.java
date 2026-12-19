package com.project.ecommerce.config;

import com.project.ecommerce.model.OAuth2AuthorizationRequestRecord;
import com.project.ecommerce.repo.OAuth2AuthorizationRequestRecordRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.HashMap;
import java.util.HashSet;

/**
 * Persists OAuth2 authorization requests in MongoDB keyed by OAuth2 state
 * so callbacks succeed even without sticky HttpSession cookies.
 */
@Component
public class MongoOAuth2AuthorizationRequestRepository implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    public static final String OAUTH_FRONTEND_ORIGIN_ATTR = "OAUTH2_FRONTEND_ORIGIN";
    private static final long AUTH_REQUEST_TTL_MS = 15 * 60 * 1000L;

    private final OAuth2AuthorizationRequestRecordRepository repository;

    public MongoOAuth2AuthorizationRequestRepository(OAuth2AuthorizationRequestRecordRepository repository) {
        this.repository = repository;
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        String state = request.getParameter("state");
        if (state == null || state.isBlank()) {
            return null;
        }
        return repository.findById(state)
                .filter(record -> System.currentTimeMillis() <= record.getExpiresAtEpochMs())
                .map(record -> toOAuth2AuthorizationRequest(record, request))
                .orElse(null);
    }

    @Override
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest authorizationRequest,
                                         HttpServletRequest request,
                                         HttpServletResponse response) {
        if (authorizationRequest == null) {
            String state = request.getParameter("state");
            if (state != null && !state.isBlank()) {
                repository.deleteById(state);
            }
            return;
        }

        OAuth2AuthorizationRequestRecord record = new OAuth2AuthorizationRequestRecord();
        record.setState(authorizationRequest.getState());
        record.setAuthorizationUri(authorizationRequest.getAuthorizationUri());
        record.setClientId(authorizationRequest.getClientId());
        record.setRedirectUri(authorizationRequest.getRedirectUri());
        record.setScopes(authorizationRequest.getScopes() != null
                ? new HashSet<>(authorizationRequest.getScopes())
                : new HashSet<>());
        record.setAdditionalParameters(authorizationRequest.getAdditionalParameters() != null
                ? new HashMap<>(authorizationRequest.getAdditionalParameters())
                : new HashMap<>());
        record.setAttributes(authorizationRequest.getAttributes() != null
                ? new HashMap<>(authorizationRequest.getAttributes())
                : new HashMap<>());
        record.setAuthorizationRequestUri(authorizationRequest.getAuthorizationRequestUri());
        record.setFrontendOrigin(resolveIncomingFrontendOrigin(request));
        record.setExpiresAtEpochMs(System.currentTimeMillis() + AUTH_REQUEST_TTL_MS);

        repository.save(record);
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request,
                                                                   HttpServletResponse response) {
        String state = request.getParameter("state");
        if (state == null || state.isBlank()) {
            return null;
        }
        OAuth2AuthorizationRequestRecord record = repository.findById(state).orElse(null);
        if (record == null) {
            return null;
        }
        repository.deleteById(state);
        if (System.currentTimeMillis() > record.getExpiresAtEpochMs()) {
            return null;
        }
        return toOAuth2AuthorizationRequest(record, request);
    }

    public String consumeFrontendOriginByState(String state) {
        if (state == null || state.isBlank()) {
            return null;
        }
        OAuth2AuthorizationRequestRecord record = repository.findById(state).orElse(null);
        if (record == null) {
            return null;
        }
        repository.deleteById(state);
        return extractSafeOrigin(record.getFrontendOrigin());
    }

    private OAuth2AuthorizationRequest toOAuth2AuthorizationRequest(OAuth2AuthorizationRequestRecord record,
                                                                     HttpServletRequest request) {
        if (record.getFrontendOrigin() != null && !record.getFrontendOrigin().isBlank()) {
            request.setAttribute(OAUTH_FRONTEND_ORIGIN_ATTR, record.getFrontendOrigin());
        }
        OAuth2AuthorizationRequest.Builder builder = OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri(record.getAuthorizationUri())
                .clientId(record.getClientId())
                .redirectUri(record.getRedirectUri())
                .state(record.getState());
        if (record.getScopes() != null) {
            builder.scopes(record.getScopes());
        }
        if (record.getAdditionalParameters() != null) {
            builder.additionalParameters(record.getAdditionalParameters());
        }
        if (record.getAttributes() != null) {
            builder.attributes(attrs -> attrs.putAll(record.getAttributes()));
        }
        if (record.getAuthorizationRequestUri() != null) {
            builder.authorizationRequestUri(record.getAuthorizationRequestUri());
        }
        return builder.build();
    }

    private String resolveIncomingFrontendOrigin(HttpServletRequest request) {
        String candidate = extractSafeOrigin(request.getParameter("frontend_origin"));
        if (candidate == null) {
            candidate = extractSafeOrigin(request.getHeader("Origin"));
        }
        if (candidate == null) {
            candidate = extractSafeOrigin(request.getHeader("Referer"));
        }
        return candidate;
    }

    public static String extractSafeOrigin(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return null;
        }
        try {
            URI uri = URI.create(rawUrl.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null) {
                return null;
            }
            String lowerScheme = scheme.toLowerCase();
            String lowerHost = host.toLowerCase();
            boolean isLocal = ("http".equals(lowerScheme) || "https".equals(lowerScheme))
                    && ("localhost".equals(lowerHost) || "127.0.0.1".equals(lowerHost));
            boolean isAllowedProd = "https".equals(lowerScheme)
                    && ("rajnishsystems.in".equals(lowerHost)
                    || lowerHost.endsWith(".rajnishsystems.in")
                    || lowerHost.endsWith(".vercel.app"));
            if (!isLocal && !isAllowedProd) {
                return null;
            }
            int port = uri.getPort();
            return port > 0 ? lowerScheme + "://" + lowerHost + ":" + port : lowerScheme + "://" + lowerHost;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
