package com.wanji.framework.web.service;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.wanji.common.constant.Constants;
import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.common.core.domain.model.LoginUser;
import com.wanji.common.enums.UserStatus;
import com.wanji.common.exception.ServiceException;
import com.wanji.system.domain.SysApiKey;
import com.wanji.system.service.ISysApiKeyService;
import com.wanji.system.service.ISysUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static com.wanji.common.constant.Constants.API_KEY_SUFFIX;

@Service
@RequiredArgsConstructor
@Slf4j
public class ApiKeyService {


    private final ISysUserService sysUserService;
    private final SysPermissionService permissionService;
    private final ISysApiKeyService sysApiKeyService;

    private PasswordEncoder apiKeyPasswordEncoder;

    @Autowired
    @Qualifier("apiKeyPasswordEncoder")
    private void setApiKeyPasswordEncoder(PasswordEncoder apiKeyPasswordEncoder) {
        this.apiKeyPasswordEncoder = apiKeyPasswordEncoder;
    }


    public Optional<SysApiKey> findEnabledByKey(String rawKey) {
        if (StrUtil.isBlank(rawKey) || !rawKey.startsWith(API_KEY_SUFFIX)) {
            return Optional.empty();
        }

        // 从 rawKey 提取 ownerId: sk-<ownerId>-<rest>
        String[] parts = rawKey.split("-", 3);
        if (parts.length < 3) {
            // 格式无效
            return Optional.empty();
        }

        String extractedOwnerId = parts[1];
        if (!StrUtil.isNumeric(extractedOwnerId)) {
            // 格式无效
            return Optional.empty();
        }
        Long ownerId = Long.parseLong(extractedOwnerId);

        // 👇 关键：先按 ownerId + enabled 过滤，大幅减少候选集
        List<SysApiKey> candidates = sysApiKeyService.list(
                Wrappers.<SysApiKey>lambdaQuery()
                        .eq(SysApiKey::getOwnerId, ownerId)
                        .eq(SysApiKey::getEnabled, true)
                        .and(q -> q.isNull(SysApiKey::getExpiresAt).or().gt(SysApiKey::getExpiresAt, Instant.now()))
        );

        return candidates.stream()
                .filter(key -> apiKeyPasswordEncoder.matches(rawKey, key.getKeyHash()))
                .findFirst();
    }


    public LoginUser buildLoginUserByOwnerId(Long ownerId) {
        SysUser user = sysUserService.selectUserById(ownerId);
        if (user == null) {
            throw new ServiceException("API Key 绑定的用户不存在");
        }
        // 2. 【关键】执行与密码登录完全相同的校验！
        //    （防止已删除/禁用用户通过 API Key 绕过限制）
        if (UserStatus.DELETED.getCode().equals(user.getDelFlag())) {
            throw new RuntimeException("用户已被删除");
        }
        if (UserStatus.DISABLE.getCode().equals(user.getStatus())) {
            throw new RuntimeException("用户已被停用");
        }

        return new LoginUser(user.getUserId(), user.getDeptId(), user, permissionService.getMenuPermission(user), Constants.AUTHENTICATION_TYPE_API_KEY);
    }


}
