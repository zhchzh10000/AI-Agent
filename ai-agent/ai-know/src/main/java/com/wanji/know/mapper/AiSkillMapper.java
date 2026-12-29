package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiSkill;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface AiSkillMapper extends BaseMapper<AiSkill> {

    /**
     * 按 name 查询（含逻辑删除行），用于与 uk_ai_skill_name 对齐的占用判断。
     */
    @Select("SELECT * FROM ai_skill WHERE name = #{name} LIMIT 1")
    AiSkill selectByNameIncludeDeleted(@Param("name") String name);

    /**
     * 恢复逻辑删除的草稿行（绕过 TableLogic 对 del_flag 的更新限制）。
     */
    @Update("UPDATE ai_skill SET del_flag = '0', display_name = #{displayName}, description = #{description}, "
            + "tags = #{tags}, is_public = #{isPublic}, status = 'pending', icon_url = NULL, "
            + "usage_count = 0, product_count = 0, update_by = #{updateBy}, update_time = #{updateTime} "
            + "WHERE id = #{id}")
    int recoverAsWorkspaceDraft(AiSkill row);
}
