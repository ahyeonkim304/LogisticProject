package com.ot.main.security;

import java.io.IOException;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.springframework.web.filter.OncePerRequestFilter;

/** 로그인 POST 요청이 차단 상태(실패 누적)이면 인증 처리 전에 바로 거절한다. */
public class LoginRateLimitFilter extends OncePerRequestFilter {

	private final LoginAttemptService attempts;
	private final String loginProcessingUrl;
	private final String lockedRedirect;

	public LoginRateLimitFilter(LoginAttemptService attempts, String loginProcessingUrl, String lockedRedirect) {
		this.attempts = attempts;
		this.loginProcessingUrl = loginProcessingUrl;
		this.lockedRedirect = lockedRedirect;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !("POST".equalsIgnoreCase(request.getMethod())
				&& request.getRequestURI().equals(request.getContextPath() + loginProcessingUrl));
	}

	@Override
	protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
			throws ServletException, IOException {
		if (attempts.isBlocked(req.getRemoteAddr(), req.getParameter("id"))) {
			res.sendRedirect(req.getContextPath() + lockedRedirect);
			return;
		}
		chain.doFilter(req, res);
	}
}
