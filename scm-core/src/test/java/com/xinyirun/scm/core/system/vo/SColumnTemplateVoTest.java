package com.xinyirun.scm.core.system.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.xinyirun.scm.bean.system.vo.sys.table.SColumnTemplateVo;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 模板 VO 的字段清单与时间格式检查。
 */
class SColumnTemplateVoTest {

    @Test
    void voFieldsMatchTableColumns() {
        List<String> fields = Arrays.stream(SColumnTemplateVo.class.getDeclaredFields())
                .filter(f -> !f.isSynthetic() && !java.lang.reflect.Modifier.isStatic(f.getModifiers()))
                .map(Field::getName)
                .sorted()
                .collect(Collectors.toList());

        assertEquals(
                Arrays.asList("c_id", "c_time", "column_count", "id",
                        "is_system", "page_code", "payload", "remark", "sample_json",
                        "save_as_system", "staff_id", "tpl_name", "u_time"),
                fields);
    }

    @Test
    void createTimeSerializedAsGmt8() throws NoSuchFieldException {
        Field cTime = SColumnTemplateVo.class.getDeclaredField("c_time");
        assertEquals(LocalDateTime.class, cTime.getType());

        JsonFormat format = cTime.getAnnotation(JsonFormat.class);
        assertNotNull(format, "c_time 必须带 @JsonFormat，否则前端拿到数组形式的时间");
        assertEquals("yyyy-MM-dd HH:mm:ss", format.pattern());
        assertEquals("GMT+8", format.timezone());
    }

    @Test
    void updateTimeSerializedAsGmt8() throws NoSuchFieldException {
        Field uTime = SColumnTemplateVo.class.getDeclaredField("u_time");
        assertEquals(LocalDateTime.class, uTime.getType());

        JsonFormat format = uTime.getAnnotation(JsonFormat.class);
        assertNotNull(format, "u_time 必须带 @JsonFormat，否则前端拿到数组形式的时间");
        assertEquals("yyyy-MM-dd HH:mm:ss", format.pattern());
        assertEquals("GMT+8", format.timezone());
    }
}
