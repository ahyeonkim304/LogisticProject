package com.ot.main.admin.controller.impl;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import com.ot.main.admin.controller.AdminController;
import com.ot.main.delivery.data.dto.DeliveryListResponseDTO;
import com.ot.main.delivery.service.DeliveryService;

@Controller
@RequestMapping(value = "/api/v1/main-fulfillment")
public class AdminControllerImpl implements AdminController {

	private final DeliveryService deliveryService;

	@Autowired
	public AdminControllerImpl(DeliveryService deliveryService) {
		this.deliveryService = deliveryService;
	}

	/** 로그인 화면. 인증 처리(POST /login)는 SecurityConfig 의 formLogin 이 담당한다. */
	@GetMapping("/showLogin")
	@Override
	public ModelAndView showLogin() {
		return new ModelAndView("admin/admin_login");
	}

	@GetMapping("/showHome")
	@Override
	public ModelAndView showHome() {
		ModelAndView mav = new ModelAndView();

		List<DeliveryListResponseDTO> delivery = deliveryService.selectDeliverlist();
		mav.addObject("deliveryList", delivery);

		mav.setViewName("admin/admin_home");
		return mav;
	}

	@GetMapping("/showAccount")
	@Override
	public ModelAndView showAccount() {
		return new ModelAndView("account/account_List");
	}
}
