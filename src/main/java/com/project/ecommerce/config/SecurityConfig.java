package com.project.ecommerce.config;

import com.project.ecommerce.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenDecoderFactory;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenValidator;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Autowired
    private UserService userService;

    @Autowired
    private MongoOAuth2AuthorizationRequestRepository authorizationRequestRepository;

    @Value("${api.external-service.url:https://sastahai.rajnishsystems.in}")
    private String frontendUrl;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/products/**", "/users/**", "/api/payment/**", "/orders/**", "/login/**", "/oauth2/**", "/api/otp/**").permitAll()
                        .anyRequest().authenticated()
                )
                .oauth2Login(oauth2 -> oauth2
                        .authorizationEndpoint(authorization -> authorization
                                .authorizationRequestRepository(authorizationRequestRepository)
                        )
                        .successHandler((request, response, authentication) -> {
                            String targetUrl = resolveFrontendTargetUrl(request);
                            OAuth2User oauthUser = (OAuth2User) authentication.getPrincipal();
                            String email = oauthUser.getAttribute("email");
                            String name = oauthUser.getAttribute("name");
                            String picture = oauthUser.getAttribute("picture");

                            if (email == null || email.trim().isEmpty()) {
                                String encodedError = URLEncoder.encode("Google account did not provide an email address.", StandardCharsets.UTF_8);
                                response.sendRedirect(targetUrl + "/login?oauthError=" + encodedError);
                                return;
                            }

                            // Synchronize authenticated user with database
                            userService.processOAuthPostLogin(email, name, picture);

                            String encodedEmail = URLEncoder.encode(email.trim().toLowerCase(), StandardCharsets.UTF_8);
                            response.sendRedirect(targetUrl + "/?email=" + encodedEmail);
                        })
                        .failureHandler((request, response, exception) -> {
                            log.error("OAuth2 authentication failed: {}", exception.getMessage(), exception);
                            String targetUrl = resolveFrontendTargetUrl(request);
                            String message = "Google sign-in could not be completed. Please try again.";
                            if (exception instanceof OAuth2AuthenticationException oauthEx && oauthEx.getError() != null) {
                                String errorCode = oauthEx.getError().getErrorCode();
                                String description = oauthEx.getError().getDescription();
                                if ("access_denied".equalsIgnoreCase(errorCode)) {
                                    message = "Google sign-in was cancelled.";
                                } else if (errorCode != null && !errorCode.isBlank()) {
                                    message = description != null && !description.isBlank()
                                            ? "Google sign-in failed (" + errorCode + "): " + description
                                            : "Google sign-in failed (" + errorCode + ").";
                                }
                            }
                            String encodedError = URLEncoder.encode(message, StandardCharsets.UTF_8);
                            response.sendRedirect(targetUrl + "/login?oauthError=" + encodedError);
                        })
                );

        return http.build();
    }

    private String resolveFrontendTargetUrl(HttpServletRequest request) {
        Object attrOrigin = request.getAttribute(MongoOAuth2AuthorizationRequestRepository.OAUTH_FRONTEND_ORIGIN_ATTR);
        if (attrOrigin instanceof String originStr) {
            String validated = MongoOAuth2AuthorizationRequestRepository.extractSafeOrigin(originStr);
            if (validated != null) {
                return validated;
            }
        }

        String stateParam = request.getParameter("state");
        String originFromState = authorizationRequestRepository.consumeFrontendOriginByState(stateParam);
        if (originFromState != null) {
            return originFromState;
        }

        String defaultUrl = frontendUrl.contains(",") ? frontendUrl.split(",")[0].trim() : frontendUrl.trim();
        return defaultUrl.endsWith("/") ? defaultUrl.substring(0, defaultUrl.length() - 1) : defaultUrl;
    }

    @Bean
    public JwtDecoderFactory<ClientRegistration> idTokenDecoderFactory() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(20));
        requestFactory.setReadTimeout(Duration.ofSeconds(30));

        RestTemplate jwkRestTemplate = new RestTemplate(requestFactory);
        ClientHttpRequestInterceptor retryOnceOnIo = (request, body, execution) -> {
            try {
                return execution.execute(request, body);
            } catch (IOException firstError) {
                log.warn("Retrying JWK fetch for {} after transient error: {}", request.getURI(), firstError.getMessage());
                return execution.execute(request, body);
            }
        };
        jwkRestTemplate.setInterceptors(List.of(retryOnceOnIo));

        Cache jwkCache = new ConcurrentMapCache("oidc-jwks");
        OidcIdTokenDecoderFactory fallbackFactory = new OidcIdTokenDecoderFactory();

        return clientRegistration -> {
            String jwkSetUri = clientRegistration.getProviderDetails().getJwkSetUri();
            if (!StringUtils.hasText(jwkSetUri)) {
                return fallbackFactory.createDecoder(clientRegistration);
            }
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri)
                    .restOperations(jwkRestTemplate)
                    .cache(jwkCache)
                    .build();
            decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                    new JwtTimestampValidator(),
                    new OidcIdTokenValidator(clientRegistration)
            ));
            decoder.setClaimSetConverter(OidcIdTokenDecoderFactory.createDefaultClaimTypeConverter());
            return decoder;
        };
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        // Allow both local development and live production domains with credentials
        configuration.setAllowedOriginPatterns(Arrays.asList(
                "http://localhost:*",
                "http://127.0.0.1:*",
                "https://*.rajnishsystems.in",
                "https://sastahai.rajnishsystems.in",
                "https://*.vercel.app"
        ));

        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        configuration.setAllowedHeaders(Arrays.asList("Authorization", "Content-Type", "Accept", "X-User-Id", "X-Requested-With"));
        configuration.setExposedHeaders(Arrays.asList("Authorization", "Content-Type"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
