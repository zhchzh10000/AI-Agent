package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiDocuments;
import org.apache.ibatis.annotations.Param;

import java.util.Map;

/**
 * 文档表 Mapper（审核相关操作）
 * 注：文档 CRUD 可能由外部服务提供，本 Mapper 仅用于审核流程所需的基础操作
 */
public interface AiDocumentsMapper extends BaseMapper<AiDocuments> {

    /**
     * 根据 ID 查询文档（含知识库 dept_id，用于通知部门经理）
     * @return Map 含 id, status, create_by, knowledge_id, dept_id 等
     */
    Map<String, Object> selectDocById(@Param("id") Long id);

    /**
     * 更新文档状态
     * @return 影响行数
     */
    int updateStatusById(@Param("id") Long id, @Param("status") String status);

    /**
     * 更新文档状态及更新人（用于重新提交时记录最后一次提交人，撤回权限据此判断）
     * @return 影响行数
     */
    int updateStatusAndUpdateBy(@Param("id") Long id, @Param("status") String status, @Param("updateBy") String updateBy);

    /**
     * 仅更新预览相关列，避免与主流程 updateById 互相覆盖。
     */
    int updatePreviewFields(@Param("id") Long id, @Param("previewStatus") String previewStatus,
            @Param("htmlPath") String htmlPath, @Param("previewError") String previewError);
}
