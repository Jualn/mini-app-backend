package cn.jualn.miniapp.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.function.Predicate;

import org.checkerframework.checker.nullness.qual.NonNull;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;

public class NoStoreFilter extends OncePerRequestFilter {
    private final Predicate<String> resource;
    private final boolean varyAuthorization;

    protected NoStoreFilter(Predicate<String> resource, boolean varyAuthorization) {
        this.resource = resource;
        this.varyAuthorization = varyAuthorization;
    }

    @Override
    protected final boolean shouldNotFilter(HttpServletRequest request) {
        return !resource.test(request.getRequestURI().substring(request.getContextPath().length()));
    }

    @Override
    protected final void doFilterInternal(@NonNull HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (varyAuthorization) response.addHeader(HttpHeaders.VARY, HttpHeaders.AUTHORIZATION);
        chain.doFilter(request, response);
    }
}
