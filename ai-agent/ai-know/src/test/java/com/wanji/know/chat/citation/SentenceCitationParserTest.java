package com.wanji.know.chat.citation;

import com.wanji.know.dto.response.KbDocumentResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("句末溯源解析")
class SentenceCitationParserTest {

    private final SentenceCitationParser parser = new SentenceCitationParser();

    @Test
    @DisplayName("连续引用同一文档的相邻句子合并为一条引用")
    void mergesAdjacentSameSourceSentences() {
        String raw = "设备卡死时可先按以下步骤处理：[1]\n\n"
                + "1. 点击设备下方螺丝刀图标。[1]\n\n"
                + "2. 点击关闭贴片机。[1]\n\n"
                + "3. 待设备黑屏后，关闭电源，等待30秒后重新开启电源。[1]\n\n"
                + "如果重启后仍无法正常启动，建议进一步排查硬件问题。";
        List<KbDocumentResponse> docs = List.of(doc("贴片机使用手册", 101L));

        CitationResult result = parser.parse(raw, docs);

        List<SentenceRef> refs = result.getSentenceRefs();
        assertEquals(1, refs.size(), "四句同源引用应合并为一条");
        SentenceRef ref = refs.get(0);
        assertEquals(1, ref.getCitations().size());

        String clean = result.getCleanContent();
        int expectedEnd = clean.indexOf("重新开启电源。") + "重新开启电源。".length() - 1;
        assertEquals(0, ref.getStartOffset());
        assertEquals(expectedEnd, ref.getEndOffset());
        // 合并区间的 sentenceText 必须是清洗后正文的精确子串（前端用它反查定位）
        assertEquals(clean.substring(ref.getStartOffset(), ref.getEndOffset() + 1), ref.getSentenceText());
        assertTrue(ref.getSentenceText().contains("1. 点击设备下方螺丝刀图标。"));
        assertTrue(ref.getSentenceText().contains("3. 待设备黑屏后，关闭电源，等待30秒后重新开启电源。"));
    }

    @Test
    @DisplayName("中间夹有无引用正文时不合并")
    void doesNotMergeAcrossUnreferencedText() {
        String raw = "第一句内容。[1]\n\n中间一句没有任何引用。\n\n第三句内容。[1]";
        List<KbDocumentResponse> docs = List.of(doc("文档A", 101L));

        List<SentenceRef> refs = parser.parse(raw, docs).getSentenceRefs();

        assertEquals(2, refs.size());
        assertEquals("第一句内容。", refs.get(0).getSentenceText());
        assertEquals("第三句内容。", refs.get(1).getSentenceText());
    }

    @Test
    @DisplayName("引用不同文档时不合并")
    void doesNotMergeDifferentSources() {
        String raw = "第一句内容。[1]\n\n第二句内容。[2]";
        List<KbDocumentResponse> docs = List.of(doc("文档A", 101L), doc("文档B", 102L));

        List<SentenceRef> refs = parser.parse(raw, docs).getSentenceRefs();

        assertEquals(2, refs.size());
        assertEquals("文档A", refs.get(0).getCitations().get(0).getDocumentName());
        assertEquals("文档B", refs.get(1).getCitations().get(0).getDocumentName());
    }

    @Test
    @DisplayName("同一组文档但标注顺序不同，仍视为同源并合并")
    void mergesSameSourceSetRegardlessOfMarkerOrder() {
        String raw = "第一句内容。[1][2]\n\n第二句内容。[2][1]";
        List<KbDocumentResponse> docs = List.of(doc("文档A", 101L), doc("文档B", 102L));

        List<SentenceRef> refs = parser.parse(raw, docs).getSentenceRefs();

        assertEquals(1, refs.size());
        assertEquals(2, refs.get(0).getCitations().size());
        // 合并后保留首句的引用顺序，前端卡片顺序稳定
        assertEquals("文档A", refs.get(0).getCitations().get(0).getDocumentName());
        assertEquals("文档B", refs.get(0).getCitations().get(1).getDocumentName());
    }

    @Test
    @DisplayName("无标注时返回空引用列表")
    void returnsEmptyWhenNoMarkers() {
        List<SentenceRef> refs = parser.parse("普通回答，没有标注。", List.of(doc("文档A", 101L)))
                .getSentenceRefs();

        assertTrue(refs.isEmpty());
    }

    @Test
    @DisplayName("容错：标注写在句末标点之前也能解析")
    void toleratesMarkerBeforeSentenceTerminator() {
        String raw = "贴装偏移通常为程序坐标错误[1]。\n\n编码器故障需更换F16保险[2]。";
        List<KbDocumentResponse> docs = List.of(doc("文档A", 101L), doc("文档B", 102L));

        CitationResult result = parser.parse(raw, docs);

        List<SentenceRef> refs = result.getSentenceRefs();
        assertEquals(2, refs.size());
        assertEquals("贴装偏移通常为程序坐标错误。", refs.get(0).getSentenceText());
        assertEquals("编码器故障需更换F16保险。", refs.get(1).getSentenceText());
        // 标注必须从正文剔除，前端不应再看到 [1]/[2]
        assertTrue(!result.getCleanContent().contains("[1]"));
        assertTrue(!result.getCleanContent().contains("[2]"));
    }

    @Test
    @DisplayName("句中标注仍不解析，保留在正文")
    void doesNotParseMidSentenceMarker() {
        String raw = "这是[1]一个句中标注意图。";
        List<KbDocumentResponse> docs = List.of(doc("文档A", 101L));

        CitationResult result = parser.parse(raw, docs);

        assertTrue(result.getSentenceRefs().isEmpty());
        assertTrue(result.getCleanContent().contains("[1]"));
    }

    @Test
    @DisplayName("思考区内的标注不产引用，只取最终回答正文")
    void ignoresMarkersInsideThinking() {
        String raw = "<thinking>用户问贴片机精度。我们这样写：贴片机精度受基准点定位影响[1]。"
                + "另外可以重新制作MARK影像[1]。</thinking>"
                + "贴片机精度受基准点定位影响，可以重新制作MARK影像。[1]";
        List<KbDocumentResponse> docs = List.of(doc("贴片机使用手册", 8842L));

        CitationResult result = parser.parse(raw, docs);

        List<SentenceRef> refs = result.getSentenceRefs();
        assertEquals(1, refs.size(), "只有正文里的标注产引用，思考草稿不产");
        SentenceRef ref = refs.get(0);
        assertEquals(0, ref.getStartOffset(), "偏移相对正文起算");
        assertEquals("贴片机精度受基准点定位影响，可以重新制作MARK影像。", ref.getSentenceText());
        assertEquals(ref.getSentenceText().length(), ref.getEndOffset() - ref.getStartOffset() + 1,
                "endOffset 为闭区间");

        // 展示口径不变：thinking 原样保留，标注（含思考区）仍从正文剔除
        String clean = result.getCleanContent();
        assertTrue(clean.contains("<thinking>"));
        assertTrue(clean.contains("</thinking>"));
        assertFalse(clean.contains("[1]"));
        assertTrue(clean.endsWith(ref.getSentenceText()));
    }

    @Test
    @DisplayName("正文偏移相对正文起算，不含思考前缀与首尾空白")
    void offsetsAreRelativeToAnswerBody() {
        String raw = "<thinking>先想想。</thinking>\n\n第一句内容。[1]第二句内容。";
        List<KbDocumentResponse> docs = List.of(doc("文档A", 101L));

        List<SentenceRef> refs = parser.parse(raw, docs).getSentenceRefs();

        assertEquals(1, refs.size());
        // 正文 = "第一句内容。第二句内容。"，思考前缀与前导换行都不计入偏移
        assertEquals(0, refs.get(0).getStartOffset());
        assertEquals("第一句内容。", refs.get(0).getSentenceText());
    }

    @Test
    @DisplayName("思考结尾无句末标点时，正文首句不吞掉 thinking 标签")
    void firstBodySentenceDoesNotContainThinkTag() {
        String raw = "<thinking>我再想想</thinking>正文第一句。[1]";
        List<KbDocumentResponse> docs = List.of(doc("文档A", 101L));

        List<SentenceRef> refs = parser.parse(raw, docs).getSentenceRefs();

        assertEquals(1, refs.size());
        assertEquals("正文第一句。", refs.get(0).getSentenceText());
        assertFalse(refs.get(0).getSentenceText().contains("thinking"));
    }

    @Test
    @DisplayName("只有思考、没有正文时不产引用（含未闭合 thinking）")
    void returnsNoRefsWhenBodyEmpty() {
        List<KbDocumentResponse> docs = List.of(doc("文档A", 101L));

        assertTrue(parser.parse("<thinking>草稿结论[1]。</thinking>", docs).getSentenceRefs().isEmpty());
        // 流被切断、闭合标签缺失时同样视为无正文
        assertTrue(parser.parse("<thinking>草稿结论[1]。", docs).getSentenceRefs().isEmpty());
    }

    @Test
    @DisplayName("同一句内的重复标注只保留一条引用")
    void dedupesRepeatedCitationInSameSentence() {
        String raw = "这是结论。[1][1]";
        List<KbDocumentResponse> docs = List.of(doc("文档A", 101L));

        List<SentenceRef> refs = parser.parse(raw, docs).getSentenceRefs();

        assertEquals(1, refs.size());
        assertEquals(1, refs.get(0).getCitations().size(), "[1][1] 同文档只保留一条");
    }

    @Test
    @DisplayName("句尾换行不进入 sentenceText，正文切片与偏移一致")
    void trimsTrailingNewlineFromSentenceText() {
        String raw = "- 第一项。[1]\n- 第二项。[2]";
        List<KbDocumentResponse> docs = List.of(doc("文档A", 101L), doc("文档B", 102L));

        CitationResult result = parser.parse(raw, docs);
        List<SentenceRef> refs = result.getSentenceRefs();

        assertEquals(2, refs.size());
        assertEquals("- 第一项。", refs.get(0).getSentenceText());
        assertEquals("- 第二项。", refs.get(1).getSentenceText());
        // 不变量：正文在 [startOffset, endOffset] 的切片必须等于 sentenceText
        String body = result.getCleanContent();
        for (SentenceRef ref : refs) {
            assertEquals(ref.getSentenceText(),
                    body.substring(ref.getStartOffset(), ref.getEndOffset() + 1));
        }
    }

    private static KbDocumentResponse doc(String title, Long documentId) {
        KbDocumentResponse doc = new KbDocumentResponse();
        doc.setTitle(title);
        doc.setDocumentId(documentId);
        doc.setPageNumber(1);
        doc.setContent("标题：" + title + "\n" + title + "的正文内容，用于校验原文摘录。");
        return doc;
    }
}
