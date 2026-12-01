package com.xinyirun.scm.core.system.mapper.columns;

import com.xinyirun.scm.bean.system.vo.sys.columns.SColumnSizeVo;
import com.xinyirun.scm.core.system.mapper.sys.columns.SColumnSizeMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.junit.jupiter.api.Test;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 列宽 Mapper 的 SQL 文本检查。
 *
 * <p>注解里的 value() 返回字符串数组，多段写法要用空格拼起来再压空白，和 MapperSqlSnapshotTest 的取法一致。
 * 这里守两件事：读语句不用星号、按项目既有排版写；写操作不在 Mapper 上写 SQL，交给实体方法，否则变更记录取不到写入前的行。
 */
class SColumnSizeMapperSqlTest {

    private static String rawSql(String methodName, Class<?>... parameterTypes) throws Exception {
        Method method = SColumnSizeMapper.class.getMethod(methodName, parameterTypes);
        for (Annotation annotation : method.getAnnotations()) {
            if (annotation instanceof Select || annotation instanceof Delete || annotation instanceof Insert) {
                String[] parts = (String[]) annotation.annotationType().getMethod("value").invoke(annotation);
                return String.join(" ", parts);
            }
        }
        throw new AssertionError("方法没有 SQL 注解：" + methodName);
    }

    private static String flat(String sql) {
        return sql.replaceAll("\\s+", " ").trim();
    }

    @Test
    void readUsesExplicitColumnsAndNullType() throws Exception {
        String raw = rawSql("getColumnSizeByPageAndStaff", SColumnSizeVo.class);
        String sql = flat(raw);
        assertFalse(sql.toLowerCase(Locale.ROOT).contains("select *"), "读语句仍在用星号：" + sql);
        assertTrue(sql.contains("FROM s_column_size AS t1"), sql);
        assertTrue(sql.contains("t1.page_code = #{p1.page_code}"), sql);
        assertTrue(sql.contains("t1.staff_id = #{p1.staff_id}"), sql);
        assertTrue(sql.contains("t1.type IS NULL"), sql);
        // 一个列一行，逗号跟在列名后
        for (String column : new String[]{"page_code", "column_property", "column_label", "column_index",
            "min_width", "real_width", "staff_id"}) {
            assertTrue(raw.contains("t1." + column + ",\n"), "缺少按行书写的列 t1." + column + "：\n" + raw);
        }
        assertTrue(raw.contains("t1.type\n"), "最后一个列不该留逗号：\n" + raw);
    }

    @Test
    void readSqlIsWrittenAsTextBlock() throws Exception {
        String raw = rawSql("getColumnSizeByPageAndStaff", SColumnSizeVo.class);
        assertTrue(raw.contains("\n"), "读语句还没有用文本块写");
        for (String line : raw.split("\n", -1)) {
            assertFalse(line.contains("\t"), "读语句用 tab 缩进：" + line);
        }
        assertTrue(raw.contains("SELECT"), "关键词没有大写：SELECT");
        assertFalse(raw.toLowerCase(Locale.ROOT).contains("select *"), "还在用星号取列");
    }

    @Test
    void mapperDeclaresNoWriteSql() {
        for (Method method : SColumnSizeMapper.class.getDeclaredMethods()) {
            assertNull(method.getAnnotation(Insert.class), method.getName() + " 交给实体方法写入，不用 @Insert");
            assertNull(method.getAnnotation(Update.class), method.getName() + " 交给实体方法写入，不用 @Update");
            assertNull(method.getAnnotation(Delete.class), method.getName() + " 交给实体方法删除，不用 @Delete");
        }
    }
}
