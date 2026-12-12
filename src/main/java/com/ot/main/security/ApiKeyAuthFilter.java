package com.ot.main.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.Set;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 서버 간(쇼핑몰/제조사 → 메인) 콜백 API 보호.
 *
 * 지정된 경로는 헤더 "X-Api-Key" 가 설정값과 정확히 같을 때만 통과한다.
 * 키가 설정되어 있지 않으면 해당 경로는 항상 401 (= 기본 차단).
 * 키 비교는 상수 시간(MessageDigest.isEqual)으로 한다.
 */
public class ApiKeyAuthFilter extends OncePerRequestFilter {

	public static final String HEADER = "X-Api-Key";

	private final byte[] expected;
	private final Set<String> protectedPaths;

	public ApiKeyAuthFilter(String apiKey, Set<String> protectedPaths) {
		this.expected = apiKey == null ? new byte[0] : apiKey.getBytes(StandardCharsets.UTF_8);
		this.protectedPaths = protectedPaths == null ? Collections.emptySet() : protectedPaths;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		String path = request.getRequestURI().substring(request.getContextPath().length());
		return !protectedPaths.contains(path);
	}

	@Override
	protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
			throws ServletException, IOException {
		String given = req.getHeader(HEADER);
		boolean ok = expected.length >= 16 && given != null
				&& MessageDigest.isEqual(expected, given.getBytes(StandardCharsets.UTF_8));
		if (!ok) {
			res.sendError(HttpServletResponse.SC_UNAUTHORIZED);
			return;
		}
		SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
				"integration", null, AuthorityUtils.createAuthorityList("ROLE_INTEGRATION")));
		chain.doFilter(req, res);
	}
}
