package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiScheduledTask;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

/**
 * 聊天定时任务 Mapper。
 */
@Repository
public interface AiScheduledTaskMapper extends BaseMapper<AiScheduledTask> {

    /** 领取时锁定任务行。 */
    AiScheduledTask selectByIdForUpdate(@Param("id") Long id);

    /** 查询到期任务 ID：启用、next_run<=now、无运行中记录。 */
    List<Long> selectDueTaskIds(@Param("now") Date now, @Param("limit") int limit);

    /** 统计用户未删除任务数（容量 50）。 */
    int countByUserNonDeleted(@Param("userId") Long userId);

    /** 统计用户启用任务数（容量 3）。 */
    int countEnabledByUser(@Param("userId") Long userId);

    /** 统计用户启用的工作模式任务数（容量 2）。 */
    int countWorkEnabledByUser(@Param("userId") Long userId);

    /** 锁定 sys_user 行，用于容量校验串行化。 */
    Long lockUserRow(@Param("userId") Long userId);
}
