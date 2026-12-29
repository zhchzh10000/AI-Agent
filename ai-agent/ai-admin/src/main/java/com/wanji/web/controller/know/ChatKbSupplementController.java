package com.wanji.web.controller.know;

import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.dto.request.ChatKbSupplementSubmitRequest;
import com.wanji.know.service.IChatKbSupplementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Tag(name = "聊天知识库补充")
@RestController
@RequestMapping("/know/chat/kb-supplement")
@RequiredArgsConstructor
public class ChatKbSupplementController extends BaseController {

    private final IChatKbSupplementService chatKbSupplementService;

    @Operation(summary = "提交问答补充录入")
    @PostMapping
    public AjaxResult submit(@Valid @RequestBody ChatKbSupplementSubmitRequest req) {
        return success(chatKbSupplementService.submit(req, SecurityUtils.getUsername()));
    }

    @Operation(summary = "查询当前用户对某条助手消息的补充记录")
    @GetMapping("/by-message")
    public AjaxResult getByMessage(
            @RequestParam Long messageId,
            @RequestParam(required = false, defaultValue = "0") Integer versionOrder,
            @RequestParam(required = false) Long sessionId) {
        return success(chatKbSupplementService.getForMessage(
                messageId, versionOrder, sessionId, SecurityUtils.getUsername()));
    }

    @Operation(summary = "批量查询当前用户在各消息上的补充状态（用于列表标识）")
    @GetMapping("/batch")
    public AjaxResult batch(@RequestParam String messageIds) {
        List<Long> ids = Arrays.stream(messageIds.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Long::parseLong)
                .collect(Collectors.toList());
        return success(chatKbSupplementService.mapByMessageIds(ids, SecurityUtils.getUsername()));
    }

    @Operation(summary = "撤回补充录入（待审核文档）")
    @PutMapping("/{id}/withdraw")
    public AjaxResult withdraw(@PathVariable Long id) {
        return success(chatKbSupplementService.withdraw(id, SecurityUtils.getUsername()));
    }

    @Operation(summary = "补充录入统计（当前用户）")
    @GetMapping("/stats")
    public AjaxResult stats(
            @RequestParam Long agentId,
            @RequestParam(required = false) Long sessionId) {
        return success(chatKbSupplementService.getStats(agentId, sessionId, SecurityUtils.getUsername()));
    }

    @Operation(summary = "补充录入统计（按会话分组，当前用户）")
    @GetMapping("/stats/grouped")
    public AjaxResult statsGrouped(@RequestParam Long agentId) {
        return success(chatKbSupplementService.getStatsGrouped(agentId, SecurityUtils.getUsername()));
    }
}
