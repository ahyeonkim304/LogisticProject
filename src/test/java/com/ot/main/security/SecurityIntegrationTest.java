package com.ot.main.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.ot.main.admin.data.repository.AdminRepository;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityIntegrationTest {

	static final String BASE = "/api/v1/main-fulfillment";
	static final String PW = "Test-Password-123!";
	static final String KEY = "test-integration-key-0123456789";

	@Autowired MockMvc mvc;
	@Autowired AdminRepository admins;
	@Autowired PasswordEncoder encoder;

	/** 테스트마다 다른 클라이언트 IP 로 요청해, 로그인 잠금이 테스트 간에 번지지 않게 한다. */
	private static RequestPostProcessor ip(String addr) {
		return r -> { r.setRemoteAddr(addr); return r; };
	}

	@Test
	void adminPasswordIsStoredAsBcryptHash() {
		String stored = admins.findById("admin").orElseThrow().getPw();
		assertThat(stored).startsWith("$2").isNotEqualTo(PW);
		assertThat(encoder.matches(PW, stored)).isTrue();
	}

	@Test
	void anonymousIsRedirectedToLoginForEveryProtectedArea() throws Exception {
		for (String path : new String[] { "/showHome", "/product/selectAll", "/in/selectAll", "/out/selectAll",
				"/lookUpStock", "/selectDeliverylist", "/product/search?searchKeyword=a&searchType=name",
				"/downloadStockTemplate", "/showAccount" }) {
			mvc.perform(get(BASE + path)).andExpect(status().isFound())
					.andExpect(redirectedUrl("http://localhost" + BASE + "/showLogin"));
		}
		mvc.perform(get("/data/MON1.jpg")).andExpect(status().isFound());
	}

	@Test
	void anonymousCannotMutateData() throws Exception {
		// 인증 없이 삭제/수정 시도 → 로그인으로 리다이렉트(또는 CSRF 403). 어느 쪽이든 실행되지 않아야 한다.
		int s = mvc.perform(post(BASE + "/product/delete").with(csrf()).param("productCode", "P0001"))
				.andReturn().getResponse().getStatus();
		assertThat(s).isIn(302, 401, 403);
		mvc.perform(post(BASE + "/product/delete").param("productCode", "P0001")).andExpect(status().isForbidden());
	}

	@Test
	void loginPageIsPublicAndHasSecurityHeaders() throws Exception {
		mvc.perform(get(BASE + "/showLogin")).andExpect(status().isOk())
				.andExpect(header().string("X-Frame-Options", "DENY"))
				.andExpect(header().string("X-Content-Type-Options", "nosniff"))
				.andExpect(header().exists("Content-Security-Policy"))
				.andExpect(header().string("Referrer-Policy", "same-origin"));
	}

	@Test
	void loginRequiresCsrfToken() throws Exception {
		mvc.perform(post(BASE + "/login").param("id", "admin").param("pw", PW)).andExpect(status().isForbidden());
	}

	@Test
	void loginSucceedsWithCorrectPasswordAndFailsWithWrongOne() throws Exception {
		mvc.perform(post(BASE + "/login").with(ip("10.0.1.1")).with(csrf()).param("id", "admin").param("pw", PW))
				.andExpect(status().isFound()).andExpect(redirectedUrl(BASE + "/showHome"));
		mvc.perform(post(BASE + "/login").with(ip("10.0.1.2")).with(csrf()).param("id", "admin").param("pw", "wrong-password"))
				.andExpect(status().isFound()).andExpect(redirectedUrl(BASE + "/showLogin?error"));
		// ID 만 맞고 비밀번호가 비어 있으면 (원래 코드의 취약점) 실패해야 한다
		mvc.perform(post(BASE + "/login").with(ip("10.0.1.3")).with(csrf()).param("id", "admin").param("pw", ""))
				.andExpect(status().isFound()).andExpect(redirectedUrl(BASE + "/showLogin?error"));
	}

	@Test
	void bruteForceIsLockedAfterRepeatedFailures() throws Exception {
		// (1) 같은 아이디를 서로 다른 IP 에서 공격해도 아이디 기준으로 잠긴다
		for (int i = 0; i < 3; i++) {
			mvc.perform(post(BASE + "/login").with(ip("10.0.2." + i)).with(csrf()).param("id", "victim").param("pw", "bad" + i))
					.andExpect(redirectedUrl(BASE + "/showLogin?error"));
		}
		mvc.perform(post(BASE + "/login").with(ip("10.0.2.99")).with(csrf()).param("id", "victim").param("pw", "anything"))
				.andExpect(redirectedUrl(BASE + "/showLogin?locked"));

		// (2) 같은 IP 에서 아이디를 바꿔가며 시도해도 IP 기준으로 잠긴다
		for (int i = 0; i < 3; i++) {
			mvc.perform(post(BASE + "/login").with(ip("10.0.3.1")).with(csrf()).param("id", "u" + i).param("pw", "bad"))
					.andExpect(redirectedUrl(BASE + "/showLogin?error"));
		}
		mvc.perform(post(BASE + "/login").with(ip("10.0.3.1")).with(csrf()).param("id", "admin").param("pw", PW))
				.andExpect(redirectedUrl(BASE + "/showLogin?locked"));
	}

	@Test
	void mutatingRequestFromLoggedInUserNeedsCsrfToken() throws Exception {
		mvc.perform(post(BASE + "/product/delete").with(user("admin").roles("ADMIN")).param("productCode", "x"))
				.andExpect(status().isForbidden());
	}

	@Test
	void integrationCallbacksNeedApiKey() throws Exception {
		String body = "{}";
		for (String path : new String[] { "/productManagement/shopToMain", "/in/manufacturerToMain" }) {
			mvc.perform(post(BASE + path).contentType("application/json").content(body)).andExpect(status().isUnauthorized());
			mvc.perform(post(BASE + path).header("X-Api-Key", "wrong-wrong-wrong-wrong").contentType("application/json")
					.content(body)).andExpect(status().isUnauthorized());
			// 올바른 키면 보안 계층은 통과 (이후 비즈니스 로직 결과는 여기서 중요하지 않음)
			try {
				int s = mvc.perform(post(BASE + path).header("X-Api-Key", KEY).contentType("application/json").content(body))
						.andReturn().getResponse().getStatus();
				assertThat(s).isNotIn(401, 403, 302);
			} catch (org.springframework.web.util.NestedServletException e) {
				// 컨트롤러까지 도달해서 비즈니스 로직(빈 본문)에서 예외가 난 경우 = 보안 계층은 통과한 것
			}
		}
	}

	@Test
	void adminSessionCannotUseIntegrationEndpoints() throws Exception {
		mvc.perform(post(BASE + "/in/manufacturerToMain").with(user("admin").roles("ADMIN")).with(csrf())
				.contentType("application/json").content("{}")).andExpect(status().isUnauthorized());
	}
}
