package com.iot.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.iot.admin.parameter.OrgParameter;
import com.iot.admin.parameter.OrgParameterView;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/** 机构参数数据访问：模板与机构表同字符集，直接 JOIN 不会触发排序规则冲突。 */
public interface OrgParameterMapper extends BaseMapper<OrgParameter> {

    @Select("""
            <script>
            SELECT o.id, o.org_id AS orgId, g.code AS orgCode, g.name AS orgName,
                   o.module, o.parameter_code AS code, p.name, p.type,
                   o.value, p.is_system AS isSystem
            FROM sys_parameter_org o
            JOIN sys_parameter p ON p.code = o.parameter_code
            JOIN sys_org g ON g.id = o.org_id
            WHERE 1 = 1
            <if test="orgScope != null and orgScope != ''">
              AND g.code LIKE CONCAT(#{orgScope}, '%')
            </if>
            <if test="module != null and module != ''">
              AND o.module = #{module}
            </if>
            <if test="name != null and name != ''">
              AND p.name LIKE CONCAT('%', #{name}, '%')
            </if>
            ORDER BY g.code, o.parameter_code
            LIMIT #{offset}, #{size}
            </script>
            """)
    List<OrgParameterView> selectOrgPage(@Param("orgScope") String orgScope,
                                         @Param("module") String module,
                                         @Param("name") String name,
                                         @Param("offset") long offset,
                                         @Param("size") int size);

    @Select("""
            <script>
            SELECT COUNT(*) FROM sys_parameter_org o
            JOIN sys_parameter p ON p.code = o.parameter_code
            JOIN sys_org g ON g.id = o.org_id
            WHERE 1 = 1
            <if test="orgScope != null and orgScope != ''">
              AND g.code LIKE CONCAT(#{orgScope}, '%')
            </if>
            <if test="module != null and module != ''">
              AND o.module = #{module}
            </if>
            <if test="name != null and name != ''">
              AND p.name LIKE CONCAT('%', #{name}, '%')
            </if>
            </script>
            """)
    long countOrgPage(@Param("orgScope") String orgScope,
                      @Param("module") String module,
                      @Param("name") String name);
}
