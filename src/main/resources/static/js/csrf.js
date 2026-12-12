/*
 * CSRF 토큰 자동 첨부 (Spring Security)
 *  - head.jsp 가 <meta name="_csrf"> / <meta name="_csrf_header"> 를 내려준다.
 *  - jQuery AJAX (PUT/POST/DELETE) 요청에 헤더로 자동 첨부
 *  - method="post" 인 모든 <form> 에 hidden input(_csrf) 자동 추가
 */
(function ($) {
    var token = $('meta[name="_csrf"]').attr('content');
    var header = $('meta[name="_csrf_header"]').attr('content');
    if (!token || !header) { return; }

    $.ajaxPrefilter(function (options, originalOptions, jqXHR) {
        if (!options.crossDomain) {
            jqXHR.setRequestHeader(header, token);
        }
    });

    $(function () {
        $('form').each(function () {
            if ((this.method || '').toLowerCase() !== 'post') { return; }
            if ($(this).find('input[name="_csrf"]').length) { return; }
            $('<input type="hidden" name="_csrf">').val(token).appendTo(this);
        });
    });
})(jQuery);
