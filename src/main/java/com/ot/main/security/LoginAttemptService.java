package com.ot.main.security;

import java.time.Duration;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * 로그인 무차별 대입(brute force) 방어.
 *
 * 같은 "IP" 또는 같은 "아이디" 로 윈도우 시간 안에 maxAttempts 회 이상 실패하면
 * 윈도우가 끝날 때까지 로그인 시도를 차단한다. (메모리 기반, 단일 서버 전제)
 */
@Component
public class LoginAttemptService {

	private static final class Entry {
		int count;
		long windowStart;
	}

	private final Map<String, Entry> attempts = new ConcurrentHashMap<>();
	private final int maxAttempts;
	private final long windowMillis;

	public LoginAttemptService(SecurityProperties props) {
		this.maxAttempts = Math.max(1, props.getSecurity().getLoginMaxAttempts());
		this.windowMillis = Duration.ofMinutes(Math.max(1, props.getSecurity().getLoginWindowMinutes())).toMillis();
	}

	public boolean isBlocked(String ip, String username) {
		return isBlockedKey(ipKey(ip)) || (username != null && isBlockedKey(userKey(username)));
	}

	public void recordFailure(String ip, String username) {
		record(ipKey(ip));
		if (username != null) record(userKey(username));
		evictExpired();
	}

	public void recordSuccess(String ip, String username) {
		attempts.remove(ipKey(ip));
		if (username != null) attempts.remove(userKey(username));
	}

	private boolean isBlockedKey(String key) {
		Entry e = attempts.get(key);
		if (e == null) return false;
		synchronized (e) {
			if (System.currentTimeMillis() - e.windowStart > windowMillis) {
				attempts.remove(key, e);
				return false;
			}
			return e.count >= maxAttempts;
		}
	}

	private void record(String key) {
		long now = System.currentTimeMillis();
		Entry e = attempts.computeIfAbsent(key, k -> {
			Entry n = new Entry();
			n.windowStart = now;
			return n;
		});
		synchronized (e) {
			if (now - e.windowStart > windowMillis) {
				e.windowStart = now;
				e.count = 0;
			}
			e.count++;
		}
	}

	private void evictExpired() {
		if (attempts.size() < 1000) return;   // 메모리 폭주 방지: 커졌을 때만 청소
		long now = System.currentTimeMillis();
		for (Iterator<Map.Entry<String, Entry>> it = attempts.entrySet().iterator(); it.hasNext();) {
			if (now - it.next().getValue().windowStart > windowMillis) it.remove();
		}
	}

	private static String ipKey(String ip) { return "ip:" + ip; }
	private static String userKey(String user) { return "user:" + user.toLowerCase(); }
}
