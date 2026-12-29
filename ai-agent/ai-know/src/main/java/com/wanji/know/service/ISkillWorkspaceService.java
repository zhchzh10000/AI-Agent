package com.wanji.know.service;

import com.wanji.know.dto.skill.SkillFileItem;
import com.wanji.know.dto.skill.SkillFilePayload;
import com.wanji.know.dto.skill.SkillWorkspaceState;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 技能包磁盘工作区。
 * <ul>
 *   <li>创建草稿：{@code profile/skill-workspace/users/{user}/drafts/{skillName}/}</li>
 *   <li>个人实例：{@code profile/skill-workspace/users/{user}/skills/{instanceId}/}</li>
 *   <li>会话附件：{@code users/{user}/.sessions/{sessionId}/attachments/}</li>
 *   <li>模型产出：{@code users/{user}/outputs/}（与 {@code .sessions} 同级，用户级，不按 session 分目录）</li>
 *   <li>遗留全局：{@code profile/skill-workspace/{skillName}/}（只读兼容，迁移后不再写入）</li>
 * </ul>
 */
public interface ISkillWorkspaceService {

    java.nio.file.Path resolveUserInstanceRootPath(String username, Long instanceId);

    /** 用户个人工作区根目录绝对路径：{@code profile/skill-workspace/users/{username}/} */
    String resolveUserWorkspaceRootAbsolutePath(String username);

    String buildInstanceWorkspaceRelPath(String username, Long instanceId);

    boolean instanceWorkspaceExists(String username, Long instanceId);

    /** 统计个人实例工作区内文件数量（不含目录） */
    int countInstanceFiles(String username, Long instanceId);

    boolean pathExists(java.nio.file.Path path);

    void promoteDraftOrLegacyToInstance(String username, String skillName, Long instanceId) throws java.io.IOException;

    void copyWorkspaceTree(java.nio.file.Path sourceRoot, java.nio.file.Path targetRoot) throws java.io.IOException;

    void deleteUserInstanceWorkspace(String username, Long instanceId) throws java.io.IOException;

    void deleteUserDraftWorkspace(String username, String skillName) throws java.io.IOException;

    /**
     * 创建目录结构 references、scripts、assets，写入默认 SKILL.md，并返回当前状态（含子目录中已有文件）。
     */
    SkillWorkspaceState initWorkspace(String skillName, String displayName, String ownerUsername) throws java.io.IOException;

    /** 与磁盘同步 SKILL.md */
    void writeSkillMd(String skillName, String content, String ownerUsername) throws java.io.IOException;

    /** 上传文件到 references、scripts 或 assets 子目录（kind：ref / script / asset） */
    SkillFileItem uploadToFolder(String skillName, String kind, MultipartFile file, String ownerUsername) throws java.io.IOException;

    /** 删除虚拟包内文件，如 /references/a.md、/assets/logo.png */
    void deleteFile(String skillName, String virtualPath, String ownerUsername) throws java.io.IOException;

    /** 重新读取磁盘状态 */
    SkillWorkspaceState loadState(String skillName, String ownerUsername) throws java.io.IOException;

    /** 读取个人技能实例对应磁盘工作区状态 */
    SkillWorkspaceState loadStateByInstance(String username, Long instanceId) throws java.io.IOException;

    /** 读取用户个人工作区根目录（users/{username}/）下全部文件与目录 */
    SkillWorkspaceState loadPartnerUserWorkspace(String username) throws java.io.IOException;

    /**
     * 遍历工作区常规文件，返回虚拟路径（以 / 开头）与可读文本内容；工作区不存在时返回空列表。
     * 用于技能详情等与旧版 AiSkillFile 列表对等的展示结构。
     */
    List<SkillFilePayload> collectFilesForDb(String skillName, String ownerUsername) throws java.io.IOException;

    /**
     * 清空后按列表写入工作区（与旧版整表替换 ai_skill_file 行为一致）；paths 须为 / 开头的相对技能根路径。
     *
     * @param preserveNonSkillOnEmptyBody 为 true 时（完成创建向导、首次落库）：除 SKILL.md 外，若正文为 null 或空串且清空前磁盘上该路径已有内容，则保留磁盘字节。
     *                                    用于 zip 导入后前端未带回正文的条目。为 false 时（技能详情保存）：空串表示用户刻意清空该文件。
     */
    void replaceAllWorkspaceFiles(String skillName, List<SkillFilePayload> files, boolean preserveNonSkillOnEmptyBody,
            String ownerUsername) throws java.io.IOException;

    /**
     * 将路径列表所指文件<strong>写入/覆盖</strong>当前工作区内对应位置（增量合并）。
     * 禁止写入 SKILL.md，请改用 {@link #writeSkillMd}。
     */
    void mergeWorkspaceFiles(String skillName, List<SkillFilePayload> files, String ownerUsername)
            throws java.io.IOException;

    /** 技能英文名目录变更时：将整个工作区目录从旧名迁到新名（新名已存在则失败） */
    void moveWorkspaceIfPresent(String fromSkillName, String toSkillName) throws java.io.IOException;

    /** 删除技能对应工作区目录（若存在） */
    void deleteWorkspaceIfPresent(String skillName) throws java.io.IOException;

    /** 读取 SKILL.md 前若干行；ownerUsername 用于定位个人工作区 */
    String readSkillMdPreviewLines(String skillName, int lineCount, String ownerUsername) throws java.io.IOException;

    /** 是否存在非空 SKILL.md（ownerUsername 用于个人工作区） */
    boolean hasNonEmptySkillMd(String skillName, String ownerUsername) throws java.io.IOException;

    /** 读取 SKILL.md 全文（超过 maxChars 时截断）；无文件或异常时返回 null */
    String readSkillMdContent(String skillName, int maxChars) throws java.io.IOException;

    /** 是否存在非空 SKILL.md（用于发布校验，仅遗留路径） */
    boolean hasNonEmptySkillMd(String skillName) throws java.io.IOException;

    /**
     * 将技能 zip 解压到工作区根目录（覆盖已有工作区文件），并返回当前状态。
     * 压缩包内需含 SKILL.md（根目录或唯一一层子目录内）；自动补全 references / scripts / assets 空目录。
     */
    SkillWorkspaceState importWorkspaceFromZip(String skillName, String displayName, MultipartFile zipFile,
            String ownerUsername) throws java.io.IOException;
}
