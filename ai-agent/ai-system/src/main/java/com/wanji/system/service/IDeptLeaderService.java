package com.wanji.system.service;

import com.wanji.common.core.domain.entity.SysUser;

import java.util.List;

/**
 * 部门经理查询服务
 * 用于文档审核流程：按 dept_id + post_code='leader' 查询部门经理
 */
public interface IDeptLeaderService {

    /**
     * 查询部门下岗位为部门经理的用户（post_code='leader'）
     * 结果可短缓存（如 1 分钟）以减轻数据库压力
     *
     * @param deptId 部门ID
     * @return 部门经理用户列表，若无则返回空列表
     */
    List<SysUser> getDeptLeaders(Long deptId);
}
