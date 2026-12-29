package com.wanji.know.service;

import com.wanji.know.domain.AiSkill;
import com.wanji.know.dto.SkillDetailResponse;
import com.wanji.know.dto.SkillSaveRequest;
import com.wanji.know.dto.skill.PublicSkillListItemResponse;
import com.wanji.know.dto.skill.SkillPublishInfoResponse;
import com.wanji.know.dto.skill.SkillPublicDetailResponse;

import java.util.List;

public interface IAiSkillService {

    List<AiSkill> selectVisibleList(AiSkill query, String currentUsername);

    /** 智能伙伴：他人公开技能（分页由 Controller startPage 控制） */
    List<AiSkill> selectPartnerPublicCatalog(String currentUsername, String searchKeyword);

    SkillDetailResponse getDetailWithFiles(Long id, String currentUsername);

    /**
     * 技能流式对话用：仅元数据（名称、英文名等），不加载技能包文件内容，避免重复传输 SKILL 正文。
     */
    SkillDetailResponse getDetailForSkillStream(Long id, String currentUsername);

    Long createSkill(SkillSaveRequest request, String username);

    int updateSkill(Long id, SkillSaveRequest request, String username, boolean isAdmin);

    int deleteByIds(Long[] ids, String username, boolean isAdmin);

    int publish(Long id, String username, boolean isAdmin);

    void incUsageCount(Long id);

    /**
     * 所有者切换公开/私有
     */
    int togglePublic(Long id, boolean isPublic, String username);

    /**
     * 创建/更新与工作区英文名对应的草稿行（{@code status=pending}），供创建工作区会话、mock-stream 使用。
     */
    Long ensureWorkspaceDraft(String nameRaw, String displayName, String description, String tags,
            Boolean isPublic, String username);

    /** 查找当前用户对某英文名下的草稿技能 id；不存在则返回 null */
    Long findWorkspaceDraftSkillId(String nameRaw, String username);

    /**
     * 对外发布（需 status=active 且 SKILL.md 非空）；同时开通页面与 API。
     */
    SkillPublishInfoResponse openExternalPublish(Long id, String username, boolean isAdmin);

    /** 对外下线 */
    SkillPublishInfoResponse closeExternalPublish(Long id, String username, boolean isAdmin);

    /** 平台内查询对外发布状态 */
    SkillPublishInfoResponse getPublishInfo(Long id, String username, boolean isAdmin);

    /** 公开详情页数据；未发布或已下线抛 404 */
    SkillPublicDetailResponse getPublicDetailByPublishKey(String publishKey);

    /** 已对外发布技能元数据（使用页 bootstrap）；未发布抛 404 */
    SkillDetailResponse getDetailForPublishedPage(Long skillId);

    /** 校验技能已对外发布；否则抛 404 */
    AiSkill requirePublishedSkill(Long skillId);

    /** 按 publishKey 解析并校验已发布；否则抛 404 */
    AiSkill requirePublishedSkillByKey(String publishKey);

    /**
     * 公开端已发布技能列表（仅展示字段），供 agentChat 公开页技能选择。
     * 仅返回 {@code publishStatus=open} 且 {@code publishKey} 非空的技能。
     */
    List<PublicSkillListItemResponse> listPublishedSkills();
}
