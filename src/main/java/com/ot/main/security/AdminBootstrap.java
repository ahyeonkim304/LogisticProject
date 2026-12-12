package com.ot.main.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.ot.main.admin.data.entity.Admin;
import com.ot.main.admin.data.repository.AdminRepository;

/**
 * 기동 시 관리자 계정을 준비한다.
 *
 *  - app.admin.initial-id / initial-password 가 있고 해당 계정이 없으면 BCrypt 로 생성
 *  - app.admin.reset-password=true 이면 기존 계정의 비밀번호를 덮어씀 (분실 복구용, 복구 후 false 로 되돌릴 것)
 *  - BCrypt 형식이 아닌 비밀번호(옛 평문 데이터)가 있는 계정은 로그인이 불가능하므로 경고만 남긴다.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);
	static final int MIN_PASSWORD_LENGTH = 12;

	private final AdminRepository adminRepository;
	private final PasswordEncoder passwordEncoder;
	private final SecurityProperties props;

	public AdminBootstrap(AdminRepository adminRepository, PasswordEncoder passwordEncoder, SecurityProperties props) {
		this.adminRepository = adminRepository;
		this.passwordEncoder = passwordEncoder;
		this.props = props;
	}

	@Override
	public void run(ApplicationArguments args) {
		String id = props.getAdmin().getInitialId();
		String pw = props.getAdmin().getInitialPassword();

		if (id != null && !id.isBlank() && pw != null && !pw.isBlank()) {
			if (pw.length() < MIN_PASSWORD_LENGTH) {
				throw new IllegalStateException("app.admin.initial-password 는 " + MIN_PASSWORD_LENGTH + "자 이상이어야 합니다.");
			}
			Admin existing = adminRepository.findById(id).orElse(null);
			if (existing == null) {
				Admin a = new Admin();
				a.setId(id);
				a.setPw(passwordEncoder.encode(pw));
				adminRepository.save(a);
				log.info("관리자 계정 '{}' 을(를) 생성했습니다.", id);
			} else if (props.getAdmin().isResetPassword()) {
				existing.setPw(passwordEncoder.encode(pw));
				adminRepository.save(existing);
				log.warn("관리자 계정 '{}' 의 비밀번호를 재설정했습니다. 재설정 후 ADMIN_RESET_PASSWORD 를 false 로 되돌리세요.", id);
			}
		}

		for (Admin a : adminRepository.findAll()) {
			if (a.getPw() == null || !a.getPw().startsWith("$2")) {
				log.warn("관리자 '{}' 의 비밀번호가 BCrypt 해시가 아니라 로그인할 수 없습니다. "
						+ "ADMIN_INITIAL_ID/ADMIN_INITIAL_PASSWORD + ADMIN_RESET_PASSWORD=true 로 재설정하세요.", a.getId());
			}
		}
	}
}
