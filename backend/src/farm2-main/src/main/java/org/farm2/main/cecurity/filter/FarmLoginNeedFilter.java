package org.farm2.main.cecurity.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.face.FarmParameter;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.tools.config.Farm2ConfigEnum;
import org.farm2.tools.config.Farm2ConfigUtils;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 根据系统配置控制前台资源是否必须登录。
 */
@Component
@Slf4j
public class FarmLoginNeedFilter extends OncePerRequestFilter {
    private static final String FREE_URL_KEYS = "farm2.conf.free.url.keys";
    private static final String LOGIN_FREE_ABLE = "farm2.config.permission.login.need";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        if (isFreeAccessAble() || isFreeUrl(request) || FarmUserContextLoader.isLogin()) {
            filterChain.doFilter(request, response);
            log.info("允许通过：{}", request.getRequestURI());
            return;
        }
        log.info("用户未登录，请先登录系统：{}", request.getRequestURI());
        response.resetBuffer();
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":401,\"message\":\"请先登录系统\"}");
        response.flushBuffer();
    }

    private boolean isFreeAccessAble() {
        try {
            // 是否必须登录后访问。
            return !FarmParameter.getInstance().getBooleanParameter(LOGIN_FREE_ABLE);
        } catch (Exception e) {
            log.warn("读取是否允许匿名访问参数失败，默认要求登录: {}", e.getMessage());
            return false;
        }
    }

    private boolean isFreeUrl(HttpServletRequest request) {
        String path = getRequestPath(request);
        for (String key : getFreeUrlKeys()) {
            if (matchPath(path, key)) {
                return true;
            }
        }
        return false;
    }

    private List<String> getFreeUrlKeys() {
        String data = Farm2ConfigUtils.getInstance(Farm2ConfigEnum.FARM2_PROPERTIES).getData(FREE_URL_KEYS);
        if (StringUtils.isBlank(data)) {
            return List.of();
        }
        return Arrays.stream(data.split(","))
                .map(String::trim)
                .filter(StringUtils::isNotBlank)
                .toList();
    }

    private String getRequestPath(HttpServletRequest request) {
        String path = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (StringUtils.isNotBlank(contextPath) && path.startsWith(contextPath)) {
            path = path.substring(contextPath.length());
        }
        return trimSlash(path);
    }

    private boolean matchPath(String path, String key) {
        key = trimSlash(key);
        if (StringUtils.isBlank(key)) {
            return false;
        }
        if (key.contains("*")) {
            // 先将 ** 归一化为 *，再做通配符转正则
            String regex = Pattern.quote(key.replaceAll("\\*+", "*")).replace("*", "\\E.*\\Q");
            return path.matches(regex);
        }
        return path.equals(key) || path.startsWith(key + "/");
    }

    private String trimSlash(String value) {
        if (value == null) {
            return "";
        }
        value = value.trim();
        while (value.startsWith("/")) {
            value = value.substring(1);
        }
        return value;
    }
}