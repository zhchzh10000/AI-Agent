package com.wanji.know.integration.feishu;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 应用启动后拉起已启用的飞书渠道长连接。
 */
@Component
@Order(100)
@RequiredArgsConstructor
@Slf4j
public class FeishuChannelApplicationRunner implements ApplicationRunner {

    private final FeishuChannelRuntime feishuChannelRuntime;

    @Override
    public void run(ApplicationArguments args) {
        try {
            feishuChannelRuntime.startAllEnabled();
        } catch (Exception e) {
            log.error("启动飞书外部渠道失败", e);
        }
    }
}
