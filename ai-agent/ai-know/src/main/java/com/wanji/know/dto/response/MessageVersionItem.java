package com.wanji.know.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 消息版本项（用于 getMessages 返回的 versions 数组）
 * <p>
 * 强反馈约定：versionOrder 0=当前展示内容（主表 content），1、2、3...=历史版本（versions[0]、[1]、[2]...）
 * 前端提交 feedback 时需携带 versionOrder，历史版本直接使用本字段值。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MessageVersionItem implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 该历史版本的 version_order（1、2、3...），前端提交 feedback 时原样回传 */
    private Integer versionOrder;
    private String content;
    private List<DocumentReference> references;
    /** 该历史版本的句级溯源（由 sentence_refs_json 反序列化，供版本切换后按偏移渲染） */
    private List<com.wanji.know.chat.citation.SentenceRef> sentenceRefs;
    private Boolean liked;
    private Boolean disliked;
    /** 该版本是否使用联网检索 */
    private Boolean usedWebSearch;
}
