package com.wanji.web.controller.know;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.wanji.common.annotation.Anonymous;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.dto.request.DirectSearchRequest;
import com.wanji.know.dto.response.KbDocumentResponse;
import com.wanji.know.mapper.AiKnowledgeMapper;
import com.wanji.know.service.IAiDocumentsService;
import com.wanji.know.service.IAiSearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 知识库直接搜索接口（不绑定智能体，绕过权限验证）
 * 
 * @author wanji
 */
@Tag(name = "知识库直接搜索接口")
@RestController
@RequestMapping("/knowledge/search")
@RequiredArgsConstructor
@Slf4j
public class KnowledgeBaseSearchController extends BaseController {

    private final IAiDocumentsService aiDocumentsService;
    private final AiKnowledgeMapper aiKnowledgeMapper;

    @Autowired
    @Qualifier("aiSearchEmbedServiceImpl")
    private IAiSearchService aiSearchEmbedService;

    @Autowired
    @Qualifier("aiSearchHybridServiceImpl")
    private IAiSearchService aiSearchHybridService;

    /**
     * 直接搜索知识库（不绑定智能体，无需权限验证，默认全知识库匹配）
     * 
     * @param request 搜索请求参数（只需question字段）
     * @return 搜索结果列表
     */
    @Operation(summary = "直接搜索知识库", description = "基于用户问题直接查询全知识库，不绑定智能体，无需权限验证，默认基于全知识库匹配")
    @PostMapping("/direct")
    @Anonymous
    @Valid
    public AjaxResult directSearch(@RequestBody DirectSearchRequest request) {
        log.info("直接搜索知识库，问题: {}, 搜索类型: {}",
                request.getQuestion(), request.getSearchType());

        // 参数验证
        if (StrUtil.isBlank(request.getQuestion())) {
            return error("搜索内容不能为空");
        }

        try {
            // 查询所有二级知识库（level=2），作为索引名称列表
            LambdaQueryWrapper<AiKnowledge> queryWrapper = Wrappers.lambdaQuery();
            queryWrapper.eq(AiKnowledge::getLevel, 2); // 只查询二级知识库
            List<AiKnowledge> allKnowledgeBases = aiKnowledgeMapper.selectList(queryWrapper);

            if (CollUtil.isEmpty(allKnowledgeBases)) {
                log.warn("系统中没有可用的知识库");
                return success(Collections.emptyList());
            }

            // 将知识库ID转换为索引名称列表（索引名称就是知识库ID的字符串形式）
            List<String> indexNames = allKnowledgeBases.stream()
                    .map(kb -> String.valueOf(kb.getId()))
                    .filter(StrUtil::isNotBlank)
                    .collect(Collectors.toList());

            log.info("查询到 {} 个知识库，索引列表: {}", allKnowledgeBases.size(), indexNames);

            // 根据搜索类型选择搜索服务
            IAiSearchService searchService;
            String searchType = StrUtil.isNotBlank(request.getSearchType())
                    ? request.getSearchType().toLowerCase()
                    : "embed";

            if ("hybrid".equals(searchType)) {
                searchService = aiSearchHybridService;
                log.info("使用混合搜索模式");
            } else {
                searchService = aiSearchEmbedService;
                log.info("使用向量搜索模式");
            }

            // 执行搜索
            List<KbDocument> kbDocuments = searchService.search(indexNames, request.getQuestion());

            if (CollUtil.isEmpty(kbDocuments)) {
                log.info("未搜索到相关结果");
                return success(Collections.emptyList());
            }

            log.info("搜索到 {} 条结果", kbDocuments.size());

            // 批量查询文档详情，补充标题等信息
            List<String> esDocIds = kbDocuments.stream()
                    .map(KbDocument::getId)
                    .filter(StrUtil::isNotBlank)
                    .collect(Collectors.toList());

            Map<String, com.wanji.know.domain.AiDocuments> documentsMap = aiDocumentsService
                    .getDocumentsByEsIds(esDocIds);

            // 转换为响应对象
            List<KbDocumentResponse> results = kbDocuments.stream()
                    .map(kbDocument -> {
                        KbDocumentResponse response = new KbDocumentResponse(kbDocument);
                        com.wanji.know.domain.AiDocuments doc = documentsMap.get(kbDocument.getId());
                        if (doc != null) {
                            response.setTitle(doc.getTitle());
                            response.setDocumentId(doc.getId());
                        }
                        return response;
                    })
                    .filter(response -> response.getDocumentId() != null) // 只返回能找到文档详情的记录
                    .collect(Collectors.toList());

            log.info("返回 {} 条有效结果", results.size());
            return success(results);

        } catch (IllegalArgumentException e) {
            log.error("搜索参数错误: {}", e.getMessage(), e);
            return error(e.getMessage());
        } catch (Exception e) {
            log.error("搜索知识库失败，问题: {}", request.getQuestion(), e);
            return error("搜索失败: " + e.getMessage());
        }
    }
}
