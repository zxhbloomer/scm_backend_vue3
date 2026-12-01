package com.xinyirun.scm.core.system.utils.columns;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 缓存键拼接的检查。
 *
 * <p>查询、保存、删除三个接口必须拼出同一个键，否则保存之后的清理动作删不到查询时写进去的那份缓存。
 * 页面编号与员工号之间只有一个冒号；类型不进键——读接口只取 type 为空的那批行，同一页不必按类型分键。
 */
class ColumnsCacheKeyTest {

    @Test
    void joinsPageCodeAndStaffIdWithSingleColon() {
        assertEquals("P00000035:9", ColumnsCacheKey.of("P00000035", 9L));
    }

    @Test
    void keepsPageCodeOnlyWhenStaffMissing() {
        assertEquals("P00000035", ColumnsCacheKey.of("P00000035", null));
    }

    @Test
    void returnsNullWhenPageCodeBlank() {
        assertNull(ColumnsCacheKey.of("  ", 9L));
        assertNull(ColumnsCacheKey.of(null, 9L));
    }

    @Test
    void trimsPageCodeBeforeJoining() {
        assertEquals("P00000035:9", ColumnsCacheKey.of(" P00000035 ", 9L));
    }
}
