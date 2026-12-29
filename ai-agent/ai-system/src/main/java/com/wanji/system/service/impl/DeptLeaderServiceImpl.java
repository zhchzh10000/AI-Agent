package com.wanji.system.service.impl;

import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.common.utils.StringUtils;
import com.wanji.system.mapper.SysUserMapper;
import com.wanji.system.service.IDeptLeaderService;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

/**
 * 部门经理查询服务实现
 */
@Service
public class DeptLeaderServiceImpl implements IDeptLeaderService {

    private final SysUserMapper userMapper;

    public DeptLeaderServiceImpl(SysUserMapper userMapper) {
        this.userMapper = userMapper;
    }

    @Override
    public List<SysUser> getDeptLeaders(Long deptId) {
        if (deptId == null) {
            return Collections.emptyList();
        }
        List<SysUser> list = userMapper.selectDeptLeadersByDeptId(deptId);
        return list != null ? list : Collections.emptyList();
    }
}
