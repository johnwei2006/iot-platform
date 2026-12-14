package com.iot.platform.mapper;

import org.apache.ibatis.annotations.Select;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 权限点查询 SQL 的跨版本防回归。
 *
 * <p>生产库是 MySQL 5.6.51，没有 JSON 函数：一旦 SQL 里出现 JSON_CONTAINS/JSON_QUOTE，
 * 整条查询会报语法错误，{@link com.iot.platform.security.AdminPermChecker} 捕获后 fail-closed，
 * 于是所有 {@code @RequirePerm} 接口一律 403 —— 现象是「接口全部 403」而非「某个接口报错」，
 * 极难定位。这里把该约束固化成测试。</p>
 */
public class AdminPermMapperSqlTest {

    private static String permissionQuerySql() throws Exception {
        Method method = AdminPermMapper.class.getMethod("findPermsByRoles", List.class, List.class);
        Select select = method.getAnnotation(Select.class);
        return String.join(" ", select.value());
    }

    @Test
    public void permissionQueryMustNotUseJsonFunctions() throws Exception {
        String sql = permissionQuerySql();
        assertFalse(sql.contains("JSON_CONTAINS"),
                "生产库为 MySQL 5.6.51，无 JSON 函数，权限点查询不得使用 JSON_CONTAINS");
        assertFalse(sql.contains("JSON_QUOTE"),
                "生产库为 MySQL 5.6.51，无 JSON 函数，权限点查询不得使用 JSON_QUOTE");
    }

    @Test
    public void permissionQueryUsesVersionAgnosticArrayContainment() throws Exception {
        String sql = permissionQuerySql();
        assertTrue(sql.contains("FIND_IN_SET"),
                "权限点查询改用 FIND_IN_SET 做数组包含判断（各 MySQL 版本均可用）");
        assertTrue(sql.contains("REPLACE"),
                "需先剥掉 JSON 的方括号与双引号，FIND_IN_SET 才能正确匹配元素");
    }
}
