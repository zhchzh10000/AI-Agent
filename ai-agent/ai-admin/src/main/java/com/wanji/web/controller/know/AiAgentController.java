package com.wanji.web.controller.know;

import com.wanji.common.annotation.Log;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.core.page.TableDataInfo;
import com.wanji.common.enums.BusinessType;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.dto.request.AiAgentUpdateRequest;
import com.wanji.know.service.IAiAgentService;
import com.wanji.know.service.IAiModelService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 智能体管理Controller
 * 
 * @author wanji
 * @date 2026-01-07
 */
@Tag(name = "智能体管理")
@RestController
@RequestMapping("/know/agent")
public class AiAgentController extends BaseController
{
    @Autowired
    private IAiAgentService aiAgentService;

    @Autowired
    private IAiModelService aiModelService;

    /**
     * 当前已启用的对话模型摘要（智能体卡片回显，无密钥）。
     * 路径使用两级前缀，避免与 {@code GET /{id}} 冲突。
     */
    @Operation(summary = "已启用对话模型列表（展示）")
    @PreAuthorize("@ss.hasPermi('know:agent:list')")
    @GetMapping("/chat/enabled")
    public AjaxResult enabledChatModels() {
        return success(aiModelService.listEnabledChatSummaries());
    }

    /**
     * 查询智能体管理列表
     */
    @Operation(summary = "查询智能体管理列表")
    @PreAuthorize("@ss.hasPermi('know:agent:list')")
    @GetMapping("/list")
    public TableDataInfo list(AiAgent aiAgent)
    {
        startPage();
/*        if(!isAdmin()){
            aiAgent.setCreateBy(getUsername());
        }*/
        List<AiAgent> list = aiAgentService.selectAiAgentList(aiAgent);
        return getDataTable(list);
    }


    /**
     * 获取智能体管理详细信息
     */
    @Operation(summary = "获取智能体管理详细信息")
    @PreAuthorize("@ss.hasPermi('know:agent:query')")
    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable("id") Long id)
    {
        return success(aiAgentService.selectAiAgentById(id));
    }

    /**
     * 新增智能体管理
     */
    @Operation(summary = "新增智能体管理")
    @PreAuthorize("@ss.hasPermi('know:agent:add')")
    @Log(title = "智能体管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody AiAgent aiAgent) {
        // 通用新增只能创建普通智能体；免登录操作型只能由管理员通过专用令牌接口设置
        aiAgent.setAgentType(com.wanji.know.constant.AgentType.NORMAL);
        aiAgent.setCreateBy(getUsername());
        int rows = aiAgentService.insertAiAgent(aiAgent);
        // 返回新增 id，供「创建为免登录操作型」流程继续发布并生成链接
        return rows > 0 ? AjaxResult.success(aiAgent.getId()) : AjaxResult.error();
    }
    /**
     * 修改智能体管理
     */
    @Operation(summary = "修改智能体管理")
    @PreAuthorize("@ss.hasPermi('know:agent:edit')")
    @Log(title = "智能体管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody AiAgentUpdateRequest request)
    {
        AiAgent existing = aiAgentService.selectAiAgentById(request.getId());
        if (existing == null) {
            return error("智能体不存在");
        }
        AiAgent aiAgent = new AiAgent();
        aiAgent.setId(request.getId());
        aiAgent.setName(request.getName());
        aiAgent.setKnowIds(request.getKnowIds());
        aiAgent.setUniqueKey(request.getUniqueKey());
        aiAgent.setUrl(request.getUrl());
        aiAgent.setStatus(request.getStatus());
        aiAgent.setStage(request.getStage());
        aiAgent.setDescription(request.getDescription());
        aiAgent.setLogo(request.getLogo());
        aiAgent.setDeptId(request.getDeptId());
        aiAgent.setKbVisible(request.getKbVisible());
        aiAgent.setKbDefaultEnabled(request.getKbDefaultEnabled());
        aiAgent.setTaskModeEnabled(request.getTaskModeEnabled());
        aiAgent.setPublishButtonText(request.getPublishButtonText());
        aiAgent.setPublishButtonUrl(request.getPublishButtonUrl());
        aiAgent.setPublishButtonVisible(request.getPublishButtonVisible());
        aiAgent.setUpdateBy(getUsername());
        return toAjax(aiAgentService.updateAiAgent(aiAgent));
    }

    /**
     * 删除智能体管理
     */
    @Operation(summary = "删除智能体管理")
    @PreAuthorize("@ss.hasPermi('know:agent:remove')")
    @Log(title = "智能体管理", businessType = BusinessType.DELETE)
	@DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        return toAjax(aiAgentService.deleteAiAgentByIds(ids));
    }

}
