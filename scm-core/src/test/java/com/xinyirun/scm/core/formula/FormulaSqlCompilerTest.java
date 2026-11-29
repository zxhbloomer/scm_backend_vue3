package com.xinyirun.scm.core.formula;

import com.xinyirun.scm.common.utils.formula.CalcDef;
import com.xinyirun.scm.common.utils.formula.FormulaSqlCompiler;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * 计算列排序下推：把前端同一份公式编译成 SQL 表达式。
 *
 * 期望值就是计划 Task 4 Step 1 列出的那几条，加上白名单、字符串转义与被拒表达式的防御用例。
 */
class FormulaSqlCompilerTest {

    /** 字典分页 SQL 的主表别名就是 t，这里与 Task 4b 的调用方保持一致 */
    private static final Function<String, String> T = name -> "t." + name;

    @Test
    void compilesArithmeticAndFunctions() {
        assertSql("[amount] * 1.13", "t.amount * 1.13");
        assertSql("IF([qty] > 10, 1, 0)", "CASE WHEN t.qty > 10 THEN 1 ELSE 0 END");
        // 拼接两侧都包 COALESCE：任一侧为 NULL 时 MySQL 的 CONCAT 会整条变 NULL
        assertSql("[a] & [b]", "CONCAT(COALESCE(t.a, ''), COALESCE(t.b, ''))");
        assertSql("ROUND([x], 2)", "ROUND(t.x, 2)");
        // 加 CAST AS CHAR：MySQL 里数字 0 = '' 成立，不加 CAST 会把 0 判成空
        assertSql("ISBLANK([x])", "(t.x IS NULL OR CAST(t.x AS CHAR) = '')");
        assertSql("LEN([x])", "CHAR_LENGTH(t.x)");
        assertSql("LEFT([x], 2)", "LEFT(t.x, 2)");
        assertSql("MID([x], 2, 3)", "SUBSTRING(t.x, 2, 3)");
    }

    @Test
    void renamesMinMaxAndKeepsSameNameFunctions() {
        assertSql("MIN([a], [b])", "LEAST(t.a, t.b)");
        assertSql("MAX([a], [b])", "GREATEST(t.a, t.b)");
        assertSql("ABS([x])", "ABS(t.x)");
        assertSql("COALESCE([x], 0)", "COALESCE(t.x, 0)");
        assertSql("UPPER([x])", "UPPER(t.x)");
        assertSql("LOWER([x])", "LOWER(t.x)");
        assertSql("RIGHT([x], 3)", "RIGHT(t.x, 3)");
    }

    @Test
    void compilesComparisonsAndLogic() {
        assertSql("[a] = [b]", "t.a = t.b");
        assertSql("[a] == [b]", "t.a = t.b");
        assertSql("[a] != [b]", "t.a <> t.b");
        assertSql("[a] <> [b]", "t.a <> t.b");
        assertSql("[a] >= 1", "t.a >= 1");
        assertSql("AND([a] > 1, [b] < 2)", "(t.a > 1 AND t.b < 2)");
        assertSql("OR([a] > 1, [b] < 2)", "(t.a > 1 OR t.b < 2)");
        assertSql("NOT([flag])", "(NOT t.flag)");
        assertSql("IF(AND([a] > 1, [b] < 2), [c] * 0.13, 0)", "CASE WHEN (t.a > 1 AND t.b < 2) THEN t.c * 0.13 ELSE 0 END");
    }

    @Test
    void quotesStringLiteralsAndDoublesInnerQuote() {
        assertSql("[name] = 'AI_001'", "t.name = 'AI_001'");
        // 公式里的 it\'s 解析后是 it's，落进 SQL 要按标准把内部单引号写成两个
        assertSql("[name] = 'it\\'s'", "t.name = 'it''s'");
        assertSql("CONCAT([a], '元')", "CONCAT(COALESCE(t.a, ''), COALESCE('元', ''))");
        // 字面量里的井号与中文都是普通字符，不参与注释与标识符判断
        assertSql("[code] = '订单#1'", "t.code = '订单#1'");
    }

    @Test
    void keepsIntegersWithoutDecimalPoint() {
        assertSql("[amount] * 100", "t.amount * 100");
        assertSql("ROUND([x])", "ROUND(t.x)");
        assertSql("-[amount]", "-t.amount");
        // 不带方括号的英文列名同样下推
        assertSql("amount * 2", "t.amount * 2");
    }

    @Test
    void returnsNullWhenExpressionCannotBePushedDown() {
        // 解析失败：空公式、成员访问、数字下标、未知函数
        Assertions.assertNull(FormulaSqlCompiler.toSql("", T), "空公式");
        Assertions.assertNull(FormulaSqlCompiler.toSql(null, T), "null 公式");
        Assertions.assertNull(FormulaSqlCompiler.toSql("[code].x", T), "成员访问");
        Assertions.assertNull(FormulaSqlCompiler.toSql("[code][0]", T), "数字下标");
        Assertions.assertNull(FormulaSqlCompiler.toSql("SUM([x])", T), "白名单外的函数");
        // 字面量里出现分号与反斜杠：产物 token 白名单直接拒绝
        Assertions.assertNull(FormulaSqlCompiler.toSql("[name] = 'a;b'", T), "字面量里的分号");
        Assertions.assertNull(FormulaSqlCompiler.toSql("[name] = 'a\\\\b'", T), "字面量里的反斜杠");
        // 列名映射本身不可信：注入、空值、非法字符
        Assertions.assertNull(FormulaSqlCompiler.toSql("[amount]", name -> "1; DROP TABLE t"), "映射出注入串");
        Assertions.assertNull(FormulaSqlCompiler.toSql("[amount]", name -> "t.amount -- x"), "映射出注释符");
        Assertions.assertNull(FormulaSqlCompiler.toSql("[amount]", name -> "t.amount /* x */"), "映射出块注释");
        // # 是 MySQL 的行注释符，只能出现在字面量里
        Assertions.assertNull(FormulaSqlCompiler.toSql("[amount]", name -> "t.amount # x"), "映射出井号注释");
        Assertions.assertNull(FormulaSqlCompiler.toSql("[amount]", name -> null), "映射返回 null");
        Assertions.assertNull(FormulaSqlCompiler.toSql("[amount]", name -> ""), "映射返回空串");
        Assertions.assertNull(FormulaSqlCompiler.toSql("[amount]", name -> "t.含税金额"), "映射出非 ASCII 标识符");
    }

    @Test
    void neverEmitsSemicolonOrComment() {
        // 成功编译的产物必须过同一套 token 白名单，不允许靠调用方自觉
        String sql = FormulaSqlCompiler.toSql("IF(ISBLANK([a]), 'x', CONCAT([b], [c]))", T);
        Assertions.assertNotNull(sql);
        Assertions.assertFalse(sql.contains(";"), sql);
        Assertions.assertFalse(sql.contains("--"), sql);
        Assertions.assertFalse(sql.contains("/*"), sql);
    }

    /** 单参 MIN/MAX 退化成表达式本身：MySQL 的 LEAST/GREATEST 至少两个参数 */
    @Test
    void singleArgumentMinMaxDegradesToOperand() {
        Assertions.assertEquals("t.x", FormulaSqlCompiler.toSql("MIN([x])", T), "单参 MIN");
        Assertions.assertEquals("t.x", FormulaSqlCompiler.toSql("MAX([x])", T), "单参 MAX");
        Assertions.assertEquals("LEAST(t.x, t.y)", FormulaSqlCompiler.toSql("MIN([x], [y])", T), "多参 MIN 仍是 LEAST");
        Assertions.assertEquals("GREATEST(t.x, t.y)", FormulaSqlCompiler.toSql("MAX([x], [y])", T), "多参 MAX 仍是 GREATEST");
    }

    /** 计算列互引：命中的引用按定义展开，展开结果加括号保住优先级 */
    @Test
    void expandsReferencedCalcColumns() {
        Map<String, CalcDef> calcs = new LinkedHashMap<>();
        calcs.put("含税金额", new CalcDef("含税金额", "[amount] * 1.13"));
        calcs.put("毛利", new CalcDef("毛利", "[含税金额] - [cost]"));

        Assertions.assertEquals("(t.amount * 1.13)", FormulaSqlCompiler.toSql("[含税金额]", calcs, T), "一层引用");
        Assertions.assertEquals("(t.amount * 1.13) * 2", FormulaSqlCompiler.toSql("[含税金额] * 2", calcs, T), "引用后参与运算要保住优先级");
        Assertions.assertEquals("((t.amount * 1.13) - t.cost)", FormulaSqlCompiler.toSql("[毛利]", calcs, T), "两层引用");
        // 不传 calcs 时保持老口径：引用名直接当物理列
        calcs.put("gross", new CalcDef("gross", "[amount] - [cost]"));
        Assertions.assertEquals("t.gross", FormulaSqlCompiler.toSql("[gross]", T), "不传 calcs 不展开");
        // 中文名只有走展开才下推得动；直接当物理列时被 ASCII 标识符白名单拒绝
        Assertions.assertNull(FormulaSqlCompiler.toSql("[毛利]", T), "中文列名不展开即拒绝");
    }

    /** 成环与超过 10 层都必须放弃排序，不能编出一个语义不对的 SQL */
    @Test
    void refusesCyclicOrTooDeepCalcChain() {
        Map<String, CalcDef> cyclic = new LinkedHashMap<>();
        cyclic.put("甲", new CalcDef("甲", "[乙] + 1"));
        cyclic.put("乙", new CalcDef("乙", "[甲] + 1"));
        Assertions.assertNull(FormulaSqlCompiler.toSql("[甲]", cyclic, T), "成环");

        Map<String, CalcDef> selfReference = new LinkedHashMap<>();
        selfReference.put("甲", new CalcDef("甲", "[甲] + 1"));
        Assertions.assertNull(FormulaSqlCompiler.toSql("[甲]", selfReference, T), "自引用");

        Map<String, CalcDef> ten = new LinkedHashMap<>();
        for (int index = 1; index <= 10; index++) {
            ten.put("c" + index, new CalcDef("c" + index, index == 10 ? "[amount]" : "[c" + (index + 1) + "]"));
        }
        Assertions.assertNotNull(FormulaSqlCompiler.toSql("[c1]", ten, T), "10 层刚好到上限内");

        ten.put("c11", new CalcDef("c11", "[amount]"));
        ten.put("c10", new CalcDef("c10", "[c11]"));
        Assertions.assertNull(FormulaSqlCompiler.toSql("[c1]", ten, T), "11 层超过上限");
    }

    // ---- 整份 fixture 与 SQL 下推的对照：前端求值口径与 SQL 端必须一一对上 ----

    /** 前端 tests/fixtures/formula-cases.json 的 sha256：两端必须是同一份用例 */
    private static final String FIXTURE_SHA256 =
            "ea94360bb4a2b2156fe8d59bbf4059b6ac5938a7387ac4ed6b1472ee218f98b9";

    /** 用例条数：24 个函数全覆盖后的条数 */
    private static final int FIXTURE_CASE_COUNT = 111;

    /** 111 条里能下推成 SQL 的条数：其余都登记在 PUSHDOWN_REFUSALS */
    private static final int PUSHABLE_COUNT = 98;

    private static final String FIXTURE_TEXT = readFixtureText();

    private static String readFixtureText() {
        try (InputStream input = FormulaSqlCompilerTest.class.getResourceAsStream("/formula-cases.json")) {
            if (input == null) {
                throw new IllegalStateException("classpath 里没有 formula-cases.json");
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw new IllegalStateException("读取 formula-cases.json 失败", error);
        }
    }

    private static final JSONArray CASES = loadCases();

    /**
     * 登记不允许下推的公式与原因。
     *
     * 出现编不出 SQL 却没登记的公式时，fixturePushdownCountsAreDocumented 会直接失败，
     * 避免以后新增用例悄悄变成「不排序但没人知道为什么」。
     */
    private static final Map<String, String> PUSHDOWN_REFUSALS = new LinkedHashMap<>();

    static {
        PUSHDOWN_REFUSALS.put("UNKNOWN(1)", "函数 UNKNOWN 不在公式函数的下推白名单内");
        PUSHDOWN_REFUSALS.put("[毛利]", "计算列 [毛利] 的定义引用了它自己，展开成环，只能放弃排序");
        PUSHDOWN_REFUSALS.put("MIN()", "MIN 参数个数为 0，编译期就拒绝");
        PUSHDOWN_REFUSALS.put("IFS(TRUE, 1, FALSE)", "IFS 的条件和值必须成对，奇数个参数编不出 CASE");
        PUSHDOWN_REFUSALS.put("MOD(5, 0)", "除数是字面量 0，前端必报 #DIV/0!、SQL 会静默返回 NULL，语义对不上");
        PUSHDOWN_REFUSALS.put("SUBSTITUTE(\"abc\", \"\", \"x\")",
                "查找文本是空串，前端报 #VALUE!、REPLACE 无对应行为");
        PUSHDOWN_REFUSALS.put("VALUE(\"1,000\")", "千分位写法不是合法的十进制字面量");
        PUSHDOWN_REFUSALS.put("VALUE(\"12kg\")", "带单位的文本不是合法的十进制字面量");
        PUSHDOWN_REFUSALS.put("VALUE(\"\")", "空串不是合法的十进制字面量");
        PUSHDOWN_REFUSALS.put("[", "方括号没闭合，解析就失败了，谈不上下推");
        PUSHDOWN_REFUSALS.put("[a][b]", "两个方括号挨着写是漏了 &，前端报 #VALUE!，没有可对齐的 SQL 写法");
        PUSHDOWN_REFUSALS.put("VALUE(\"1.\")", "小数点后面没数字，前端正则已收紧，这不是合法的十进制字面量");
        PUSHDOWN_REFUSALS.put("DAYS(\"昨天\", \"2025-07-02\")", "日期参数不是 yyyy-M-d 字面量，DATEDIFF 的语义依赖两端都是日期");
    }

    private static JSONArray loadCases() {
        return JSON.parseObject(FIXTURE_TEXT).getJSONArray("cases");
    }

    /** 两端用例必须是同一份：sha256 对不上说明前端加了用例而后端没同步 */
    @Test
    void fixtureMatchesFrontendCopy() {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(FIXTURE_TEXT.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte value : digest) {
                hex.append(String.format("%02x", value));
            }
            Assertions.assertEquals(FIXTURE_SHA256, hex.toString(), "formula-cases.json 的 sha256");
        } catch (java.security.NoSuchAlgorithmException error) {
            throw new IllegalStateException("JDK 不支持 SHA-256", error);
        }
    }

    static Stream<Arguments> fixtureCases() {
        List<Arguments> rows = new ArrayList<>();
        for (int index = 0; index < CASES.size(); index += 1) {
            rows.add(Arguments.of(CASES.getJSONObject(index)));
        }
        return rows.stream();
    }

    /**
     * 逐条搬运前端 fixture：dump 下来的 111 条公式按同一份 calcs 编译。
     *
     * 能下推的查产物（字段映射成 t.x、留不下方括号、函数按 MySQL 方言换名）；
     * 不能下推的必须是 PUSHDOWN_REFUSALS 里登记过的公式，否则说明前端能算而后端静默不排序。
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtureCases")
    void fixtureCaseCrossChecksPushdown(JSONObject item) {
        String name = item.getString("name");
        String formula = item.getString("formula");
        Map<String, CalcDef> calcs = calcsOf(item);
        String sql = FormulaSqlCompiler.toSql(formula, calcs, T);

        String refusal = PUSHDOWN_REFUSALS.get(formula);
        if (refusal != null) {
            Assertions.assertNull(sql, name + "：公式 " + formula + " 应放弃下推（" + refusal + "）");
            return;
        }

        Assertions.assertNotNull(sql, name + "：公式 " + formula + " 应能下推成 SQL");
        String bare = stripStringLiterals(sql);
        Assertions.assertFalse(bare.contains("[") || bare.contains("]"),
                name + "：产物里还留着没映射的方括号 → " + sql);
        for (String field : new LinkedHashSet<>(bracketNames(formula))) {
            // 计算列会被展开成表达式，只有物理字段才落成 t.x
            if (calcs.containsKey(field)) {
                continue;
            }
            Assertions.assertTrue(bare.contains("t." + field),
                    name + "：字段 " + field + " 没映射成 t." + field + " → " + sql);
        }
        assertFunctionsRenamed(name, formula, sql);
    }

    /** 111 条的分布要能对上：可下推多少条、放弃多少条，放弃的必须都在登记表里 */
    @Test
    void fixturePushdownCountsAreDocumented() {
        Set<String> actualRefusals = new LinkedHashSet<>();
        int pushable = 0;
        for (int index = 0; index < CASES.size(); index += 1) {
            JSONObject item = CASES.getJSONObject(index);
            String formula = item.getString("formula");
            String sql = FormulaSqlCompiler.toSql(formula, calcsOf(item), T);
            if (sql == null) {
                actualRefusals.add(formula);
            } else {
                pushable += 1;
            }
        }
        Assertions.assertEquals(FIXTURE_CASE_COUNT, CASES.size(),
                "fixture 条数应与前端 tests/fixtures/formula-cases.json 一致");
        Assertions.assertEquals(PUSHDOWN_REFUSALS.keySet(), actualRefusals,
                "编不出 SQL 的公式必须与登记的原因一一对上：" + actualRefusals);
        Assertions.assertEquals(CASES.size(), pushable + actualRefusals.size(), "可下推 + 放弃 = 全部用例");
        Assertions.assertEquals(PUSHABLE_COUNT, pushable, "可下推条数");
        System.out.println("[T18-K3] fixture 共 " + CASES.size() + " 条，可下推 " + pushable
                + " 条，放弃下推 " + actualRefusals.size() + " 条 " + actualRefusals);
    }

    /**
     * 24 个函数每个都写一条能下推的表达式：漏改 ALLOWED_WORDS 时这里会成片变 null，
     * 比埋在一个 fixture 用例里更容易定位。
     */
    @Test
    void allTwentyFourFunctionsCompileToSql() {
        Map<String, String> expressions = new LinkedHashMap<>();
        expressions.put("IF", "IF([qty] > 0, 1, 0)");
        expressions.put("AND", "AND([qty] > 0, [amount] > 0)");
        expressions.put("OR", "OR([qty] > 0, [amount] > 0)");
        expressions.put("NOT", "NOT([qty] > 0)");
        expressions.put("ISBLANK", "ISBLANK([remark])");
        expressions.put("COALESCE", "COALESCE([remark], \"x\")");
        expressions.put("ROUND", "ROUND([amount], 2)");
        expressions.put("ABS", "ABS([amount])");
        expressions.put("MIN", "MIN([qty], 10)");
        expressions.put("MAX", "MAX([qty], 10)");
        expressions.put("CONCAT", "CONCAT([code], \"x\")");
        expressions.put("LEN", "LEN([code])");
        expressions.put("UPPER", "UPPER([code])");
        expressions.put("LOWER", "LOWER([code])");
        expressions.put("LEFT", "LEFT([code], 2)");
        expressions.put("RIGHT", "RIGHT([code], 2)");
        expressions.put("MID", "MID([code], 2, 3)");
        expressions.put("IFS", "IFS([qty] > 1, \"a\")");
        expressions.put("INT", "INT([amount])");
        expressions.put("MOD", "MOD([amount], 3)");
        expressions.put("TRIM", "TRIM([code])");
        expressions.put("SUBSTITUTE", "SUBSTITUTE([code], \"a\", \"b\")");
        expressions.put("VALUE", "VALUE(\"12\")");
        expressions.put("DAYS", "DAYS([inbound_time], [plan_time])");
        Assertions.assertEquals(24, expressions.size(), "24 个函数一个都不能漏");
        for (Map.Entry<String, String> entry : expressions.entrySet()) {
            Assertions.assertNotNull(FormulaSqlCompiler.toSql(entry.getValue(), Map.of(), T),
                    entry.getKey() + " 应能下推：" + entry.getValue());
        }
    }

    /** 七个新函数各自的 SQL 产物：照设计（101 号 §7）的映射逐条钉住 */
    @Test
    void newFunctionsProduceExpectedSql() {
        Assertions.assertEquals("CASE WHEN t.qty > 100 THEN 'a' WHEN t.qty > 10 THEN 'b' ELSE '' END",
                FormulaSqlCompiler.toSql("IFS([qty] > 100, 'a', [qty] > 10, 'b')", Map.of(), T));
        Assertions.assertEquals("FLOOR(t.amount)", FormulaSqlCompiler.toSql("INT([amount])", Map.of(), T));
        Assertions.assertEquals("MOD(t.amount, 3)", FormulaSqlCompiler.toSql("MOD([amount], 3)", Map.of(), T));
        Assertions.assertEquals("TRIM(t.code)", FormulaSqlCompiler.toSql("TRIM([code])", Map.of(), T));
        Assertions.assertEquals("REPLACE(t.code, 'a', 'b')",
                FormulaSqlCompiler.toSql("SUBSTITUTE([code], 'a', 'b')", Map.of(), T));
        Assertions.assertEquals("CAST('12' AS DECIMAL(30,10))",
                FormulaSqlCompiler.toSql("VALUE('12')", Map.of(), T));
        Assertions.assertEquals("DATEDIFF(t.inbound_time, t.plan_time)",
                FormulaSqlCompiler.toSql("DAYS([inbound_time], [plan_time])", Map.of(), T));
    }

    /** 新函数的判定边界：语义必然对不上的直接放弃下推，不交给数据库去猜 */
    @Test
    void newFunctionBoundariesRefusePushdown() {
        Assertions.assertNull(FormulaSqlCompiler.toSql("IFS(TRUE, 1, FALSE)", Map.of(), T), "IFS 参数不是偶数");
        Assertions.assertNull(FormulaSqlCompiler.toSql("IFS(TRUE)", Map.of(), T), "IFS 只有条件没有值");
        Assertions.assertNull(FormulaSqlCompiler.toSql("MOD([amount], 0)", Map.of(), T), "除数是 0");
        Assertions.assertNull(FormulaSqlCompiler.toSql("SUBSTITUTE([code], '', 'x')", Map.of(), T), "查找文本为空串");
        Assertions.assertNull(FormulaSqlCompiler.toSql("VALUE('abc')", Map.of(), T), "不是十进制字面量");
        // 入参是列时无法静态判断内容，交给 MySQL 的 CAST（前端遇到非数字会报 #VALUE!，这条差异记在文档里）
        Assertions.assertNotNull(FormulaSqlCompiler.toSql("VALUE([code])", Map.of(), T), "VALUE 的入参是列时按 CAST 下推");
        Assertions.assertNull(FormulaSqlCompiler.toSql("DAYS([inbound_time], 'abc')", Map.of(), T), "日期参数不是日期字面量");

        // 能下推的那一侧：条件全成立时照常出 SQL
        Assertions.assertEquals("MOD(t.amount, 3)", FormulaSqlCompiler.toSql("MOD([amount], 3)", Map.of(), T));
        Assertions.assertEquals("REPLACE(t.code, 'a', 'b')",
                FormulaSqlCompiler.toSql("SUBSTITUTE([code], 'a', 'b')", Map.of(), T));
    }

    /** 拼接与 & 的每个参数都包 COALESCE，否则 NULL 会把整列结果吞成 NULL */
    @Test
    void concatOperandsAreNullSafe() {
        Assertions.assertEquals("CONCAT(COALESCE(t.code, ''), COALESCE(t.name, ''))",
                FormulaSqlCompiler.toSql("[code] & [name]", Map.of(), T));
        Assertions.assertEquals("CONCAT(COALESCE(t.code, ''), COALESCE(t.name, ''))",
                FormulaSqlCompiler.toSql("CONCAT([code], [name])", Map.of(), T));
    }

    /** ISBLANK 用 CAST AS CHAR：MySQL 里 0 = '' 成立，不加 CAST 会把数字 0 判成空 */
    @Test
    void isBlankComparesAsChar() {
        Assertions.assertEquals("(t.remark IS NULL OR CAST(t.remark AS CHAR) = '')",
                FormulaSqlCompiler.toSql("ISBLANK([remark])", Map.of(), T));
    }

    /** 前端语义在 SQL 里的落点：拼接、条件、判空与四个改名的函数 */
    private static void assertFunctionsRenamed(String name, String formula, String sql) {
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("&", "CONCAT(");
        expected.put("IF(", "CASE WHEN");
        expected.put("AND(", " AND ");
        expected.put("OR(", " OR ");
        expected.put("NOT(", "NOT ");
        expected.put("ISBLANK(", "IS NULL");
        expected.put("LEN(", "CHAR_LENGTH(");
        expected.put("MID(", "SUBSTRING(");
        expected.put("MIN(", "LEAST(");
        expected.put("MAX(", "GREATEST(");
        expected.put("IFS(", "CASE");
        expected.put("INT(", "FLOOR(");
        expected.put("MOD(", "MOD(");
        expected.put("TRIM(", "TRIM(");
        expected.put("SUBSTITUTE(", "REPLACE(");
        expected.put("VALUE(", "CAST(");
        expected.put("DAYS(", "DATEDIFF(");
        for (Map.Entry<String, String> entry : expected.entrySet()) {
            if (!formula.contains(entry.getKey())) {
                continue;
            }
            Assertions.assertTrue(sql.contains(entry.getValue()),
                    name + "：公式里的 " + entry.getKey() + " 应落成 " + entry.getValue() + " → " + sql);
        }
    }

    private static Map<String, CalcDef> calcsOf(JSONObject item) {
        Map<String, CalcDef> calcs = new LinkedHashMap<>();
        JSONArray array = item.getJSONArray("calcs");
        if (array == null) {
            return calcs;
        }
        for (int index = 0; index < array.size(); index += 1) {
            JSONObject node = array.getJSONObject(index);
            calcs.put(node.getString("name"),
                    new CalcDef(node.getString("name"), node.getString("expression"), node.getString("format")));
        }
        return calcs;
    }

    /** 去掉 SQL 里的字符串字面量，剩下的才是标识符与运算符 */
    private static String stripStringLiterals(String sql) {
        StringBuilder out = new StringBuilder(sql.length());
        boolean inString = false;
        for (int index = 0; index < sql.length(); index += 1) {
            char current = sql.charAt(index);
            if (inString) {
                if (current == '\'') {
                    if (index + 1 < sql.length() && sql.charAt(index + 1) == '\'') {
                        index += 1;
                        continue;
                    }
                    inString = false;
                }
                continue;
            }
            if (current == '\'') {
                inString = true;
                continue;
            }
            out.append(current);
        }
        return out.toString();
    }

    /** 公式里字符串字面量之外的方括号字段名；计算列与字段同一种写法，由调用方按 calcs 区分 */
    private static List<String> bracketNames(String formula) {
        List<String> names = new ArrayList<>();
        boolean inString = false;
        StringBuilder current = null;
        char quote = 0;
        for (int index = 0; index < formula.length(); index += 1) {
            char candidate = formula.charAt(index);
            if (inString) {
                if (candidate == '\\') {
                    index += 1;
                } else if (candidate == quote) {
                    // 同种引号连写是转义，两个引号不算结束
                    if (index + 1 < formula.length() && formula.charAt(index + 1) == quote) {
                        index += 1;
                    } else {
                        inString = false;
                        quote = 0;
                    }
                }
                continue;
            }
            // 公式里的字符串既可以用单引号也可以用双引号，两种都要跳过
            if (candidate == '\'' || candidate == '"') {
                inString = true;
                quote = candidate;
                continue;
            }
            if (candidate == '[') {
                current = new StringBuilder();
                continue;
            }
            if (candidate == ']' && current != null) {
                names.add(current.toString());
                current = null;
                continue;
            }
            if (current != null) {
                current.append(candidate);
            }
        }
        return names;
    }

    private static void assertSql(String expression, String expected) {
        Assertions.assertEquals(expected, FormulaSqlCompiler.toSql(expression, T), "公式 " + expression);
    }
}
