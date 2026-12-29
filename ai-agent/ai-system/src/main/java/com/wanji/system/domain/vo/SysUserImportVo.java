package com.wanji.system.domain.vo;

import com.wanji.common.annotation.Excel;
import com.wanji.common.annotation.Excel.ColumnType;
import lombok.Data;

/**
 * 用户批量导入 Excel 行（模板预填部门/岗位/角色，用户仅需填写账号与个人信息列）。
 */
@Data
public class SysUserImportVo {

    @Excel(name = "登录名称", sort = 1, prompt = "必填，2-20 位登录账号")
    private String userName;

    @Excel(name = "用户昵称", sort = 2, prompt = "必填")
    private String nickName;

    @Excel(name = "用户性别", sort = 3, comboReadDict = true, dictType = "sys_user_sex",
            readConverterExp = "0=男,1=女,2=未知", prompt = "下拉选择")
    private String sex;

    @Excel(name = "手机号码", sort = 4, cellType = ColumnType.TEXT, prompt = "选填")
    private String phonenumber;

    @Excel(name = "用户邮箱", sort = 5, prompt = "选填")
    private String email;

    @Excel(name = "部门", sort = 6, prompt = "请勿修改，由下载模板时选择")
    private String deptName;

    @Excel(name = "部门编号", sort = 7, cellType = ColumnType.NUMERIC, prompt = "请勿修改")
    private Long deptId;

    @Excel(name = "岗位", sort = 8, prompt = "请勿修改")
    private String postNames;

    @Excel(name = "岗位编号", sort = 9, prompt = "请勿修改，多个用英文逗号分隔")
    private String postIds;

    @Excel(name = "角色", sort = 10, prompt = "请勿修改")
    private String roleNames;

    @Excel(name = "角色编号", sort = 11, prompt = "请勿修改，多个用英文逗号分隔")
    private String roleIds;
}
