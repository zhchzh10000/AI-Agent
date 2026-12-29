package com.wanji.know.service;

import com.wanji.know.domain.AiSkillInstance;
import com.wanji.know.dto.skill.SkillInstanceResponse;

import java.util.List;

public interface IAiSkillInstanceService {

    List<SkillInstanceResponse> listMyInstances(String username);

    SkillInstanceResponse getInstanceDetail(Long instanceId, String username);

    AiSkillInstance requireOwnedInstance(Long instanceId, String username);

    /**
     * 为目录技能创建作者 owned 实例，并将 draft/legacy 工作区迁入实例目录。
     */
    AiSkillInstance createOwnedInstanceAndPromoteWorkspace(Long catalogSkillId, String username, String skillName);

    /**
     * 获取或创建作者的 owned 实例（用于旧数据兼容）。
     */
    AiSkillInstance ensureOwnedInstance(Long catalogSkillId, String username, String skillName);

    Long installFromCatalog(Long catalogSkillId, String username);

    void uninstallInstance(Long instanceId, String username);

    /**
     * 聊天/流式：将 catalog skillId 解析为当前用户的实例 ID。
     */
    Long resolveInstanceIdForChat(Long catalogSkillId, String username);

    void deleteOwnedInstanceForCatalog(Long catalogSkillId, String username);

    String resolveWorkspaceAbsolutePath(Long instanceId, String username);

    /**
     * 技能改名后，把该 catalog 下所有 active 实例的 displayName 快照同步为新值。
     * 聊天框技能标签取自 instance.displayName 快照，不同步会停留在旧名。
     *
     * @param catalogSkillId 目录技能 ID
     * @param newDisplayName  新的展示名称
     * @return 受影响行数
     */
    int syncDisplayNameByCatalog(Long catalogSkillId, String newDisplayName);
}
