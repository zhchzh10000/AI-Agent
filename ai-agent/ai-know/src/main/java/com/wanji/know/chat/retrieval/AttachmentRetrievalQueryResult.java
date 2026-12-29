package com.wanji.know.chat.retrieval;

import lombok.Builder;
import lombok.Value;

import java.util.Collections;
import java.util.List;

/**
 * 附件驱动的 KB / 联网检索 query 构建结果。
 */
@Value
@Builder
public class AttachmentRetrievalQueryResult {

    String kbRetrievalQuery;
  @Builder.Default
    List<String> kbFallbackQueries = Collections.emptyList();
    String webSearchQuery;
    boolean attachmentDriven;
    long buildMs;

    public static AttachmentRetrievalQueryResult fallback(String query, long buildMs) {
        String q = query != null ? query : "";
        return AttachmentRetrievalQueryResult.builder()
                .kbRetrievalQuery(q)
                .kbFallbackQueries(Collections.emptyList())
                .webSearchQuery(q)
                .attachmentDriven(false)
                .buildMs(buildMs)
                .build();
    }
}
