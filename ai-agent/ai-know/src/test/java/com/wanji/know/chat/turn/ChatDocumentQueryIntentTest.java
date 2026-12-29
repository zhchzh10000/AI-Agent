package com.wanji.know.chat.turn;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("ChatDocumentQueryIntent 单元测试")
class ChatDocumentQueryIntentTest {

    @Test
    void summary_detectsCommonPhrases() {
        assertTrue(ChatDocumentQueryIntent.isSummaryQuery("请总结智慧高速的解决方案"));
        assertTrue(ChatDocumentQueryIntent.isSummaryQuery("概述一下该方案"));
        assertTrue(ChatDocumentQueryIntent.isSummaryQuery("全文讲了什么"));
        assertFalse(ChatDocumentQueryIntent.isSummaryQuery("智慧高速的参数是多少"));
        assertFalse(ChatDocumentQueryIntent.isSummaryQuery(null));
        assertFalse(ChatDocumentQueryIntent.isSummaryQuery(""));
    }

    @Test
    void chapterOverview_detectsMultiChapterQuestions() {
        assertTrue(ChatDocumentQueryIntent.isChapterOverviewQuery("5章节分别描述了什么"));
        assertTrue(ChatDocumentQueryIntent.isChapterOverviewQuery("全域智慧停车解决方案中有5章节，分别描述了什么"));
        assertTrue(ChatDocumentQueryIntent.isChapterOverviewQuery("各章节讲了什么"));
        assertFalse(ChatDocumentQueryIntent.isChapterOverviewQuery("痛点分析有哪些"));
    }

    @Test
    void chapterDetail_detectsDeepDiveQuestions() {
        assertTrue(ChatDocumentQueryIntent.isChapterDetailQuery("详细说明一下痛点分析"));
        assertTrue(ChatDocumentQueryIntent.isChapterDetailQuery("具体介绍一下背景现状"));
        assertFalse(ChatDocumentQueryIntent.isChapterDetailQuery("痛点分析"));
    }

    @Test
    void needsExpand_forChapterAndSummary() {
        assertTrue(ChatDocumentQueryIntent.needsDocumentExpand("总结一下全域智慧停车解决方案"));
        assertTrue(ChatDocumentQueryIntent.needsDocumentExpand("5章节分别描述了什么"));
        assertTrue(ChatDocumentQueryIntent.needsDocumentExpand("详细说明一下痛点分析"));
        assertTrue(ChatDocumentQueryIntent.needsDocumentExpand("痛点分析有啥"));
        assertFalse(ChatDocumentQueryIntent.needsDocumentExpand("智慧高速的参数是多少"));
    }

    @Test
    void extractChapterKeywords_findsNamedSections() {
        assertTrue(ChatDocumentQueryIntent.extractChapterKeywords("5章节中的痛点分析有啥").contains("痛点分析"));
        assertTrue(ChatDocumentQueryIntent.extractChapterKeywords("背景现状怎么样").contains("背景现状"));
        assertFalse(ChatDocumentQueryIntent.extractChapterKeywords("智慧停车方案有哪些").contains("解决思路"));
    }

    @Test
    void stats_detectsFrequencyPhrases() {
        assertTrue(ChatDocumentQueryIntent.isStatsQuery("统计一下报警出现多少次"));
        assertTrue(ChatDocumentQueryIntent.isStatsQuery("这个词的频率"));
        assertFalse(ChatDocumentQueryIntent.isStatsQuery("怎么处理报警"));
    }
}
