package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wanji.common.exception.base.BaseException;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.constant.FeishuAccessMode;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiExternalChannel;
import com.wanji.know.dto.feishu.FeishuAppConfig;
import com.wanji.know.integration.feishu.FeishuChannelRuntime;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiExternalChannelMapper;
import com.wanji.know.service.IAiExternalChannelService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiExternalChannelServiceImpl extends ServiceImpl<AiExternalChannelMapper, AiExternalChannel>
        implements IAiExternalChannelService {

    private static final String TYPE_FEISHU = "feishu";

    private final AiAgentMapper agentMapper;
    private final FeishuChannelRuntime feishuChannelRuntime;

    @Override
    public IPage<AiExternalChannel> selectChannelPage(IPage<AiExternalChannel> page, AiExternalChannel query) {
        LambdaQueryWrapper<AiExternalChannel> qw = new LambdaQueryWrapper<>();
        qw.like(StrUtil.isNotBlank(query.getChannelName()), AiExternalChannel::getChannelName, query.getChannelName())
                .eq(StrUtil.isNotBlank(query.getChannelType()), AiExternalChannel::getChannelType, query.getChannelType())
                .eq(StrUtil.isNotBlank(query.getStatus()), AiExternalChannel::getStatus, query.getStatus())
                .eq(query.getAgentId() != null, AiExternalChannel::getAgentId, query.getAgentId())
                .eq(AiExternalChannel::getDelFlag, "0")
                .orderByDesc(AiExternalChannel::getCreateTime);
        IPage<AiExternalChannel> res = baseMapper.selectPage(page, qw);
        for (AiExternalChannel row : res.getRecords()) {
            if (row.getAgentId() != null) {
                AiAgent a = agentMapper.selectById(row.getAgentId());
                if (a != null) {
                    row.setAgentName(a.getName());
                }
            }
        }
        return res;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean save(AiExternalChannel entity) {
        validateAndUniqueness(entity, null);
        entity.setCreateBy(SecurityUtils.getUsername());
        boolean ok = super.save(entity);
        if (ok) {
            syncFeishuRuntime(entity.getId());
        }
        return ok;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateById(AiExternalChannel entity) {
        AiExternalChannel old = getById(entity.getId());
        if (old != null) {
            FeishuAppConfig newCfg = FeishuChannelRuntime.parseFeishuConfig(entity.getConfig());
            FeishuAppConfig oldCfg = FeishuChannelRuntime.parseFeishuConfig(old.getConfig());
            if (newCfg != null && oldCfg != null && StrUtil.isBlank(newCfg.getAppSecret())) {
                newCfg.setAppSecret(oldCfg.getAppSecret());
                entity.setConfig(cn.hutool.json.JSONUtil.toJsonStr(newCfg));
            }
        }
        validateAndUniqueness(entity, entity.getId());
        entity.setUpdateBy(SecurityUtils.getUsername());
        boolean ok = super.updateById(entity);
        if (ok) {
            syncFeishuRuntime(entity.getId());
        }
        return ok;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean removeByIds(java.util.Collection<?> list) {
        for (Object id : list) {
            feishuChannelRuntime.stopChannel(Long.valueOf(id.toString()));
        }
        return super.removeByIds(list);
    }

    @Override
    public void changeStatus(Long id, String status) {
        AiExternalChannel ch = getById(id);
        if (ch == null) {
            throw new BaseException("渠道不存在");
        }
        ch.setStatus(status);
        ch.setUpdateBy(SecurityUtils.getUsername());
        updateById(ch);
        syncFeishuRuntime(id);
    }

    @Override
    public void syncFeishuRuntime(Long id) {
        AiExternalChannel ch = getById(id);
        if (ch == null || !TYPE_FEISHU.equals(ch.getChannelType())) {
            return;
        }
        if (!FeishuAccessMode.isImBot(ch.getAccessMode())) {
            feishuChannelRuntime.stopChannel(id);
            return;
        }
        if ("1".equals(ch.getStatus())) {
            feishuChannelRuntime.restartChannel(id);
        } else {
            feishuChannelRuntime.stopChannel(id);
        }
    }

    private void validateAndUniqueness(AiExternalChannel entity, Long excludeId) {
        if (entity.getAgentId() != null) {
            AiAgent agent = agentMapper.selectById(entity.getAgentId());
            if (agent == null) {
                throw new BaseException("绑定的智能体不存在");
            }
        }
        if (!TYPE_FEISHU.equals(entity.getChannelType())) {
            throw new BaseException("当前仅支持渠道类型 feishu");
        }
        entity.setAccessMode(FeishuAccessMode.normalize(entity.getAccessMode()));
        FeishuAppConfig cfg = FeishuChannelRuntime.parseFeishuConfig(entity.getConfig());
        if (cfg == null || StrUtil.isBlank(cfg.getAppId()) || StrUtil.isBlank(cfg.getAppSecret())) {
            throw new BaseException("飞书 config 需为 JSON，且包含 appId、appSecret");
        }
        LambdaQueryWrapper<AiExternalChannel> qw = new LambdaQueryWrapper<>();
        qw.eq(AiExternalChannel::getChannelType, TYPE_FEISHU)
                .eq(AiExternalChannel::getDelFlag, "0");
        List<AiExternalChannel> all = list(qw);
        for (AiExternalChannel other : all) {
            if (excludeId != null && excludeId.equals(other.getId())) {
                continue;
            }
            FeishuAppConfig ocfg = FeishuChannelRuntime.parseFeishuConfig(other.getConfig());
            String otherMode = FeishuAccessMode.normalize(other.getAccessMode());
            if (FeishuAccessMode.isImBot(entity.getAccessMode()) && FeishuAccessMode.isImBot(otherMode)) {
                if (ocfg != null && cfg.getAppId().equals(ocfg.getAppId())) {
                    throw new BaseException("已存在相同飞书 App ID 的聊天框渠道");
                }
            }
            if (FeishuAccessMode.isH5App(entity.getAccessMode()) && FeishuAccessMode.isH5App(otherMode)) {
                if (entity.getAgentId() != null && entity.getAgentId().equals(other.getAgentId())
                        && ocfg != null && cfg.getAppId().equals(ocfg.getAppId())) {
                    throw new BaseException("该智能体已存在相同 App ID 的应用跳转渠道");
                }
            }
        }
    }
}
