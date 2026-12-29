package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiWorkbenchSkill;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface AiWorkbenchSkillMapper extends BaseMapper<AiWorkbenchSkill> {

    @Delete("DELETE FROM ai_workbench_skill WHERE id = #{id}")
    int hardDeleteById(@Param("id") Long id);

    @Delete("DELETE FROM ai_workbench_skill WHERE name = #{name} AND del_flag = '1'")
    int purgeDeletedByName(@Param("name") String name);

    @Delete("""
        DELETE FROM ai_workbench_skill
        WHERE scope_key = #{scopeKey}
          AND name = #{name}
          AND del_flag = '1'
        """)
    int purgeDeletedByScopeName(@Param("scopeKey") String scopeKey, @Param("name") String name);

    @Select("""
        SELECT COUNT(*)
        FROM ai_workbench_skill
        WHERE owner_user_key = #{userKey}
          AND visibility = 'PRIVATE'
          AND del_flag = '0'
        """)
    long countPrivateByOwner(@Param("userKey") String userKey);

    @Select("""
        SELECT COALESCE(SUM(OCTET_LENGTH(f.file_content)), 0)
             + COALESCE(SUM(OCTET_LENGTH(f.file_data)), 0)
        FROM ai_workbench_skill s
        JOIN ai_workbench_skill_file f ON f.skill_id = s.id
        WHERE s.owner_user_key = #{userKey}
          AND s.visibility = 'PRIVATE'
          AND s.del_flag = '0'
        """)
    long sumPrivateBytesByOwner(@Param("userKey") String userKey);
}
