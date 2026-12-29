package com.wanji.common.utils.sql;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.common.constant.Constants;
import com.wanji.common.core.domain.BaseEntity;
import com.wanji.common.exception.UtilException;
import com.wanji.common.utils.StringUtils;

import static com.wanji.common.constant.Constants.DATA_SCOPE;

/**
 * sql操作工具类
 *
 * @author wanji
 */
public class SqlUtil {
    /**
     * 定义常用的 sql关键字
     */
    public static String SQL_REGEX = "\u000B|and |extractvalue|updatexml|sleep|information_schema|exec |insert |select |delete |update |drop |count |chr |mid |master |truncate |char |declare |or |union |like |+|/*|user()";

    /**
     * 仅支持字母、数字、下划线、空格、逗号、小数点（支持多个字段排序）
     */
    public static String SQL_PATTERN = "[a-zA-Z0-9_\\ \\,\\.]+";

    /**
     * 限制orderBy最大长度
     */
    private static final int ORDER_BY_MAX_LENGTH = 500;

    /**
     * 检查字符，防止注入绕过
     */
    public static String escapeOrderBySql(String value) {
        if (StringUtils.isNotEmpty(value) && !isValidOrderBySql(value)) {
            throw new UtilException("参数不符合规范，不能进行查询");
        }
        if (StringUtils.length(value) > ORDER_BY_MAX_LENGTH) {
            throw new UtilException("参数已超过最大限制，不能进行查询");
        }
        return value;
    }

    /**
     * 验证 order by 语法是否符合规范
     */
    public static boolean isValidOrderBySql(String value) {
        return value.matches(SQL_PATTERN);
    }

    /**
     * SQL关键字检查
     */
    public static void filterKeyword(String value) {
        if (StringUtils.isEmpty(value)) {
            return;
        }
        String[] sqlKeywords = StringUtils.split(SQL_REGEX, "\\|");
        for (String sqlKeyword : sqlKeywords) {
            if (StringUtils.indexOfIgnoreCase(value, sqlKeyword) > -1) {
                throw new UtilException("参数存在SQL注入风险");
            }
        }
    }


    /**
     * mybatis-plus 权限兼容若依封装
     *
     * @param queryWrapper 查询条件
     * @param baseEntity   基础实体
     */
    public static <T> void dataScope(BaseEntity baseEntity, LambdaQueryWrapper<T> queryWrapper) {
        // 权限过滤
        if (CollUtil.isNotEmpty(baseEntity.getParams())) {
            String sql = SqlUtil.sanitizeDataScopeSql(String.valueOf(baseEntity.getParams().get(DATA_SCOPE)));
            if (StrUtil.isNotBlank(sql)) {
                queryWrapper.apply(sql);
            }
        }
    }

    /**
     * 安全处理从 DATA_SCOPE 获取的 SQL 片段
     *
     * @param dataScopeValue params.get(DATA_SCOPE) 的原始值
     * @return 可安全用于 queryWrapper.apply() 的 SQL 片段，若无效则返回 null
     */
    /**
     * 安全处理从 DATA_SCOPE 获取的 SQL 片段
     *
     * @param dataScopeValue params.get(DATA_SCOPE) 的原始值
     * @return 可安全用于 queryWrapper.apply() 的 SQL 片段，若无效则返回 null
     */
    private static String sanitizeDataScopeSql(Object dataScopeValue) {
        if (dataScopeValue == null) {
            return null;
        }
        String sql = String.valueOf(dataScopeValue);

        // 过滤掉 "null" 字符串或空白
        if ("null".equalsIgnoreCase(sql) || StrUtil.isBlank(sql)) {
            return null;
        }

        // 必须以 "AND (" 开头，且至少包含 " AND ()"（7个字符）
        if (!sql.startsWith(Constants.DATA_SCOPE_PREFIX) || sql.length() < 8) {
            return null;
        }

        // 必须以 ")" 结尾
        if (!sql.endsWith(Constants.DATA_SCOPE_SUFFIX)) {
            return null;
        }

        // 提取括号内的内容
        String inner = sql.substring(6, sql.length() - 1).trim();
        if (StrUtil.isBlank(inner)) {
            return null;
        }

        // 额外防御：防止注入或异常内容（可选）
        // 比如禁止包含 "--", "/*", ";" 等（根据安全策略）

        return inner;
    }
}
