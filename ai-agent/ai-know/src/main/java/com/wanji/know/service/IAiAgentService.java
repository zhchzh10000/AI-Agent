package com.wanji.know.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.dto.request.SearchRequest;
import com.wanji.know.dto.response.KbDocumentResponse;

import java.util.List;

/**
 * 智能体管理Service接口
 *
 * @author wanji
 * @date 2026-01-07
 */
public interface IAiAgentService
        extends IService<AiAgent> {


    /**
     * 搜索知识库
     *
     * @return
     */
    List<KbDocumentResponse> search(SearchRequest searchRequest);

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
     * 智能伙伴首页可选 Agent：已发布 + 本部门及子部门（管理员全部）
     */
    List<AiAgent> listPartnerOpenAgents();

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
     * 批量删除智能体管理
     *
     * @param ids 需要删除的智能体管理主键集合
     * @return 结果
     */
    public int deleteAiAgentByIds(Long[] ids);

    /**
     * 删除智能体管理信息
     *
     * @param id 智能体管理主键
     * @return 结果
     */
    public int deleteAiAgentById(Long id);
}
