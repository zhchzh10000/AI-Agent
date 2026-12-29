package com.wanji.framework.security.filter;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.wanji.common.core.domain.model.LoginUser;
import com.wanji.common.exception.GlobalException;
import com.wanji.common.exception.user.UserNotExistsException;
import com.wanji.framework.web.service.ApiKeyService;
import com.wanji.system.domain.SysApiKey;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static com.wanji.common.constant.Constants.API_KEY_NAME;
import static com.wanji.common.constant.Constants.API_KEY_PERMISSION;

@Component
@RequiredArgsConstructor
@Slf4j
public class ApiKeyAuthFilter extends OncePerRequestFilter {

    private final ApiKeyService apiKeyService;

    // 令牌自定义标识
    @Value("${token.header}")
    private String header;


    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull FilterChain filterChain) throws ServletException, IOException {
        // 1. 检查是否携带 API Key
        String apiKey = request.getHeader(API_KEY_NAME);
        if (StrUtil.isBlank(apiKey)) {
            // 无 Key，继续走 JWT
            filterChain.doFilter(request, response);
            return;
        }

        if (request.getHeader(header) != null) {
            // 拒绝同时携带 JWT 和 API Key（防混淆攻击）
            throw new GlobalException("不能在 API密钥中使用 JWT");
        }

        // 2. 验证 API Key
        SysApiKey key = apiKeyService.findEnabledByKey(apiKey)
                .orElseThrow(UserNotExistsException::new);

        // 3. 构造 LoginUser（复用你系统已有的逻辑）
        LoginUser loginUser = apiKeyService.buildLoginUserByOwnerId(key.getOwnerId());


        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority(API_KEY_PERMISSION));
        if (CollUtil.isNotEmpty(loginUser.getAuthorities())) {
            authorities.addAll(loginUser.getAuthorities());
        }

        // 4. 创建认证对象（与 JWT 登录完全一致！）
        UsernamePasswordAuthenticationToken authenticationToken =
                new UsernamePasswordAuthenticationToken(
                        loginUser,           // principal = LoginUser
                        null,                // credentials = null（API Key 已验证）
                        authorities // 权限列表
                );

        // 5. 设置请求详情（IP、SessionId 等）
        authenticationToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

        // 6. 注入 SecurityContext（关键！）
        SecurityContextHolder.getContext().setAuthentication(authenticationToken);

        // 7. 继续执行后续 Filter（包括 JwtAuthenticationTokenFilter，但它会跳过）
        filterChain.doFilter(request, response);
    }
}
