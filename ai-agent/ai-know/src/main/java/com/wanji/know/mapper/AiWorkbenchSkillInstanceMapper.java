package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiWorkbenchSkillInstance;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface AiWorkbenchSkillInstanceMapper extends BaseMapper<AiWorkbenchSkillInstance> {

    @Delete("DELETE FROM ai_workbench_skill_instance WHERE skill_id = #{skillId}")
    int hardDeleteBySkillId(@Param("skillId") Long skillId);

    @Delete("DELETE FROM ai_workbench_skill_instance WHERE id = #{id}")
    int hardDeleteById(@Param("id") Long id);

    /**
     * 统计用户已启用且可见的技能实例数（公开 ∪ 本人私有）。
     */
    @Select("""
        SELECT COUNT(*)
        FROM ai_workbench_skill_instance i
        JOIN ai_workbench_skill s ON s.id = i.skill_id AND s.del_flag = '0'
        WHERE i.user_key = #{userKey}
          AND i.enabled = 1
          AND i.status = 'active'
          AND i.del_flag = '0'
          AND s.status = 'active'
          AND (s.visibility = 'PUBLIC' OR s.owner_user_key = #{userKey})
        """)
    Long countVisibleEnabled(@Param("userKey") String userKey);
}
