package com.ayman.inventorymanagementsystem.config;

import com.ayman.inventorymanagementsystem.security.JwtAuthenticationFilter;
import com.ayman.inventorymanagementsystem.security.JwtTokenValidator;
import com.ayman.inventorymanagementsystem.security.RestAccessDeniedHandler;
import com.ayman.inventorymanagementsystem.security.RestAuthenticationEntryPoint;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import jakarta.servlet.DispatcherType;

import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfiguration {

    private static final List<String> ALLOWED_METHODS =
            List.of("GET", "HEAD", "POST", "PUT", "DELETE");
    private static final List<String> ALLOWED_HEADERS =
            List.of("Authorization", "Content-Type", "Accept");
    private static final long CORS_MAX_AGE_SECONDS = 3600L;

    private final AppCorsProperties corsProperties;

    public SecurityConfiguration(AppCorsProperties corsProperties) {
        this.corsProperties = corsProperties;
    }

    @Bean
    public JwtTokenValidator jwtTokenValidator(AppJwtProperties jwtProperties) {
        return new JwtTokenValidator(jwtProperties);
    }

    @Bean
    public JwtAuthenticationFilter jwtAuthenticationFilter(
            JwtTokenValidator jwtTokenValidator) {

        return new JwtAuthenticationFilter(jwtTokenValidator);
    }

    @Bean
    public RestAuthenticationEntryPoint restAuthenticationEntryPoint() {
        return new RestAuthenticationEntryPoint();
    }

    @Bean
    public RestAccessDeniedHandler restAccessDeniedHandler() {
        return new RestAccessDeniedHandler();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(corsProperties.getAllowedOrigins());
        configuration.setAllowedMethods(ALLOWED_METHODS);
        configuration.setAllowedHeaders(ALLOWED_HEADERS);
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(CORS_MAX_AGE_SECONDS);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtAuthenticationFilter jwtAuthenticationFilter,
            RestAuthenticationEntryPoint restAuthenticationEntryPoint,
            RestAccessDeniedHandler restAccessDeniedHandler,
            CorsConfigurationSource corsConfigurationSource) throws Exception {

        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .sessionManagement(session -> session.sessionCreationPolicy(
                        SessionCreationPolicy.STATELESS
                ))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(restAuthenticationEntryPoint)
                        .accessDeniedHandler(restAccessDeniedHandler))
                .authorizeHttpRequests(authorize -> authorize
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.POST,
                                        "/api/auth/login"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.POST,
                                        "/api/auth/register"
                                )
                        ).permitAll()
                        .requestMatchers(
                                PathPatternRequestMatcher.pathPattern("/api/users"),
                                PathPatternRequestMatcher.pathPattern("/api/users/**")
                        ).hasRole("ADMIN")
                        .requestMatchers(
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.GET,
                                        "/api/settings/personal"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.PUT,
                                        "/api/settings/personal/profile"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.PUT,
                                        "/api/settings/personal/password"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.GET,
                                        "/api/settings/personal/regional"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.PUT,
                                        "/api/settings/personal/regional"
                                )
                        ).authenticated()
                        .requestMatchers(
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.GET,
                                        "/api/settings/company/language"
                                )
                        ).authenticated()
                        .requestMatchers(
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.PUT,
                                        "/api/settings/company/language"
                                )
                        ).hasRole("ADMIN")
                        .requestMatchers(
                                PathPatternRequestMatcher.pathPattern(
                                        "/api/settings"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        "/api/settings/**"
                                )
                        ).denyAll()
                        .requestMatchers(
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.DELETE,
                                        "/api/**"
                                )
                        ).hasRole("ADMIN")
                        .requestMatchers(
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.POST,
                                        "/api/stock-movements/product/*"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.PUT,
                                        "/api/purchases/*/receive"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.PUT,
                                        "/api/sales/*/complete"
                                )
                        ).hasAnyRole("ADMIN", "MANAGER", "STOCK_KEEPER")
                        .requestMatchers(
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.POST,
                                        "/api/categories/**"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.PUT,
                                        "/api/categories/**"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.POST,
                                        "/api/customers/**"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.PUT,
                                        "/api/customers/**"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.POST,
                                        "/api/products/**"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.PUT,
                                        "/api/products/**"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.POST,
                                        "/api/suppliers/**"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.PUT,
                                        "/api/suppliers/**"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.POST,
                                        "/api/purchases/**"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.PUT,
                                        "/api/purchases/**"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.POST,
                                        "/api/sales/**"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.PUT,
                                        "/api/sales/**"
                                )
                        ).hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers(
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.GET,
                                        "/api/reports/**"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.HEAD,
                                        "/api/reports/**"
                                )
                        ).hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers(
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.GET,
                                        "/api/**"
                                ),
                                PathPatternRequestMatcher.pathPattern(
                                        HttpMethod.HEAD,
                                        "/api/**"
                                )
                        ).authenticated()
                        .requestMatchers(
                                PathPatternRequestMatcher.pathPattern("/api/**")
                        ).authenticated()
                        .anyRequest().denyAll())
                .addFilterBefore(
                        jwtAuthenticationFilter,
                        org.springframework.security.web.authentication
                                .UsernamePasswordAuthenticationFilter.class
                );

        return http.build();
    }
}
