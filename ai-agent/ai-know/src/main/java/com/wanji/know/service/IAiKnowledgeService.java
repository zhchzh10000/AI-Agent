package com.wanji.know.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.wanji.common.annotation.DataScope;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.dto.request.CreateKnowledgeRequest;
import com.wanji.know.dto.response.TreeKnowledgeResponse;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface IAiKnowledgeService extends IService<AiKnowledge> {

    List<AiKnowledge> selectAiKnowledgeList(AiKnowledge aiKnowledge);

    @DataScope(deptAlias = "ai_knowledge")
    List<TreeKnowledgeResponse> selectAiKnowledgeTree(AiKnowledge aiKnowledge);

    @DataScope(deptAlias = "ai_knowledge")
    List<TreeKnowledgeResponse> useKnowledgeTree(AiKnowledge aiKnowledge);

    List<AiKnowledge> selectSharedKnowledgeList(AiKnowledge aiKnowledge);

    List<TreeKnowledgeResponse> selectSharedKnowledgeTree(AiKnowledge aiKnowledge);

    void toggleShare(Long id, boolean shared, List<Long> deptIds);

    /** 查询二级知识库共享的部门范围；空列表表示全部其他部门 */
    List<Long> getShareDeptIds(Long knowledgeId);

    void assertKnowledgeReadable(Long knowledgeId);

    void createKnowledge(CreateKnowledgeRequest aiKnowledge);

    void updateKnowledge(Long id, CreateKnowledgeRequest aiKnowledge);

    @Transactional(rollbackFor = Exception.class)
    void deleteKnowledge(Long id);
}
