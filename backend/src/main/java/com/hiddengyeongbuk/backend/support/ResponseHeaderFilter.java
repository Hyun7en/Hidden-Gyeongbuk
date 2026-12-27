package com.hiddengyeongbuk.backend.support;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** 화면, 정적 파일, API, 오류를 가리지 않고 모든 응답에 같은 기본 헤더를 넣는다. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ResponseHeaderFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        // 카카오 지도가 Referer로 도메인을 확인한다. Referer를 아예 보내지 않는 값으로 바꾸면 지도가 뜨지 않는다.
        response.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
        chain.doFilter(request, response);
    }
}
