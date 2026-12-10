package com.xinyirun.scm.core.system.mapper;

import com.xinyirun.scm.core.system.mapper.master.enterpise.MEnterpriseMapper;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictDataMapper;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictTypeMapper;
import com.xinyirun.scm.core.system.mapper.sys.columns.SColumnSizeMapper;
import com.xinyirun.scm.core.system.mapper.sys.table.SColumnTemplateMapper;
import com.xinyirun.scm.core.system.mapper.sys.table.STableColumnConfigDetailMapper;
import com.xinyirun.scm.core.system.mapper.sys.table.STableColumnConfigMapper;
import com.xinyirun.scm.core.system.mapper.sys.table.STableColumnRenderMapper;
import com.xinyirun.scm.core.system.mapper.sys.table.STableConfigMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Mapper 注解里的 SQL 快照对照。
 *
 * <p>只比较把连续空白压成一个空格后的文本，所以换行、缩进、字符串拼接改成文本块这类
 * 承载形式的变化不会造成差异；一旦 SQL 的词或顺序真的变了，比对就会失败。
 *
 * <p>对照值取 classpath 下的 mapper-sql-expected/&lt;接口简单名&gt;.txt。
 * 用 -Dt5b.out=&lt;目录&gt; 运行时不比对，改为把当前快照写到该目录，用于生成对照值。
 */
class MapperSqlSnapshotTest {

    private static final Class<?>[] MAPPERS = {
        SDictTypeMapper.class,
        SDictDataMapper.class,
        STableConfigMapper.class,
        STableColumnConfigMapper.class,
        STableColumnConfigDetailMapper.class,
        STableColumnRenderMapper.class,
        MEnterpriseMapper.class,
        SColumnSizeMapper.class,
        SColumnTemplateMapper.class,
    };

    @Test
    void snapshotUnchanged() throws IOException {
        String out = System.getProperty("t5b.out");
        if (out != null) {
            Path dir = Paths.get(out);
            Files.createDirectories(dir);
            for (Map.Entry<String, Map<String, String>> e : snapshot().entrySet()) {
                Files.writeString(dir.resolve(e.getKey() + ".txt"), render(e.getValue()), StandardCharsets.UTF_8);
            }
            return;
        }
        for (Map.Entry<String, Map<String, String>> e : snapshot().entrySet()) {
            String expected = new String(
                getClass().getResourceAsStream("/mapper-sql-expected/" + e.getKey() + ".txt").readAllBytes(),
                StandardCharsets.UTF_8);
            assertEquals(expected.replace("\r\n", "\n"), render(e.getValue()),
                "SQL 与对照值不一致：" + e.getKey());
        }
    }

    private Map<String, Map<String, String>> snapshot() {
        Map<String, Map<String, String>> all = new TreeMap<>();
        for (Class<?> mapper : MAPPERS) {
            Map<String, String> perMapper = new LinkedHashMap<>();
            Method[] methods = mapper.getDeclaredMethods();
            java.util.Arrays.sort(methods, java.util.Comparator.comparing(Method::getName));
            for (Method m : methods) {
                String sql = annotationSql(m);
                if (sql != null) {
                    perMapper.put(m.getName(), normalize(sql));
                }
            }
            assertTrue(!perMapper.isEmpty(), "没有取到任何注解 SQL：" + mapper.getSimpleName());
            all.put(mapper.getSimpleName(), perMapper);
        }
        return all;
    }

    /**
     * 列名替换不能把新列名错拼在前一个标识符后面。
     *
     * <p>脚本批量替换时曾把新列名接在旧列名后面（{@code code} 与 {@code dict_type_code} 连成一串）：
     * 语法上是合法字符串，编译与快照比对都发现不了，只有运行到该语句才会报 Unknown column。
     * 这里扫源码文本拦住这一类。
     */
    @Test
    void noSplicedColumnNameInMapperSources() throws IOException {
        Path dir = Paths.get("src/main/java/com/xinyirun/scm/core/system/mapper");
        java.util.List<String> bad = new java.util.ArrayList<>();
        try (java.util.stream.Stream<Path> paths = Files.walk(dir)) {
            for (Path file : paths.filter(f -> f.toString().endsWith(".java")).toList()) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                java.util.regex.Matcher matcher =
                    java.util.regex.Pattern.compile("[A-Za-z0-9_]dict_type_code").matcher(text);
                while (matcher.find()) {
                    bad.add(file + " -> " + matcher.group());
                }
            }
        }
        assertEquals(java.util.List.of(), bad, "有列名被拼接成了别的标识符");
    }

    private String annotationSql(Method m) {
        Select select = m.getAnnotation(Select.class);
        if (select != null) {
            return String.join(" ", select.value());
        }
        Insert insert = m.getAnnotation(Insert.class);
        if (insert != null) {
            return String.join(" ", insert.value());
        }
        Update update = m.getAnnotation(Update.class);
        if (update != null) {
            return String.join(" ", update.value());
        }
        Delete delete = m.getAnnotation(Delete.class);
        if (delete != null) {
            return String.join(" ", delete.value());
        }
        return null;
    }

    private String normalize(String sql) {
        String s = sql.replaceAll("\\s+", " ").trim();
        return s;
    }

    private String render(Map<String, String> perMapper) {
        StringBuilder sb = new StringBuilder();
        perMapper.forEach((k, v) -> sb.append(k).append(" => ").append(v).append('\n'));
        return sb.toString();
    }
}
