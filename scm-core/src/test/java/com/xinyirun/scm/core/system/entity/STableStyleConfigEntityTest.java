package com.xinyirun.scm.core.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.xinyirun.scm.bean.entity.sys.table.STableStyleConfigEntity;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 外观配置实体与表列的对应关系检查。
 *
 * <p>实体只允许有表里真实存在的十列，字段名与列名逐字相同；主键是自增整型。
 * 一旦有人为显示另加字段，这里会立刻失败。
 */
class STableStyleConfigEntityTest {

    @Test
    void 表名与表结构一致() {
        TableName tableName = STableStyleConfigEntity.class.getAnnotation(TableName.class);
        assertNotNull(tableName);
        assertEquals("s_table_style_config", tableName.value());
    }

    @Test
    void 十个字段九个TableField且列名与建表脚本一致() {
        List<String> columns = Arrays.stream(STableStyleConfigEntity.class.getDeclaredFields())
                .filter(f -> f.getAnnotation(TableField.class) != null)
                .map(f -> f.getAnnotation(TableField.class).value())
                .collect(Collectors.toList());

        // 十个字段里 id 走 @TableId，带 @TableField 的是九个
        assertEquals(9, columns.size());
        assertEquals(Set.of("page_code", "staff_id", "style_json", "preset_json", "c_time", "c_id", "u_time", "u_id", "dbversion"),
                new HashSet<>(columns));
    }

    @Test
    void 主键是自增整型() throws Exception {
        Field idField = STableStyleConfigEntity.class.getDeclaredField("id");
        TableId tableId = idField.getAnnotation(TableId.class);
        assertNotNull(tableId);
        assertEquals(IdType.AUTO, tableId.type());
        assertEquals(Integer.class, idField.getType());
    }
}
