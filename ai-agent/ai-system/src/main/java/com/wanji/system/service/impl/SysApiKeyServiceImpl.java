package com.wanji.system.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wanji.common.exception.base.BaseException;
import com.wanji.common.utils.DateUtils;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.system.domain.SysApiKey;
import com.wanji.system.domain.dto.CreateApiKeyDto;
import com.wanji.system.mapper.SysApiKeyMapper;
import com.wanji.system.service.ISysApiKeyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

import static com.wanji.common.constant.Constants.API_KEY_SUFFIX;

@Service
@RequiredArgsConstructor
@Slf4j
public class SysApiKeyServiceImpl extends ServiceImpl<SysApiKeyMapper, SysApiKey> implements ISysApiKeyService {


    private PasswordEncoder apiKeyPasswordEncoder;


    @Autowired
    @Qualifier("apiKeyPasswordEncoder")
    private void setApiKeyPasswordEncoder(PasswordEncoder apiKeyPasswordEncoder) {
        this.apiKeyPasswordEncoder = apiKeyPasswordEncoder;
    }

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    // 最大重试次数（防死循环）
    private static final int MAX_RETRY = 5;

    private static final String KEY_FORMAT = API_KEY_SUFFIX + "{}-{}";


    @Override
    public String generate(CreateApiKeyDto apiKeyDto) {
        Long userId = SecurityUtils.getUserId();
        for (int attempt = 0; attempt < MAX_RETRY; attempt++) {
            String randomPart = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(generateRandomBytes(24));
            String rawKey = StrUtil.format(KEY_FORMAT, userId, randomPart);

            String keyHash = apiKeyPasswordEncoder.encode(rawKey);

            // 检查是否已存在（用同一个 keyHash）
            if (!existsByKeyHash(keyHash)) {
                SysApiKey key = new SysApiKey()
                        .setOwnerId(userId)
                        .setName(apiKeyDto.getName())
                        .setEnabled(true)
                        .setKeyHash(keyHash);
                if (apiKeyDto.getExpireDay() != null && apiKeyDto.getExpireDay() > 0) {
                    key.setExpiresAt(Instant.now().plus(apiKeyDto.getExpireDay(), ChronoUnit.DAYS));
                }
                key.setCreateBy(SecurityUtils.getUsername());
                key.setCreateTime(DateUtils.getNowDate());
                key.setRemark(apiKeyDto.getRemark());
                this.save(key);
                return rawKey;
            }
        }
        throw new BaseException("无法生成唯一 API Key，请稍后重试");
    }

    private boolean existsByKeyHash(String keyHash) {
        return this.count(Wrappers.<SysApiKey>lambdaQuery().eq(SysApiKey::getKeyHash, keyHash)) > 0;
    }

    private byte[] generateRandomBytes(int length) {
        byte[] bytes = new byte[length];
        SECURE_RANDOM.nextBytes(bytes);
        return bytes;
    }
}
