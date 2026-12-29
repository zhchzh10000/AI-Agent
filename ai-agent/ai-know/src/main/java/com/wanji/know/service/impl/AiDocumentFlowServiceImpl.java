package com.wanji.know.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanji.know.domain.AiChunks;
import com.wanji.know.domain.AiDocumentFlow;
import com.wanji.know.dto.response.AiDocumentResponse;
import com.wanji.know.mapper.AiDocumentFlowMapper;
import com.wanji.know.service.IAiDocumentFlowService;
import com.wanji.know.service.IAiDocumentsService;
import com.wanji.common.utils.StringUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class AiDocumentFlowServiceImpl implements IAiDocumentFlowService {

    private final AiDocumentFlowMapper flowMapper;
    private final IAiDocumentsService documentsService;
    private final ObjectMapper objectMapper;

    @Override
    public void recordNode(Long documentId, String nodeType, String nodeStatus, String operatorId, String operatorName, String comment) {
        recordNode(documentId, nodeType, nodeStatus, operatorId, operatorName, comment, null);
    }

    @Override
    public void recordNode(Long documentId, String nodeType, String nodeStatus, String operatorId, String operatorName, String comment, String snapshotJson) {
        String snapshot = (snapshotJson != null && !snapshotJson.isEmpty()) ? snapshotJson : buildContentSnapshot(documentId);
        AiDocumentFlow flow = new AiDocumentFlow();
        flow.setDocumentId(documentId);
        flow.setNodeType(nodeType);
        flow.setNodeStatus(nodeStatus);
        flow.setOperatorId(operatorId);
        flow.setOperatorName(operatorName);
        flow.setComment(comment);
        flow.setSnapshotJson(snapshot);
        flowMapper.insert(flow);
    }

    @Override
    public List<AiDocumentFlow> listByDocumentId(Long documentId) {
        return flowMapper.selectByDocumentId(documentId);
    }

    @Override
    public Map<String, Object> getSnapshotByFlowId(Long flowId) {
        if (flowId == null) {
            return null;
        }
        AiDocumentFlow flow = flowMapper.selectById(flowId);
        if (flow == null || StringUtils.isEmpty(flow.getSnapshotJson())) {
            return null;
        }
        try {
            return objectMapper.readValue(flow.getSnapshotJson(), new TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            log.warn("解析流程快照失败, flowId={}", flowId, e);
            return null;
        }
    }

    private String buildContentSnapshot(Long documentId) {
        try {
            AiDocumentResponse doc = documentsService.getAiDocument(documentId, false);
            if (doc == null) {
                return null;
            }
            Map<String, Object> snapshot = new HashMap<>();
            snapshot.put("title", doc.getTitle());
            snapshot.put("docType", doc.getDocType());
            snapshot.put("tags", doc.getTags());
            snapshot.put("attachments", doc.getAttachments());
            snapshot.put("filePath", doc.getFilePath());
            snapshot.put("htmlPath", doc.getHtmlPath());
            snapshot.put("previewStatus", doc.getPreviewStatus());
            snapshot.put("previewError", doc.getPreviewError());
            if (doc.getChunks() != null && !doc.getChunks().isEmpty()) {
                List<Map<String, Object>> chunksList = new ArrayList<>();
                for (AiChunks c : doc.getChunks()) {
                    Map<String, Object> chunk = new HashMap<>();
                    chunk.put("contentFormatted", c.getContentFormatted());
                    chunk.put("contentPlain", c.getContentPlain());
                    chunksList.add(chunk);
                }
                snapshot.put("chunks", chunksList);
            }
            return objectMapper.writeValueAsString(snapshot);
        } catch (Exception e) {
            log.warn("构建流程快照失败, documentId={}", documentId, e);
            return null;
        }
    }
}
