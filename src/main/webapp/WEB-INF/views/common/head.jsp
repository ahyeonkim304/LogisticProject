<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%-- ============================================================
    공통 head 영역
    각 페이지에서 <head> 안에 <%@ include file="../common/head.jsp" %> 형태로 포함
============================================================ --%>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta http-equiv="X-UA-Compatible" content="IE=edge">

<%-- CSRF 토큰 (Spring Security) : csrf.js 가 AJAX 헤더 / form hidden 으로 자동 첨부 --%>
<c:if test="${not empty _csrf}">
    <meta name="_csrf" content="<c:out value='${_csrf.token}'/>">
    <meta name="_csrf_header" content="<c:out value='${_csrf.headerName}'/>">
</c:if>

<link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/css/common.css">
<link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/css/layout.css">

<%-- jQuery (외부 CDN 대신 자체 호스팅: 외부 스크립트 의존 제거 + 엄격한 CSP) --%>
<script src="${pageContext.request.contextPath}/js/jquery-3.7.1.min.js"></script>
<script src="${pageContext.request.contextPath}/js/csrf.js"></script>
