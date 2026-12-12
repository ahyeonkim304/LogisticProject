<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%-- ============================================================
    상단 헤더 영역
============================================================ --%>
<header class="app-header">
    <div class="brand">
        <span class="logo-mark">3PL</span>
        <span>Main Fulfillment 관리 시스템</span>
    </div>
    <div class="user-area">
        <span>관리자 :</span>
        <span class="user-name"><c:out value="${pageContext.request.userPrincipal.name}" default="admin"/></span>
        <%-- 로그아웃은 CSRF 보호를 위해 POST 로 처리 (csrf.js 가 토큰을 자동 추가) --%>
        <form action="${pageContext.request.contextPath}/api/v1/main-fulfillment/logout" method="post" style="display:inline;">
            <button type="submit" class="logout-link" style="background:none;border:0;cursor:pointer;font:inherit;">로그아웃</button>
        </form>
    </div>
</header>
