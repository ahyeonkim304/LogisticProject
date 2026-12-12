package com.ot.main.config;

import java.util.Set;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;

import com.ot.main.security.ApiKeyAuthFilter;
import com.ot.main.security.LoginAttemptService;
import com.ot.main.security.LoginRateLimitFilter;
import com.ot.main.security.SecurityProperties;

/**
 * 웹 보안 설정.
 *
 *  - 로그인(세션 기반, BCrypt) 하지 않으면 화면/API 전부 접근 불가 (로그인 화면, 정적 리소스만 예외)
 *  - CSRF 보호 켬 (모든 POST/PUT/DELETE 에 토큰 필요 → head.jsp 스크립트가 자동 첨부)
 *  - 서버 간 콜백 API 2개는 별도 체인에서 세션/CSRF 없이 X-Api-Key 로만 보호
 *  - 로그인 무차별 대입 방어, 세션 고정 공격 방어, 보안 헤더(CSP, HSTS, X-Frame-Options 등)
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfig {

	static final String BASE = "/api/v1/main-fulfillment";
	public static final String LOGIN_PAGE = BASE + "/showLogin";
	public static final String LOGIN_PROCESSING = BASE + "/login";
	public static final String LOGOUT = BASE + "/logout";

	/** 쇼핑몰/제조사 서버가 호출하는 콜백 API (API 키 필요) */
	static final Set<String> INTEGRATION_PATHS = Set.of(
			BASE + "/productManagement/shopToMain",
			BASE + "/in/manufacturerToMain");

	@Bean
	public PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder(12);
	}

	/**
	 * 서버 간 콜백 API 전용 체인: 세션/CSRF 없이 X-Api-Key 로만 인증 (무상태).
	 * 키가 설정되지 않았거나 16자 미만이면 항상 401.
	 */
	@Bean
	@Order(1)
	public SecurityFilterChain integrationFilterChain(HttpSecurity http, SecurityProperties props) throws Exception {
		http
			.requestMatchers(m -> m.antMatchers(INTEGRATION_PATHS.toArray(new String[0])))
			.sessionManagement().sessionCreationPolicy(SessionCreationPolicy.STATELESS)
			.and()
			.csrf().disable()
			.authorizeRequests().anyRequest().hasRole("INTEGRATION")
			.and()
			.exceptionHandling().authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
			.and()
			.addFilterBefore(new ApiKeyAuthFilter(props.getSecurity().getIntegrationApiKey(), INTEGRATION_PATHS),
					UsernamePasswordAuthenticationFilter.class);
		return http.build();
	}

	@Bean
	@Order(2)
	public SecurityFilterChain filterChain(HttpSecurity http, LoginAttemptService attempts) throws Exception {

		http
			.authorizeRequests(a -> a
				.antMatchers("/css/**", "/js/**", "/assets/**", "/static/**", "/error", LOGIN_PAGE).permitAll()
				.anyRequest().hasRole("ADMIN"))
			.formLogin(f -> f
				.loginPage(LOGIN_PAGE)
				.loginProcessingUrl(LOGIN_PROCESSING)
				.usernameParameter("id")
				.passwordParameter("pw")
				.defaultSuccessUrl(BASE + "/showHome", true)
				.failureUrl(LOGIN_PAGE + "?error"))
			.logout(l -> l
				.logoutRequestMatcher(new AntPathRequestMatcher(LOGOUT, "POST"))
				.logoutSuccessUrl(LOGIN_PAGE + "?logout")
				.invalidateHttpSession(true)
				.deleteCookies("JSESSIONID"))
			.sessionManagement(sm -> sm.sessionFixation().migrateSession())
			.csrf(Customizer.withDefaults())
			.headers(h -> h
				.contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'self'; "
						+ "script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; "
						+ "img-src 'self' data:; font-src 'self' data:; connect-src 'self'; "
						+ "object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'"))
				.frameOptions(fo -> fo.deny())
				.referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.SAME_ORIGIN))
				.httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(31536000))
				.permissionsPolicy(p -> p.policy("geolocation=(), camera=(), microphone=()")))
			.addFilterBefore(new LoginRateLimitFilter(attempts, LOGIN_PROCESSING, LOGIN_PAGE + "?locked"),
					UsernamePasswordAuthenticationFilter.class);

		return http.build();
	}
}
