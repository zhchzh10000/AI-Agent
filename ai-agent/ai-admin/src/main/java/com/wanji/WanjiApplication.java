package com.wanji;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.retry.annotation.EnableRetry;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 启动程序
 * 
 * @author wanji
 */
@SpringBootApplication(exclude = { DataSourceAutoConfiguration.class })
@EnableRetry
@EnableScheduling
public class WanjiApplication {
    public static void main(String[] args) {
        // System.setProperty("spring.devtools.restart.enabled", "false");
        SpringApplication.run(WanjiApplication.class, args);
        System.out.println("VanjeeAI  启动成功\n");
    }
}
