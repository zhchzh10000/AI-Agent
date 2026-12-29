package com.wanji.web.controller.api;

import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.know.dto.request.SearchRequest;
import com.wanji.know.dto.request.TestSearchRequest;
import com.wanji.know.service.IAiAgentService;
import com.wanji.know.service.IAiDocumentsService;
import com.wanji.know.service.IAiSearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.*;

/**
 * Copyright © 2026 integration-projects-maven. All rights reserved.
 * ClassName AiAgentApiController.java
 * author ws
 * version 1.0.0
 * Description 智能体对外提供接口,只能使用apikey访问
 */
@Tag(name = "智能体对外提供接口")
@RestController
@RequiredArgsConstructor
@Slf4j
@RequestMapping("/api/v1")
public class AiAgentApiController extends BaseController {

    private final IAiAgentService aiAgentService;

    private final IAiDocumentsService aiDocumentsService;


    @Autowired
    @Qualifier("aiSearchHybridServiceImpl")
    public void setAiSearchHybridService(IAiSearchService aiSearchHybridService) {
        this.aiSearchHybridService = aiSearchHybridService;
    }

    private IAiSearchService aiSearchHybridService;


    @Autowired
    @Qualifier("aiSearchEmbedServiceImpl")
    public void setAiSearchEmbedServiceImpl(IAiSearchService aiSearchEmbedService) {
        this.aiSearchEmbedService = aiSearchEmbedService;
    }

    private IAiSearchService aiSearchEmbedService;


    /**
     * 查询知识库管理列表
     */
    @Operation(summary = "查询文档详情")
    @GetMapping("/document/{id}")
    public AjaxResult getAiDocument(@PathVariable Long id) {
        return success(aiDocumentsService.getAiDocument(id, false));
    }


    @Operation(summary = "搜索知识库")
    @PostMapping("/document/search")
    @Valid
    public AjaxResult search(@RequestBody SearchRequest searchRequest) {
        return success(aiAgentService.search(searchRequest));
    }

    @Operation(summary = "测试搜索知识库")
    @PostMapping("/test/document/search/{type}")
    @Valid
    public AjaxResult testSearch(@PathVariable String type, @RequestBody TestSearchRequest testSearchRequest) {
        if ("embed".equals(type)) {
            return success(aiSearchEmbedService.search(testSearchRequest.getIndexNames(), testSearchRequest.getContent()));
        } else {
            return success(aiSearchHybridService.search(testSearchRequest.getIndexNames(), testSearchRequest.getContent()));
        }
    }

}
