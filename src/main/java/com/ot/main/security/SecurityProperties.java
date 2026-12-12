package com.ot.main.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * app.* 설정값 (application.properties / 환경변수).
 *
 *  - app.security.integration-api-key : 쇼핑몰/제조사 서버가 메인 서버의 콜백 API 를 호출할 때 쓰는 키.
 *                                       비어 있으면 콜백 API 는 완전히 차단된다.
 *  - app.security.login-max-attempts  : 로그인 실패 허용 횟수 (윈도우 내)
 *  - app.security.login-window-minutes: 실패 횟수를 세는 시간 / 잠금 시간
 *  - app.admin.initial-id / initial-password : 기동 시 관리자 계정이 없으면 이 값으로 생성
 */
@ConfigurationProperties(prefix = "app")
public class SecurityProperties {

	private final Security security = new Security();
	private final Admin admin = new Admin();
	private final Integration integration = new Integration();

	public Security getSecurity() { return security; }
	public Admin getAdmin() { return admin; }
	public Integration getIntegration() { return integration; }

	public static class Security {
		private String integrationApiKey = "";
		private int loginMaxAttempts = 5;
		private int loginWindowMinutes = 15;

		public String getIntegrationApiKey() { return integrationApiKey; }
		public void setIntegrationApiKey(String v) { this.integrationApiKey = v; }
		public int getLoginMaxAttempts() { return loginMaxAttempts; }
		public void setLoginMaxAttempts(int v) { this.loginMaxAttempts = v; }
		public int getLoginWindowMinutes() { return loginWindowMinutes; }
		public void setLoginWindowMinutes(int v) { this.loginWindowMinutes = v; }
	}

	public static class Admin {
		private String initialId = "";
		private String initialPassword = "";
		/** true 이면 기동 시 initial-id 계정의 비밀번호를 initial-password 로 덮어쓴다 (비밀번호 분실 시 복구용). */
		private boolean resetPassword = false;

		public String getInitialId() { return initialId; }
		public void setInitialId(String v) { this.initialId = v; }
		public String getInitialPassword() { return initialPassword; }
		public void setInitialPassword(String v) { this.initialPassword = v; }
		public boolean isResetPassword() { return resetPassword; }
		public void setResetPassword(boolean v) { this.resetPassword = v; }
	}

	/** 외부(쇼핑몰/제조사) 서버 주소. 코드에 하드코딩하지 않는다. */
	public static class Integration {
		private String shopBaseUrl = "http://localhost:9000";
		private String manufacturerBaseUrl = "http://localhost:9002";

		public String getShopBaseUrl() { return shopBaseUrl; }
		public void setShopBaseUrl(String v) { this.shopBaseUrl = v; }
		public String getManufacturerBaseUrl() { return manufacturerBaseUrl; }
		public void setManufacturerBaseUrl(String v) { this.manufacturerBaseUrl = v; }
	}
}
