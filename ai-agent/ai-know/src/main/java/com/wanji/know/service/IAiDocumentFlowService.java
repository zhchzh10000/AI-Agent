package com.wanji.know.service;

import com.wanji.know.domain.AiDocumentFlow;

import java.util.List;
import java.util.Map;

/**
 * 文档流程节点服务
 */
public interface IAiDocumentFlowService {

    /**
     * 记录流程节点
     *
     * @param documentId   文档ID
     * @param nodeType     节点类型：create/submit/approve/resubmit/withdraw/edit
     * @param nodeStatus   节点状态：processing/pending/pass/reject/withdrawn
     * @param operatorId   操作人ID
     * @param operatorName 操作人姓名
     * @param comment      备注/反馈原因
     */
    void recordNode(Long documentId, String nodeType, String nodeStatus, String operatorId, String operatorName, String comment);

    /**
     * 记录流程节点（带快照）
     *
     * @param snapshotJson 快照 JSON，可为 null（为 null 时从文档构建）
     */
    void recordNode(Long documentId, String nodeType, String nodeStatus, String operatorId, String operatorName, String comment, String snapshotJson);

    /**
     * 按文档ID查询流程节点列表（按时间升序）
     */
    List<AiDocumentFlow> listByDocumentId(Long documentId);

    /**
     * 按流程节点ID获取快照内容
     *
     * @param flowId 流程节点ID
     * @return 快照 Map，与 docDetail 结构兼容；无快照时返回 null
     */
    Map<String, Object> getSnapshotByFlowId(Long flowId);
}
