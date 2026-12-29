package com.wanji.know.chat;

import com.wanji.know.chat.context.ChatContextAssembler;
import com.wanji.know.chat.retrieval.ChatKnowledgeOrchestrator;
import com.wanji.know.chat.retrieval.RetrievalStageStats;
import com.wanji.know.chat.retrieval.StageEvent;
import com.wanji.know.chat.template.TemplateFieldHit;
import com.wanji.know.chat.turn.ChatTurnPlan;
import com.wanji.know.chat.turn.ChatTurnPlanner;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.dto.response.KbDocumentResponse;
import com.wanji.know.dto.response.WebSearchResult;
import lombok.Builder;
import lombok.Value;
import org.springframework.ai.chat.messages.Message;
import reactor.core.publisher.Sinks;

import java.util.List;

@Value
@Builder
public class ChatPipelineResult {

    ChatTurnPlan turnPlan;
    List<KbDocumentResponse> searchResults;
    /** 检索结果去重后的列表（= prompt 中【文档N】编号的同一份），供句末溯源 [N] 映射使用。 */
    List<KbDocumentResponse> uniqueDocuments;
    List<WebSearchResult> webResults;
    List<AiChatAttachment> attachments;
    List<Message> messages;
    String systemBase;
    String retrievalContextBlock;
    /** 检索分段统计（ES 命中/rerank 保留/是否短路），供 SSE retrieval_done 回显。可为 null。 */
    RetrievalStageStats retrievalStats;
    /** 检索过程实时进度通道：检索线程 emit StageEvent，SSE flux 订阅推前端。可为 null（无进度回显）。 */
    Sinks.Many<StageEvent> progressSink;
    /** 模板填充场景：各字段检索命中结果，供 SSE retrieval_done 回传前端渲染字段命中清单。非模板场景为 null。 */
    List<TemplateFieldHit> templateFieldHits;

    /** 附件处理摘要：原始/送入字数、是否切片截断、每文件明细，供 SSE attachment_summary 回显前端。无附件时为 null。 */
    AttachmentProcessingSummary attachmentSummary;

    public int totalPromptChars() {
        int n = systemBase != null ? systemBase.length() : 0;
        n += retrievalContextBlock != null ? retrievalContextBlock.length() : 0;
        return n;
    }
}
