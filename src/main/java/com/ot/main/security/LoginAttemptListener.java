package com.ot.main.security;

import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.stereotype.Component;

/** 인증 성공/실패 이벤트를 받아 LoginAttemptService 에 기록한다. */
@Component
public class LoginAttemptListener {

	private final LoginAttemptService attempts;

	public LoginAttemptListener(LoginAttemptService attempts) {
		this.attempts = attempts;
	}

	@EventListener
	public void onFailure(AuthenticationFailureBadCredentialsEvent event) {
		attempts.recordFailure(ip(event.getAuthentication().getDetails()), event.getAuthentication().getName());
	}

	@EventListener
	public void onSuccess(AuthenticationSuccessEvent event) {
		attempts.recordSuccess(ip(event.getAuthentication().getDetails()), event.getAuthentication().getName());
	}

	private static String ip(Object details) {
		return details instanceof WebAuthenticationDetails ? ((WebAuthenticationDetails) details).getRemoteAddress() : "unknown";
	}
}
