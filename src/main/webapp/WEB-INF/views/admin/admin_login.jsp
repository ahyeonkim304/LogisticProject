<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<!DOCTYPE html>
<html lang="ko">
<head>
    <%@ include file="../common/head.jsp" %>
    <title>관리자 로그인 | Main Fulfillment</title>
</head>
<body>
<div class="login-shell">
    <div class="login-card">
        <h1>3PL Main Fulfillment</h1>
        <div class="login-sub">관리자 로그인</div>

        <c:if test="${param.error != null}">
            <div class="alert alert-error">아이디 또는 비밀번호가 일치하지 않습니다.</div>
        </c:if>
        <c:if test="${param.locked != null}">
            <div class="alert alert-error">로그인 시도가 너무 많습니다. 잠시 후 다시 시도해 주세요.</div>
        </c:if>
        <c:if test="${param.logout != null}">
            <div class="alert alert-info">로그아웃되었습니다.</div>
        </c:if>

        <form class="login-form" action="${pageContext.request.contextPath}/api/v1/main-fulfillment/login" method="post">
            <div class="form-row">
                <label for="id">아이디</label>
                <input type="text" id="id" name="id" placeholder="관리자 아이디" required autofocus autocomplete="username" />
            </div>
            <div class="form-row">
                <label for="pw">비밀번호</label>
                <input type="password" id="pw" name="pw" placeholder="비밀번호" required autocomplete="current-password" />
            </div>
            <input type="hidden" name="_csrf" value="<c:out value='${_csrf.token}'/>" />
            <button type="submit" class="btn btn-primary">로그인</button>
        </form>
    </div>
</div>
</body>
</html>
