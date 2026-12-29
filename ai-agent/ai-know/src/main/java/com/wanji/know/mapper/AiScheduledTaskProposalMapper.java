package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiScheduledTaskProposal;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

/**
 * 工作模式定时任务草案 Mapper。
 */
@Repository
public interface AiScheduledTaskProposalMapper extends BaseMapper<AiScheduledTaskProposal> {

    /** 确认/取消时锁定草案行。 */
    AiScheduledTaskProposal selectByIdForUpdate(@Param("id") Long id);

    /** 统计用户未过期的 pending 草案数（硬上限校验）。 */
    int countPendingByUser(@Param("userId") Long userId, @Param("now") Date now);

    /** 条件更新：把指定会话中已过期的 pending 草案置为 expired。 */
    int expirePendingBySession(@Param("userId") Long userId,
                               @Param("sessionId") Long sessionId,
                               @Param("now") Date now);

    /** 按 id 倒序游标分页查询当前用户在某会话的草案。 */
    List<AiScheduledTaskProposal> selectPageBySession(@Param("userId") Long userId,
                                                      @Param("sessionId") Long sessionId,
                                                      @Param("beforeId") Long beforeId,
                                                      @Param("limit") int limit);

    /** 条件更新：pending → confirmed 并绑定任务 ID。 */
    int confirm(@Param("id") Long id, @Param("userId") Long userId,
                @Param("taskId") Long taskId, @Param("now") Date now);

    /** 条件更新：pending → cancelled。 */
    int cancel(@Param("id") Long id, @Param("userId") Long userId, @Param("now") Date now);

    /** 条件更新：单条 pending 且已过期 → expired。 */
    int expireById(@Param("id") Long id, @Param("userId") Long userId, @Param("now") Date now);

    /** 清理批次：把到期的 pending 草案置为 expired。 */
    int expirePendingByCondition(@Param("now") Date now, @Param("limit") int limit);

    /** 清理批次：定位到期的 cancelled/expired 草案 ID。 */
    List<Long> selectTerminalCleanupIds(@Param("cutoff") Date cutoff, @Param("limit") int limit);

    /** 按 ID 删除终态草案。 */
    int deleteByIds(@Param("ids") List<Long> ids);
}
