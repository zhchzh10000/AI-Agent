package com.wanji.web.controller.open;

import com.wanji.common.annotation.Anonymous;
import com.wanji.know.integration.feishu.FeishuEventCallbackService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 飞书开放平台 HTTP 事件（URL 校验、卡片交互等）。需在飞书应用「事件订阅」中配置本服务公网地址 + /open/feishu/event。
 */
@RestController
@RequestMapping("/open/feishu")
@RequiredArgsConstructor
@Anonymous
public class FeishuOpenEventController {

    private final FeishuEventCallbackService feishuEventCallbackService;

    @PostMapping(value = "/event", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public String event(@RequestBody String body) {
        return feishuEventCallbackService.handleEventBody(body);
    }
}
