package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiAgent;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 智能体管理Mapper接口
 *
 * @author wanji
 * @date 2026-01-07
 */
@Repository
public interface AiAgentMapper extends BaseMapper<AiAgent> {
    /**
     * 查询智能体管理
     *
     * @param id 智能体管理主键
     * @return 智能体管理
     */
    public AiAgent selectAiAgentById(Long id);

    /**
     * 查询智能体管理列表
     *
     * @param aiAgent 智能体管理
     * @return 智能体管理集合
     */
    public List<AiAgent> selectAiAgentList(AiAgent aiAgent);

    /**
     * 新增智能体管理
     *
     * @param aiAgent 智能体管理
     * @return 结果
     */
    public int insertAiAgent(AiAgent aiAgent);

    /**
     * 修改智能体管理
     *
     * @param aiAgent 智能体管理
     * @return 结果
     */
    public int updateAiAgent(AiAgent aiAgent);

    /**
     * 删除智能体管理
     *
     * @param id 智能体管理主键
     * @return 结果
     */
    public int deleteAiAgentById(Long id);

    /**
     * 批量删除智能体管理
     *
     * @param ids 需要删除的数据主键集合
     * @return 结果
     */
    public int deleteAiAgentByIds(Long[] ids);
}
