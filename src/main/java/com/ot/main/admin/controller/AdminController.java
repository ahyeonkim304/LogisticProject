package com.ot.main.admin.controller;

import org.springframework.web.servlet.ModelAndView;

public interface AdminController {

	//showLogin, 로그인 페이지 이동
	//  (실제 로그인 처리는 Spring Security 가 담당: POST /api/v1/main-fulfillment/login)
	ModelAndView showLogin();

	//Home, 대시보드 페이지 이동
	ModelAndView showHome();

	//showAccount, 계정관리 페이지 이동
	ModelAndView showAccount();
}
