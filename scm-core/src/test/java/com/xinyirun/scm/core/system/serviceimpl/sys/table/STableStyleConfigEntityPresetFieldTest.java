package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.baomidou.mybatisplus.annotation.TableField;
import com.xinyirun.scm.bean.entity.sys.table.STableStyleConfigEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStyleConfigVo;
import com.xinyirun.scm.core.system.mapper.sys.table.STableStyleConfigMapper;
import org.apache.ibatis.annotations.Select;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 实体与表的列一一对应，查询只读 Vo。
 * 这两条是本次加列最容易踩坏的地方：实体多一个字段就要有对应的表列，
 * 查询少一列，预设读出来永远是 null。
 */
class STableStyleConfigEntityPresetFieldTest {

    @Test
    void 实体新增预设字段且带表列名() throws Exception {
        Field field = STableStyleConfigEntity.class.getDeclaredField("preset_json");
        assertEquals(String.class, field.getType());

        TableField tableField = field.getAnnotation(TableField.class);
        assertNotNull(tableField, "preset_json 必须标注 @TableField");
        assertEquals("preset_json", tableField.value());

        // 实体现在有 id 加九个 @TableField，任何多出来的字段都必须有对应表列
        long mapped = Arrays.stream(STableStyleConfigEntity.class.getDeclaredFields())
                .filter(f -> f.getAnnotation(TableField.class) != null)
                .count();
        assertEquals(9L, mapped, "实体字段与 s_table_style_config 的十列一一对应");
    }

    @Test
    void 出参对象也带预设字段() throws Exception {
        Field field = STableStyleConfigVo.class.getDeclaredField("preset_json");
        assertEquals(String.class, field.getType());
        // 出参只读，加校验注解会让 /style/save 在没有这一列时被拦下来
        assertNull(field.getAnnotation(jakarta.validation.constraints.NotBlank.class));
    }

    @Test
    void 按页面与登录人查询时带出预设列() throws Exception {
        Method method = STableStyleConfigMapper.class
                .getMethod("selectByPageCodeAndStaff", String.class, Long.class);
        String sql = method.getAnnotation(Select.class).value()[0];

        assertTrue(sql.contains("t1.preset_json"), "查询要带出 preset_json");
        assertTrue(sql.contains("#{pageCode,jdbcType=VARCHAR}"));
        assertTrue(sql.contains("#{staffId,jdbcType=BIGINT}"));
        assertTrue(sql.contains("\n"), "多行 SQL 用文本块，保持换行");
        assertFalse(sql.contains("+"), "SQL 不允许字符串拼接");
    }
}
