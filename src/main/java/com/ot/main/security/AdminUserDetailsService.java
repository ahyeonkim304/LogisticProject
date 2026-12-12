package com.ot.main.security;

import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import com.ot.main.admin.data.entity.Admin;
import com.ot.main.admin.data.repository.AdminRepository;

/** F_Admin 테이블의 관리자 계정을 Spring Security 로 연결한다. (비밀번호는 BCrypt 해시만 허용) */
@Service
public class AdminUserDetailsService implements UserDetailsService {

	private final AdminRepository adminRepository;

	public AdminUserDetailsService(AdminRepository adminRepository) {
		this.adminRepository = adminRepository;
	}

	@Override
	public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
		Admin admin = adminRepository.findById(username)
				.orElseThrow(() -> new UsernameNotFoundException("not found"));
		return new User(admin.getId(), admin.getPw(), AuthorityUtils.createAuthorityList("ROLE_ADMIN"));
	}
}
