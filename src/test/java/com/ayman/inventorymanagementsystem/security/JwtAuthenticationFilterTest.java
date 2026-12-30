package com.ayman.inventorymanagementsystem.security;

import com.ayman.inventorymanagementsystem.CapturedLogs;
import com.ayman.inventorymanagementsystem.entity.Role;
import com.nimbusds.jose.JWSAlgorithm;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetails;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class JwtAuthenticationFilterTest {

    private final JwtAuthenticationFilter filter =
            new JwtAuthenticationFilter(JwtTestSupport.validator());

    @BeforeEach
    void clearBefore() {
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void clearAfter() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void validBearerHeaderAuthenticatesMinimalPrincipal() throws Exception {
        MockFilterChain chain = filterRequest(
                "Bearer " + JwtTestSupport.validToken(),
                null,
                null
        );

        assertThat(chain.getRequest()).isNotNull();

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        assertThat(authentication).isNotNull();
        assertThat(authentication.isAuthenticated()).isTrue();
        assertThat(authentication.getPrincipal())
                .isEqualTo(new AuthenticatedUser(42L, "alice.admin", Role.MANAGER));
        assertThat(authentication.getCredentials()).isNull();
        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_MANAGER");
        assertThat(authentication.getDetails())
                .isInstanceOf(WebAuthenticationDetails.class);
    }

    @Test
    void bearerSchemeMatchIsCaseInsensitive() throws Exception {
        filterRequest(
                "bearer " + JwtTestSupport.validToken(),
                null,
                null
        );

        assertThat(SecurityContextHolder.getContext().getAuthentication())
                .isNotNull();
    }

    @Test
    void invalidSignatureLeavesRequestUnauthenticated() throws Exception {
        String token = JwtTestSupport.sign(
                JWSAlgorithm.HS256,
                JwtTestSupport.differentSecret(),
                JwtTestSupport.validClaims()
        );

        MockFilterChain chain = filterRequest(
                "Bearer " + token,
                null,
                null
        );

        assertThat(chain.getRequest()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication())
                .isNull();
    }

    @Test
    void wrongAlgorithmLeavesRequestUnauthenticated() throws Exception {
        String token = JwtTestSupport.sign(
                JWSAlgorithm.HS384,
                JwtTestSupport.SECRET_BYTES,
                JwtTestSupport.validClaims()
        );

        filterRequest("Bearer " + token, null, null);

        assertThat(SecurityContextHolder.getContext().getAuthentication())
                .isNull();
    }

    @Test
    void expiredTokenLeavesRequestUnauthenticated() throws Exception {
        String token = JwtTestSupport.token(JwtTestSupport.baseClaims(
                JwtTestSupport.NOW.minusSeconds(60),
                JwtTestSupport.NOW.minusSeconds(1)
        ));

        filterRequest("Bearer " + token, null, null);

        assertThat(SecurityContextHolder.getContext().getAuthentication())
                .isNull();
    }

    @Test
    void futureIssuedAtTokenLeavesRequestUnauthenticated() throws Exception {
        String token = JwtTestSupport.token(JwtTestSupport.baseClaims(
                JwtTestSupport.NOW.plusSeconds(1),
                JwtTestSupport.NOW.plusSeconds(1800)
        ));

        filterRequest("Bearer " + token, null, null);

        assertThat(SecurityContextHolder.getContext().getAuthentication())
                .isNull();
    }

    @Test
    void wrongIssuerOrMissingClaimsLeaveRequestUnauthenticated()
            throws Exception {

        Map<String, Object> wrongIssuer = JwtTestSupport.validClaims();
        wrongIssuer.put("iss", "another-issuer");
        filterRequest("Bearer " + JwtTestSupport.token(wrongIssuer), null, null);
        assertThat(SecurityContextHolder.getContext().getAuthentication())
                .isNull();

        Map<String, Object> missingRole = JwtTestSupport.validClaims();
        missingRole.remove("role");
        filterRequest("Bearer " + JwtTestSupport.token(missingRole), null, null);
        assertThat(SecurityContextHolder.getContext().getAuthentication())
                .isNull();

        Map<String, Object> missingJwtId = JwtTestSupport.validClaims();
        missingJwtId.remove("jti");
        filterRequest(
                "Bearer " + JwtTestSupport.token(missingJwtId),
                null,
                null
        );
        assertThat(SecurityContextHolder.getContext().getAuthentication())
                .isNull();
    }

    @Test
    void malformedAuthorizationHeadersAreIgnored() throws Exception {
        String token = JwtTestSupport.validToken();

        for (String header : List.of(
                "Bearer",
                "Bearer ",
                "Bearer  " + token,
                "Bearer " + token + " extra",
                "Bearer\t" + token,
                "Bearer " + token + "\r\nX-Injected: value",
                "Basic " + token,
                "Token " + token,
                token)) {

            MockFilterChain chain = filterRequest(header, null, null);

            assertThat(chain.getRequest()).isNotNull();
            assertThat(SecurityContextHolder.getContext().getAuthentication())
                    .as("Header: %s", header)
                    .isNull();
        }
    }

    @Test
    void tokenInQueryParameterOrCookieIsIgnored() throws Exception {
        String token = JwtTestSupport.validToken();

        MockFilterChain queryChain = filterRequest(null, token, null);
        assertThat(queryChain.getRequest()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication())
                .isNull();

        MockFilterChain cookieChain = filterRequest(null, null, token);
        assertThat(cookieChain.getRequest()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication())
                .isNull();
    }

    @Test
    void existingAuthenticationIsNotOverwritten() throws Exception {
        AuthenticatedUser existingPrincipal =
                new AuthenticatedUser(99L, "existing.user", Role.ADMIN);
        UsernamePasswordAuthenticationToken existingAuthentication =
                new UsernamePasswordAuthenticationToken(
                        existingPrincipal,
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
                );
        SecurityContextHolder.getContext()
                .setAuthentication(existingAuthentication);

        filterRequest("Bearer " + JwtTestSupport.validToken(), null, null);

        assertThat(SecurityContextHolder.getContext().getAuthentication())
                .isSameAs(existingAuthentication);
    }

    @Test
    void filterNeverLogsTokensOrSigningSecrets() throws Exception {
        String validToken = JwtTestSupport.validToken();
        String invalidToken = JwtTestSupport.sign(
                JWSAlgorithm.HS256,
                JwtTestSupport.differentSecret(),
                JwtTestSupport.validClaims()
        );

        try (CapturedLogs logs = new CapturedLogs()) {
            filterRequest("Bearer " + validToken, null, null);
            SecurityContextHolder.clearContext();
            filterRequest("Bearer " + invalidToken, null, null);

            assertThat(logs.messages()).doesNotContain(
                    validToken,
                    invalidToken,
                    JwtTestSupport.ENCODED_SECRET
            );
        }
    }

    private MockFilterChain filterRequest(
            String authorization,
            String queryToken,
            String cookieToken) throws Exception {

        MockHttpServletRequest request =
                new MockHttpServletRequest("GET", "/api/products");

        if (authorization != null) {
            request.addHeader("Authorization", authorization);
        }
        if (queryToken != null) {
            request.setParameter("access_token", queryToken);
        }
        if (cookieToken != null) {
            request.setCookies(new Cookie("access_token", cookieToken));
        }

        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        return chain;
    }
}
