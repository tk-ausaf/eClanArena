package com.eclanarena.config;

import com.eclanarena.auth.GoogleLoginSuccessHandler;
import com.eclanarena.auth.JwtCookieFilter;
import com.eclanarena.auth.JwtService;
import com.eclanarena.common.GlobalExceptionHandler;
import com.eclanarena.common.IdempotencyFilter;
import com.eclanarena.common.RateLimitFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /** These filters run inside the security chain only, not a second time as plain servlet filters. */
    @Bean
    FilterRegistrationBean<RateLimitFilter> rateLimitRegistration(RateLimitFilter f) {
        FilterRegistrationBean<RateLimitFilter> r = new FilterRegistrationBean<>(f);
        r.setEnabled(false);
        return r;
    }

    @Bean
    FilterRegistrationBean<IdempotencyFilter> idempotencyRegistration(IdempotencyFilter f) {
        FilterRegistrationBean<IdempotencyFilter> r = new FilterRegistrationBean<>(f);
        r.setEnabled(false);
        return r;
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    @ConditionalOnExpression("'${app.google.client-id:}' != ''")
    ClientRegistrationRepository googleClientRegistrations(AppProperties props) {
        var google = CommonOAuth2Provider.GOOGLE.getBuilder("google")
                .clientId(props.google().clientId())
                .clientSecret(props.google().clientSecret())
                .redirectUri("{baseUrl}/api/v1/auth/oauth2/callback/{registrationId}")
                .scope("openid", "profile", "email")
                .build();
        return new InMemoryClientRegistrationRepository(google);
    }

    @Bean
    SecurityFilterChain api(HttpSecurity http, JwtService jwt, RateLimitFilter rateLimit, IdempotencyFilter idempotency,
                            ObjectProvider<ClientRegistrationRepository> clients,
                            ObjectProvider<GoogleLoginSuccessHandler> googleSuccess,
                            AppProperties props, ObjectMapper json) throws Exception {
        CookieCsrfTokenRepository csrfRepo = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfRepo.setHeaderName("X-CSRF-Token");
        csrfRepo.setCookiePath("/");
        csrfRepo.setCookieCustomizer(c -> c.sameSite("Lax").secure(props.cookiesSecure()));

        // Scripts using Authorization: Bearer are not cookie-authenticated, so CSRF does not apply to them.
        RequestMatcher bearer = req -> {
            String h = req.getHeader("Authorization");
            return h != null && h.startsWith("Bearer ");
        };

        http
            .csrf(c -> c.csrfTokenRepository(csrfRepo)
                    .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                    .ignoringRequestMatchers(bearer, new AntPathRequestMatcher("/preview/**")))
            .securityContext(c -> c.securityContextRepository(new RequestAttributeSecurityContextRepository()))
            // Sessions exist only to carry OAuth2 state during the Google redirect dance.
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
            .formLogin(f -> f.disable())
            .httpBasic(b -> b.disable())
            .logout(l -> l.disable())
            .requestCache(r -> r.disable())
            // Authorisation is enforced per request in the services against clan memberships.
            .authorizeHttpRequests(a -> a
                    .requestMatchers("/actuator/health/**", "/actuator/health", "/actuator/info").permitAll()
                    // Prometheus scrapes from inside the Docker network; anything relayed by nginx (which sets
                    // X-Real-IP; X-Forwarded-* is already stripped by forward-headers handling) is refused.
                    .requestMatchers(req -> "/actuator/prometheus".equals(req.getRequestURI())
                            && req.getHeader("X-Real-IP") == null).permitAll()
                    .requestMatchers("/actuator/**").denyAll()
                    .anyRequest().permitAll())
            .exceptionHandling(e -> e
                    .accessDeniedHandler((req, res, ex) -> writeProblem(res, json, props, HttpStatus.FORBIDDEN, "CSRF_INVALID",
                            "Request was rejected. Reload the page and try again."))
                    .authenticationEntryPoint((req, res, ex) -> writeProblem(res, json, props, HttpStatus.UNAUTHORIZED,
                            "UNAUTHENTICATED", "Please log in.")))
            .addFilterBefore(new JwtCookieFilter(jwt), UsernamePasswordAuthenticationFilter.class)
            .addFilterAfter(rateLimit, JwtCookieFilter.class)
            .addFilterAfter(idempotency, RateLimitFilter.class);

        if (clients.getIfAvailable() != null) {
            http.oauth2Login(o -> o
                    .authorizationEndpoint(a -> a.baseUri("/api/v1/auth/oauth2/authorization"))
                    .redirectionEndpoint(r -> r.baseUri("/api/v1/auth/oauth2/callback/*"))
                    .successHandler(googleSuccess.getObject())
                    .failureHandler((req, res, ex) -> res.sendRedirect(props.baseUrl() + "/login?error=google")));
        }
        return http.build();
    }

    private static void writeProblem(HttpServletResponse res, ObjectMapper json, AppProperties props, HttpStatus status,
                                     String code, String detail) throws java.io.IOException {
        res.setStatus(status.value());
        res.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(res.getOutputStream(),
                GlobalExceptionHandler.problemBody(props.baseUrl(), status, code, detail, List.of()));
    }
}
