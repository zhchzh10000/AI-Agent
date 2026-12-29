package com.wanji.know.chat.context;

import cn.hutool.core.util.StrUtil;
import com.wanji.know.dto.response.KbDocumentResponse;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 全轮知识库文档编号表：跨 {@code retrieve_kb} 步骤统一编号，编号即提示词 {@code 【文档N】} 中的 N。
 *
 * <p>背景：聚合回答由多个材料块拼接而成，各块原先独立从「文档1」开始编号，后处理却按各步文档
 * 直接拼接的顺序映射，计划中出现两个及以上知识库检索步时会出现「编号正确、文档错误」的静默错配。
 * 本表在一次任务内共享，保证提示词编号与后处理映射同源且全轮唯一。</p>
 *
 * <p>去重口径必须与 {@link ChatContextAssembler#dedupeDocuments(List)} 完全一致
 * （trim 后前 300 字相等，或双方都超过 100 字且前 100 字相等），否则会出现
 * 「提示词认为是两篇、编号表认为是一篇」的分叉。</p>
 *
 * <p>使用约束：TaskOrchestrator 顺序执行各步，本类不保证线程安全。</p>
 */
public final class DocumentNumberRegistry {

    /** 已登记文档，按首次出现顺序；下标 i 对应编号 i + 1。 */
    private final List<KbDocumentResponse> ordered = new ArrayList<>();
    /** 与 {@link #ordered} 一一对应的内容判重键。 */
    private final List<String> contentKeys = new ArrayList<>();

    /**
     * 预览编号：已登记返回原编号，未登记返回「下一个可用编号」，但不写入。
     * 供 {@link ChatContextAssembler#appendKbSections} 在预算校验前拼出候选 section 长度，
     * 只有真正写入 prompt 的文档才调用 {@link #register(KbDocumentResponse)}。
     *
     * @return 全局编号（从 1 开始）；文档为空或正文为空时返回 -1
     */
    public int previewNumber(KbDocumentResponse doc) {
        String key = ChatContextAssembler.contentKeyOf(doc);
        if (StrUtil.isBlank(key)) {
            return -1;
        }
        Integer existing = findNumber(key);
        return existing != null ? existing : ordered.size() + 1;
    }

    /**
     * 登记文档并返回全局编号；重复文档复用首次分配的编号。
     *
     * @return 全局编号（从 1 开始）；文档为空或正文为空时返回 -1
     */
    public int register(KbDocumentResponse doc) {
        String key = ChatContextAssembler.contentKeyOf(doc);
        if (StrUtil.isBlank(key)) {
            return -1;
        }
        Integer existing = findNumber(key);
        if (existing != null) {
            return existing;
        }
        ordered.add(doc);
        contentKeys.add(key);
        return ordered.size();
    }

    /** 已登记文档的编号；未登记返回 null（例如因预算截断未进入 prompt 的文档）。 */
    public Integer numberOrNull(KbDocumentResponse doc) {
        String key = ChatContextAssembler.contentKeyOf(doc);
        if (StrUtil.isBlank(key)) {
            return null;
        }
        return findNumber(key);
    }

    /** 已登记文档数（= 实际进入 prompt 的知识库文档数）。 */
    public int size() {
        return ordered.size();
    }

    /** 已登记文档，按首次出现顺序；下标 i 对应编号 i + 1。 */
    public List<KbDocumentResponse> ordered() {
        return Collections.unmodifiableList(ordered);
    }

    private Integer findNumber(String key) {
        for (int i = 0; i < contentKeys.size(); i++) {
            if (ChatContextAssembler.isSameContentKey(key, contentKeys.get(i))) {
                return i + 1;
            }
        }
        return null;
    }
}
