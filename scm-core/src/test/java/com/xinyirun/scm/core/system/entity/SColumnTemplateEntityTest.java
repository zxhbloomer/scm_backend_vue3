package com.xinyirun.scm.core.system.entity;

import com.xinyirun.scm.bean.entity.sys.table.SColumnTemplateEntity;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 模板实体与表列的对应关系检查。
 *
 * <p>实体只允许有表里真实存在的 14 列，字段名与列名逐字相同，避免后续为显示另加字段。
 */
class SColumnTemplateEntityTest {

    @Test
    void entityHasExactlyTableColumns() {
        List<String> fields = Arrays.stream(SColumnTemplateEntity.class.getDeclaredFields())
                .filter(f -> !f.isSynthetic() && !java.lang.reflect.Modifier.isStatic(f.getModifiers()))
                .map(Field::getName)
                .sorted()
                .collect(Collectors.toList());

        assertEquals(
                Arrays.asList("c_id", "c_time", "column_count", "dbversion", "id",
                        "is_system", "page_code", "payload", "remark", "sample_json",
                        "staff_id", "tpl_name", "u_id", "u_time"),
                fields);
    }
}
