package com.wanji.know.util;

import com.wanji.know.domain.AiKnowledge;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KnowledgeShareAccessHelperTest {

    private static AiKnowledge level2Kb(long id, long deptId, int shared) {
        AiKnowledge k = new AiKnowledge();
        k.setId(id);
        k.setDeptId(deptId);
        k.setLevel(2);
        k.setShared(shared);
        return k;
    }

    @Test
    void ownDeptBound_alwaysRetrievableEvenWhenNotShared() {
        AiKnowledge kb = level2Kb(1L, 10L, 0);
        assertTrue(KnowledgeShareAccessHelper.allowsAgentRetrieval(kb, 10L, List.of(), true));
    }

    @Test
    void crossDeptBound_notShared_notRetrievable() {
        AiKnowledge kb = level2Kb(2L, 10L, 0);
        assertFalse(KnowledgeShareAccessHelper.allowsAgentRetrieval(kb, 20L, List.of(), true));
    }

    @Test
    void crossDeptBound_sharedToAll_retrievable() {
        AiKnowledge kb = level2Kb(2L, 10L, 1);
        assertTrue(KnowledgeShareAccessHelper.allowsAgentRetrieval(kb, 20L, List.of(), true));
    }

    @Test
    void crossDeptBound_shareRestored_becomesRetrievableAgain() {
        AiKnowledge kb = level2Kb(2L, 10L, 0);
        assertFalse(KnowledgeShareAccessHelper.allowsAgentRetrieval(kb, 20L, List.of(), true));
        kb.setShared(1);
        assertTrue(KnowledgeShareAccessHelper.allowsAgentRetrieval(kb, 20L, List.of(), true));
    }

    @Test
    void crossDeptBound_sharedButDeptOutOfScope_notRetrievable() {
        AiKnowledge kb = level2Kb(2L, 10L, 1);
        assertFalse(KnowledgeShareAccessHelper.allowsAgentRetrieval(kb, 20L, List.of(30L), true));
        assertTrue(KnowledgeShareAccessHelper.allowsAgentRetrieval(kb, 20L, List.of(20L), true));
    }

    @Test
    void notInSelectionScope_notRetrievableEvenIfShared() {
        AiKnowledge kb = level2Kb(2L, 10L, 1);
        assertFalse(KnowledgeShareAccessHelper.allowsAgentRetrieval(kb, 20L, List.of(), false));
    }
}
