package com.project.ecommerce.config;

import com.project.ecommerce.model.OAuth2AuthorizationRequestRecord;
import com.project.ecommerce.repo.OAuth2AuthorizationRequestRecordRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MongoOAuth2AuthorizationRequestRepositoryTest {

    @Mock
    private OAuth2AuthorizationRequestRecordRepository recordRepository;

    private MongoOAuth2AuthorizationRequestRepository authRequestRepo;

    @BeforeEach
    void setUp() {
        authRequestRepo = new MongoOAuth2AuthorizationRequestRepository(recordRepository);
    }

    @Test
    @DisplayName("Should persist and restore OAuth2AuthorizationRequest and validated frontendOrigin by state")
    void testSaveAndRemoveAuthorizationRequest() {
        OAuth2AuthorizationRequest authRequest = OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
                .clientId("client_123")
                .redirectUri("http://localhost:8080/login/oauth2/code/google")
                .scopes(Set.of("openid", "profile", "email"))
                .state("state_abc")
                .build();

        MockHttpServletRequest initRequest = new MockHttpServletRequest();
        initRequest.setParameter("frontend_origin", "http://localhost:5173");
        MockHttpServletResponse response = new MockHttpServletResponse();

        authRequestRepo.saveAuthorizationRequest(authRequest, initRequest, response);

        ArgumentCaptor<OAuth2AuthorizationRequestRecord> captor =
                ArgumentCaptor.forClass(OAuth2AuthorizationRequestRecord.class);
        verify(recordRepository).save(captor.capture());

        OAuth2AuthorizationRequestRecord saved = captor.getValue();
        assertEquals("state_abc", saved.getState());
        assertEquals("http://localhost:5173", saved.getFrontendOrigin());

        when(recordRepository.findById("state_abc")).thenReturn(Optional.of(saved));

        MockHttpServletRequest callbackRequest = new MockHttpServletRequest();
        callbackRequest.setParameter("state", "state_abc");

        OAuth2AuthorizationRequest restored = authRequestRepo.removeAuthorizationRequest(callbackRequest, response);

        assertNotNull(restored);
        assertEquals("state_abc", restored.getState());
        assertEquals("http://localhost:5173",
                callbackRequest.getAttribute(MongoOAuth2AuthorizationRequestRepository.OAUTH_FRONTEND_ORIGIN_ATTR));
        verify(recordRepository).deleteById("state_abc");
    }

    @Test
    @DisplayName("Should reject unsafe external frontend origins")
    void testExtractSafeOrigin() {
        assertEquals("http://localhost:5173",
                MongoOAuth2AuthorizationRequestRepository.extractSafeOrigin("http://localhost:5173/login"));
        assertEquals("https://sastahai.rajnishsystems.in",
                MongoOAuth2AuthorizationRequestRepository.extractSafeOrigin("https://sastahai.rajnishsystems.in"));
        assertNull(MongoOAuth2AuthorizationRequestRepository.extractSafeOrigin("https://evil.example.com"));
    }
}
