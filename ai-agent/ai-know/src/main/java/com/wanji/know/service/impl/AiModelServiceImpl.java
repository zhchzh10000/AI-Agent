package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wanji.common.exception.base.BaseException;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.domain.AiModel;
import com.wanji.know.dto.response.AiModelChatSummaryVo;
import com.wanji.know.mapper.AiModelMapper;
import com.wanji.know.model.ModelManager;
import com.wanji.know.service.IAiModelService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * AI 模型管理 Service 实现
 *
 * @author wanji
 * @date 2026-02-11
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AiModelServiceImpl extends ServiceImpl<AiModelMapper, AiModel> implements IAiModelService {

    private final ModelManager modelManager;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean save(AiModel entity) {
        entity.setCreateBy(SecurityUtils.getUsername());
        boolean ok = super.save(entity);
        if (ok && "1".equals(entity.getStatus())) {
            try {
                modelManager.reloadModel(entity.getModelType());
            } catch (Exception e) {
                log.error("模型工厂同步失败", e);
            }
        }
        return ok;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateById(AiModel entity) {
        entity.setUpdateBy(SecurityUtils.getUsername());
        boolean ok = super.updateById(entity);
        // 任意状态变更都需同步到工厂：开启时加载新模型，关闭时清空/加载同类型其他启用模型
        if (ok && StrUtil.isNotBlank(entity.getModelType())) {
            try {
                modelManager.reloadModel(entity.getModelType());
            } catch (Exception e) {
                log.error("模型工厂同步失败", e);
            }
        }
        return ok;
    }

    @Override
    public IPage<AiModel> selectModelList(IPage<AiModel> page, AiModel aiModel) {
        LambdaQueryWrapper<AiModel> qw = new LambdaQueryWrapper<>();
        qw.like(StrUtil.isNotBlank(aiModel.getModelName()), AiModel::getModelName, aiModel.getModelName())
                .eq(StrUtil.isNotBlank(aiModel.getModelType()), AiModel::getModelType, aiModel.getModelType())
                .eq(StrUtil.isNotBlank(aiModel.getStatus()), AiModel::getStatus, aiModel.getStatus())
                .eq(AiModel::getDelFlag, "0")
                .orderByDesc(AiModel::getCreateTime);
        return baseMapper.selectPage(page, qw);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changeStatus(Long id, String status) {
        AiModel model = getById(id);
        if (model == null) {
            throw new BaseException("模型不存在");
        }

        // 更新当前模型状态
        model.setStatus(status);
        model.setUpdateBy(SecurityUtils.getUsername());
        updateById(model);

        // 模型工厂同步已在 updateById(model) 内执行，避免重复 reload 导致双日志
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean removeById(java.io.Serializable id) {
        AiModel model = getById(id);
        if (model != null && "1".equals(model.getStatus())) {
            throw new BaseException("请先关闭该模型后再删除");
        }
        return super.removeById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean removeByIds(java.util.Collection<?> list) {
        for (Object id : list) {
            AiModel m = getById((Long) id);
            if (m != null && "1".equals(m.getStatus())) {
                throw new BaseException("模型【" + m.getModelName() + "】正在使用，请先关闭后再删除");
            }
        }
        return super.removeByIds(list);
    }

    @Override
    public List<AiModelChatSummaryVo> listEnabledChatSummaries() {
        return baseMapper.selectEnabledListByModelType("chat").stream().map(m -> {
            AiModelChatSummaryVo vo = new AiModelChatSummaryVo();
            vo.setId(m.getId());
            vo.setProviderName(m.getProviderName());
            vo.setModelName(m.getModelName());
            vo.setModelType(m.getModelType());
            vo.setMultimodal(Boolean.TRUE.equals(m.getMultimodal()));
            return vo;
        }).collect(Collectors.toList());
    }
}
