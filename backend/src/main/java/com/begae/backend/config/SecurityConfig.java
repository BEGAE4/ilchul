package com.begae.backend.config;

import com.begae.backend.global.filter.JwtFilter;
import com.begae.backend.global.handler.JwtAccessDeniedHandler;
import com.begae.backend.global.handler.JwtAuthenticationFailEntryPoint;
import com.begae.backend.global.handler.CustomOauth2SuccessHandler;
import com.begae.backend.global.handler.CustomOauth2FailureHandler;
import com.begae.backend.global.security.principal.CustomUserDetailsService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final CustomUserDetailsService kakaoUserDetailsService;
    private final CustomOauth2SuccessHandler customOauth2SuccessHandler;
    private final CustomOauth2FailureHandler customOauth2FailureHandler;
    private final JwtFilter jwtFilter;
    private final JwtAuthenticationFailEntryPoint jwtAuthenticationFailEntryPoint;
    private final JwtAccessDeniedHandler jwtAccessDeniedHandler;

    @Bean
    @Order(1)
    public SecurityFilterChain swaggerSecurityFilterChain(HttpSecurity http) throws Exception {
        return http
                .securityMatcher("/swagger-ui/**", "/v3/api-docs/**", "/swagger-ui.html")
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .httpBasic(basic -> basic.authenticationEntryPoint((request, response, authException) -> {
                    response.setHeader("WWW-Authenticate", "Basic realm=\"Swagger UI\"");
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                }))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain filterChain (HttpSecurity http) throws Exception {
        return http
                .cors(Customizer.withDefaults())
                .csrf((auth) -> auth.disable())
                .authorizeHttpRequests((auth) -> auth
                        .requestMatchers(
                                "/",
                                "/actuator/health",
                                "/api/sign/**",
                                "/oauth2/**",
                                "/login/oauth2/**"
                        ).permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/place/popular/**", "/api/plan/popular/**",
                                "/api/search", "/api/search/popular", "/api/search/autocomplete",
                                "/api/place/{placeId:[0-9]+}/photo", "/api/place/search", "/api/place/{placeId:[0-9]+}",
                                "/api/place/{placeId:[0-9]+}/review", "/api/place/{placeId:[0-9]+}/plan",
                                "/api/plan/{planId:[0-9]+}",
                                "/api/reply/{planId:[0-9]+}", "/api/reply/{replyId:[0-9]+}/children",
                                "/api/profile/{userId:[0-9]+}", "/api/profile/{userId:[0-9]+}/summary",
                                "/api/profile/{userId:[0-9]+}/plans", "/api/region"
                        ).permitAll()
                        .anyRequest().authenticated()
                )
                .oauth2Login((oauth2) -> oauth2
                        .userInfoEndpoint(userInfoEndpointConfig ->
                                userInfoEndpointConfig.userService(kakaoUserDetailsService))
                        .successHandler(customOauth2SuccessHandler)
                        .failureHandler(customOauth2FailureHandler))
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(handling -> {
                    handling.authenticationEntryPoint(jwtAuthenticationFailEntryPoint);
                    handling.accessDeniedHandler(jwtAccessDeniedHandler);
                })
                .build();
    }

}
