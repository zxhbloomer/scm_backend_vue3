package com.xinyirun.scm.core.system.mapper.sys.table;

import com.xinyirun.scm.bean.system.vo.sys.table.STableStyleConfigVo;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 外观配置查询语句的结构检查。
 *
 * <p>不连数据库，只读注解里的 SQL 文本。守四件事：按页面与登录人查、只取一条、
 * 用参数占位而不是拼串、Mapper 里不写任何写操作语句。
 */
class STableStyleConfigMapperSqlTest {

    private String sql() throws Exception {
        Method method = STableStyleConfigMapper.class.getMethod("selectByPageCodeAndStaff", String.class, Long.class);
        return method.getAnnotation(Select.class).value()[0];
    }

    @Test
    void 按页面与登录人查询且只取一条() throws Exception {
        String text = sql();
        assertTrue(text.contains("FROM s_table_style_config t1"));
        assertTrue(text.contains("#{pageCode,jdbcType=VARCHAR}"));
        assertTrue(text.contains("#{staffId,jdbcType=BIGINT}"));
        assertTrue(text.trim().endsWith("LIMIT 1"));
    }

    @Test
    void SQL用文本块写且带换行() throws Exception {
        String text = sql();
        assertTrue(text.contains("\n"));
        assertFalse(text.contains("select *"));
    }

    @Test
    void 返回值是Vo而不是实体() throws Exception {
        Method method = STableStyleConfigMapper.class.getMethod("selectByPageCodeAndStaff", String.class, Long.class);
        assertEquals(STableStyleConfigVo.class, method.getGenericReturnType());
    }

    @Test
    void Mapper里没有写操作SQL() {
        assertNull(STableStyleConfigMapper.class.getAnnotation(Insert.class));
        for (Method method : STableStyleConfigMapper.class.getDeclaredMethods()) {
            assertNull(method.getAnnotation(Insert.class));
            assertNull(method.getAnnotation(Update.class));
            assertNull(method.getAnnotation(Delete.class));
        }
    }
}
