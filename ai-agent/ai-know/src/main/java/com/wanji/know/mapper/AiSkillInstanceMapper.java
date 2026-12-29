package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiSkillInstance;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface AiSkillInstanceMapper extends BaseMapper<AiSkillInstance> {

    @Select("SELECT i.* FROM ai_skill_instance i "
            + "INNER JOIN ai_skill s ON s.id = i.catalog_skill_id AND s.del_flag = '0' "
            + "WHERE i.user_key = #{userKey} AND s.name = #{skillName} "
            + "AND i.instance_type = 'owned' AND i.del_flag = '0' LIMIT 1")
    AiSkillInstance selectOwnedBySkillName(@Param("userKey") String userKey, @Param("skillName") String skillName);

    @Select("SELECT * FROM ai_skill_instance "
            + "WHERE user_key = #{userKey} AND catalog_skill_id = #{catalogSkillId} AND del_flag = '0' LIMIT 1")
    AiSkillInstance selectByUserAndCatalog(@Param("userKey") String userKey,
            @Param("catalogSkillId") Long catalogSkillId);
}
