package com.xinyirun.scm.core.system.mapper.sys.table;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 模板 Mapper 的方法签名与语句形态检查。
 *
 * <p>SQL 文本本身由 MapperSqlSnapshotTest 对照，这里守返回类型、@Param 数量与关键条件。
 */
class SColumnTemplateMapperSqlTest {

    @Test
    void listQueryKeepsVisibilityRule() throws NoSuchMethodException {
        Method m = SColumnTemplateMapper.class.getMethod("selectByPageCode", String.class, Long.class);
        String sql = m.getAnnotation(Select.class).value()[0];

        assertTrue(sql.contains("is_system = 1"), "系统模板对所有人生效");
        assertTrue(sql.contains("staff_id = #{staffId}"), "我的模板只给本人");
        assertTrue(sql.contains("ORDER BY is_system DESC, u_time DESC"), "系统模板在前，同类按更新时间倒序");
        assertEquals(2, m.getParameterCount());
        assertTrue(Arrays.stream(m.getParameterAnnotations())
                .allMatch(a -> a.length == 1 && a[0].annotationType() == Param.class));
    }

    @Test
    void byIdQuerySelectsCreateAuditColumns() throws NoSuchMethodException {
        Method m = SColumnTemplateMapper.class.getMethod("selectVoById", Long.class);
        String sql = m.getAnnotation(Select.class).value()[0];

        assertTrue(sql.contains("c_id"), "覆盖时要沿用创建人，必须查出来");
        assertTrue(sql.contains("WHERE id = #{id}"));
    }

    @Test
    void countByNameExcludesSelf() throws NoSuchMethodException {
        Method m = SColumnTemplateMapper.class.getMethod("countByName",
                String.class, Long.class, Integer.class, String.class, Long.class);
        String sql = m.getAnnotation(Select.class).value()[0];

        assertTrue(sql.contains("SELECT COUNT(*)"));
        assertTrue(sql.contains("id != #{excludeId}"), "覆盖时不能把自己算成重名");
        assertEquals(5, m.getParameterCount());
        assertTrue(Arrays.stream(m.getParameterAnnotations())
                .allMatch(a -> a.length == 1 && a[0].annotationType() == Param.class));
    }
}
