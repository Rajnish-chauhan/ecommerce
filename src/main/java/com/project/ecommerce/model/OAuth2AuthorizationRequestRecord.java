package com.project.ecommerce.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.Map;
import java.util.Set;

@Document(collection = "oauth2_auth_requests")
public class OAuth2AuthorizationRequestRecord {

    @Id
    private String state;
    private String authorizationUri;
    private String clientId;
    private String redirectUri;
    private Set<String> scopes;
    private Map<String, Object> additionalParameters;
    private Map<String, Object> attributes;
    private String authorizationRequestUri;
    private String frontendOrigin;
    private long expiresAtEpochMs;

    public String getState() { return state; }
    public void setState(String state) { this.state = state; }

    public String getAuthorizationUri() { return authorizationUri; }
    public void setAuthorizationUri(String authorizationUri) { this.authorizationUri = authorizationUri; }

    public String getClientId() { return clientId; }
    public void setClientId(String clientId) { this.clientId = clientId; }

    public String getRedirectUri() { return redirectUri; }
    public void setRedirectUri(String redirectUri) { this.redirectUri = redirectUri; }

    public Set<String> getScopes() { return scopes; }
    public void setScopes(Set<String> scopes) { this.scopes = scopes; }

    public Map<String, Object> getAdditionalParameters() { return additionalParameters; }
    public void setAdditionalParameters(Map<String, Object> additionalParameters) { this.additionalParameters = additionalParameters; }

    public Map<String, Object> getAttributes() { return attributes; }
    public void setAttributes(Map<String, Object> attributes) { this.attributes = attributes; }

    public String getAuthorizationRequestUri() { return authorizationRequestUri; }
    public void setAuthorizationRequestUri(String authorizationRequestUri) { this.authorizationRequestUri = authorizationRequestUri; }

    public String getFrontendOrigin() { return frontendOrigin; }
    public void setFrontendOrigin(String frontendOrigin) { this.frontendOrigin = frontendOrigin; }

    public long getExpiresAtEpochMs() { return expiresAtEpochMs; }
    public void setExpiresAtEpochMs(long expiresAtEpochMs) { this.expiresAtEpochMs = expiresAtEpochMs; }
}
