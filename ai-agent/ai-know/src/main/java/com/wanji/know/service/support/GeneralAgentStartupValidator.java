package com.wanji.know.service.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.know.constant.AgentScopeMode;
import com.wanji.know.constant.AgentType;
import com.wanji.know.constant.GeneralAgentConstants;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiGeneralAgentConfig;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiGeneralAgentConfigMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 通用智能体启动校验。
 *
 * <p>项目没有 Flyway/Liquibase，迁移前置校验由本 Bean 执行：记录存在但类型/范围/部门不符合
 * 不变量时中止启动；记录或配置尚未初始化时只告警，允许按发布顺序稍后执行初始化脚本。</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class GeneralAgentStartupValidator implements ApplicationRunner {

    private final AiAgentMapper aiAgentMapper;

    private final AiGeneralAgentConfigMapper aiGeneralAgentConfigMapper;

    @Override
    public void run(ApplicationArguments args) {
        List<AiAgent> agents;
        try {
            agents = aiAgentMapper.selectList(new LambdaQueryWrapper<AiAgent>()
                    .eq(AiAgent::getUniqueKey, GeneralAgentConstants.GENERAL_UNIQUE_KEY));
        } catch (Exception e) {
            log.warn("[通用智能体] 启动校验跳过：无法读取 ai_agent，可能是表结构尚未初始化: {}", e.getMessage());
            return;
        }
        if (agents.size() > 1) {
            throw new IllegalStateException("general_kb 记录重复，请人工处理后再启动");
        }
        if (agents.isEmpty()) {
            log.info("[通用智能体] 尚未初始化 general_kb，跳过启动校验；请按发布顺序执行初始化脚本");
            return;
        }
        AiAgent agent = agents.get(0);
        if (!AgentType.GENERAL.equals(agent.getAgentType())
                || !AgentScopeMode.DYNAMIC.equals(agent.getScopeMode())
                || agent.getDeptId() != null) {
            throw new IllegalStateException("general_kb 已存在但不是合法的 GENERAL+DYNAMIC+dept_id=null 记录，"
                    + "请人工处理后再启动");
        }
        try {
            List<AiGeneralAgentConfig> configs = aiGeneralAgentConfigMapper.selectList(
                    new LambdaQueryWrapper<AiGeneralAgentConfig>()
                            .eq(AiGeneralAgentConfig::getAgentId, agent.getId()));
            if (configs.size() > 1) {
                throw new IllegalStateException("通用智能体配置重复，请人工处理后再启动");
            }
            if (configs.isEmpty()) {
                log.warn("[通用智能体] general_kb 已存在但配置未初始化，请尽快执行初始化脚本");
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.warn("[通用智能体] 配置表尚未初始化，跳过配置校验: {}", e.getMessage());
        }
    }
}
