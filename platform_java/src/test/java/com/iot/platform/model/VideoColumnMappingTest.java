package com.iot.platform.model;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableFieldInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Video 实体列映射与建表脚本的一致性校验。
 *
 * <p>{@code iot_video} 的列名沿用了视频厂商侧的紧凑写法（deviceserial /
 * iscameratask / ishide），与 MyBatis-Plus 的驼峰转下划线默认规则不一致，
 * 必须靠 {@code @TableField} 显式声明。一旦漏写，只有真正连库执行时才会暴露
 * （Unknown column），因此用本测试把实体列与建表脚本锁在一起。</p>
 */
class VideoColumnMappingTest {

    /** 建表语句中捕获列名的正则：行首反引号包裹的标识符。 */
    private static final Pattern COLUMN_PATTERN = Pattern.compile("^\\s*`([a-z0-9_]+)`\\s", Pattern.MULTILINE);

    @Test
    void entityColumnsMatchCreateTableDdl() throws IOException {
        Set<String> ddlColumns = readDdlColumns();
        assertFalse(ddlColumns.isEmpty(), "未能从建表脚本解析出 iot_video 列定义");

        TableInfo tableInfo = TableInfoHelper.initTableInfo(
                buildAssistant(), Video.class);

        Set<String> entityColumns = new LinkedHashSet<String>();
        entityColumns.add(tableInfo.getKeyColumn());
        for (TableFieldInfo field : tableInfo.getFieldList()) {
            entityColumns.add(field.getColumn());
        }

        assertEquals(ddlColumns, entityColumns,
                "Video 实体列映射与建表脚本不一致：实体=" + entityColumns + "，建表=" + ddlColumns);
    }

    @Test
    void compactColumnNamesAreMappedExplicitly() {
        TableInfo tableInfo = TableInfoHelper.initTableInfo(buildAssistant(), Video.class);
        Set<String> columns = new LinkedHashSet<String>();
        for (TableFieldInfo field : tableInfo.getFieldList()) {
            columns.add(field.getColumn());
        }
        // 这几个列名没有下划线，必须显式 @TableField，否则会被推成 device_serial / is_camera_task / is_hide
        assertTrue(columns.contains("deviceserial"), "deviceserial 列映射缺失");
        assertTrue(columns.contains("iscameratask"), "iscameratask 列映射缺失");
        assertTrue(columns.contains("ishide"), "ishide 列映射缺失");
        assertFalse(columns.contains("device_serial"), "deviceserial 不应被映射成 device_serial");
        assertFalse(columns.contains("is_camera_task"), "iscameratask 不应被映射成 is_camera_task");
        assertFalse(columns.contains("is_hide"), "ishide 不应被映射成 is_hide");
    }

    private MapperBuilderAssistant buildAssistant() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "test");
        assistant.setCurrentNamespace("com.iot.platform.mapper.VideoMapper");
        return assistant;
    }

    /** 从 sql 目录中的建表脚本解析 iot_video 的列定义。 */
    private Set<String> readDdlColumns() throws IOException {
        Path sqlDir = Paths.get("..", "sql").normalize();
        assertTrue(Files.isDirectory(sqlDir), "找不到 sql 目录：" + sqlDir.toAbsolutePath());

        List<Path> candidates;
        try (Stream<Path> stream = Files.walk(sqlDir)) {
            candidates = stream.filter(p -> p.toString().endsWith(".sql")).collect(Collectors.toList());
        }

        Set<String> result = null;
        for (Path file : candidates) {
            String content = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            Matcher matcher = Pattern.compile(
                    "CREATE\\s+TABLE\\s+(IF\\s+NOT\\s+EXISTS\\s+)?`iot_video`\\s*\\((.*?)\\n\\)\\s*ENGINE",
                    Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(content);
            if (!matcher.find()) {
                continue;
            }
            Set<String> columns = new LinkedHashSet<String>();
            Matcher columnMatcher = COLUMN_PATTERN.matcher(matcher.group(2));
            while (columnMatcher.find()) {
                columns.add(columnMatcher.group(1));
            }
            if (result == null) {
                result = columns;
            } else {
                assertEquals(result, columns, "不同建表脚本中的 iot_video 列定义不一致：" + file);
            }
        }
        assertTrue(result != null, "sql 目录中未找到 iot_video 建表语句");
        return result;
    }
}
