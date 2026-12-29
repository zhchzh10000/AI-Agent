package com.wanji.know.service.support;

import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.dto.general.KnowledgeAccessContext;
import com.wanji.know.dto.response.ChatKnowledgeBaseResponse;

import java.util.List;

/**
 * 通用智能体动态知识库范围解析器。
 *
 * <p>Web 与三方 API 共用同一套范围计算与校验；前端传入的 ID 只作为缩小范围的意图，
 * 不作为权限依据。</p>
 */
public interface AccessibleKnowledgeResolver {

    /** 解析用户可检索的二级知识库 ID（去重、过滤已删除） */
    List<Long> resolveLeafIds(Long userId);

    /** 密级扩展重载；本期 context=disabled，结果与上一方法一致 */
    List<Long> resolveLeafIds(Long userId, KnowledgeAccessContext context);

    /** 解析用户可检索的二级知识库实体 */
    List<AiKnowledge> resolveLeaves(Long userId);

    /** 聊天页知识库选择器数据（含父级目录名） */
    List<ChatKnowledgeBaseResponse> resolveChatKnowledgeList(Long userId);

    /**
     * 校验并归一化请求选择：
     * - requested == null -> 返回全部可访问叶子，豁免手动选择上限，但受平台硬上限保护
     * - requested.isEmpty() -> 返回空集合，调用方按“用户未选择”短路，不回退全部
     * - 显式数组数量 > max_kb_ids -> 抛 400，不截断
     * - 显式数组全部合法 -> 去重后返回
     * - 存在越权 ID -> 抛 403
     */
    List<Long> validateAndNormalize(Long userId, List<Long> requestedIds);

    /** 密级扩展重载；本期 context=disabled */
    List<Long> validateAndNormalize(Long userId, List<Long> requestedIds, KnowledgeAccessContext context);

    /** 单个知识库是否可读；禁止用作写入授权 */
    boolean isReadable(Long userId, Long knowledgeId);
}
