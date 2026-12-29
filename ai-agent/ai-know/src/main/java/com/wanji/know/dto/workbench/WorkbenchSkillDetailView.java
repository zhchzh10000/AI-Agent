package com.wanji.know.dto.workbench;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 管理端技能详情：元数据 + 技能包文件。
 */
@Value
@Builder
public class WorkbenchSkillDetailView {

    WorkbenchAdminSkillView skill;

    List<FileView> files;

    /** 文件清单（不内联内容） */
    List<WorkbenchFileManifestEntry> fileList;

    @Value
    @Builder
    public static class FileView {

        Long id;

        String path;

        String content;
    }
}
