package com.xinyirun.scm.core.formula;

import com.xinyirun.scm.common.utils.formula.CalcDef;
import com.xinyirun.scm.common.utils.formula.FormulaEvaluator;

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
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * 公式引擎用例：直接读前端同一份 tests/fixtures/formula-cases.json，逐条比对求值结果。
 *
 * 比较口径与前端 tests/unit/formatFormula.test.mjs 一致：expect 是值的自然写法，
 * 比较前按 formatValue(value, 'text') 的显示口径落成文本（布尔按 是/否、空值按占位符 —、数字取原文）。
 */
class FormulaEvaluatorTest {

    /** 前端 tests/fixtures/formula-cases.json 的 sha256：两端必须是同一份用例，改了一边会立刻红 */
    private static final String FIXTURE_SHA256 =
            "ea94360bb4a2b2156fe8d59bbf4059b6ac5938a7387ac4ed6b1472ee218f98b9";

    /** 用例条数：24 个函数全覆盖后的条数；COMPANY_CORE 不下推 SQL，不进共享用例集，单独用例覆盖 */
    private static final int FIXTURE_CASE_COUNT = 111;

    /** 公式函数全集，与设计（101 号 §3）一致；少一个就会在这里露出来 */
    private static final List<String> ALL_FUNCTIONS = List.of(
            "IF", "AND", "OR", "NOT", "ISBLANK", "COALESCE", "ROUND", "ABS", "MIN", "MAX",
            "CONCAT", "LEN", "UPPER", "LOWER", "LEFT", "RIGHT", "MID",
            "IFS", "INT", "MOD", "TRIM", "SUBSTITUTE", "VALUE", "DAYS", "COMPANY_CORE");

    private static final String FIXTURE_TEXT = readFixtureText();

    private static final JSONArray CASES = JSON.parseObject(FIXTURE_TEXT).getJSONArray("cases");

    private static String readFixtureText() {
        try (InputStream input = FormulaEvaluatorTest.class.getResourceAsStream("/formula-cases.json")) {
            if (input == null) {
                throw new IllegalStateException("classpath 里没有 formula-cases.json");
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw new IllegalStateException("读取 formula-cases.json 失败", error);
        }
    }

    static Stream<Arguments> cases() {
        List<Arguments> rows = new ArrayList<>();
        for (int index = 0; index < CASES.size(); index += 1) {
            rows.add(Arguments.of(CASES.getJSONObject(index)));
        }
        return rows.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void caseMatchesFrontend(JSONObject item) {
        String name = item.getString("name");
        String formula = item.getString("formula");
        Object result = FormulaEvaluator.evaluate(formula, toRow(item.getJSONObject("row")), toCalcs(item.getJSONArray("calcs")));
        String expectedError = item.getString("error");
        if (expectedError != null) {
            Assertions.assertEquals(expectedError, result, "用例「" + name + "」公式 " + formula + " 期望错误标记");
            Assertions.assertEquals(expectedError, FormulaEvaluator.errorOf(String.valueOf(result)), "用例「" + name + "」错误标记应被 errorOf 识别");
            return;
        }
        Assertions.assertEquals(displayText(item.get("expect")), displayValue(result),
                "用例「" + name + "」公式 " + formula);
    }

    /** 设计器「检查」按钮与保存前校验：不合法写法必须给出说明，覆盖白名单的各个入口 */
    @Test
    void checkSyntaxRejectsInvalidExpressions() {
        for (String expression : List.of("[code]+", "UNKNOWN(1)", "[code].x", "[code][0]", "MIN()", "")) {
            RuntimeException error = Assertions.assertThrows(RuntimeException.class,
                    () -> FormulaEvaluator.checkSyntax(expression), "应拒绝 " + expression);
            Assertions.assertFalse(error.getMessage() == null || error.getMessage().isEmpty(), "拒绝 " + expression + " 时应给出中文说明");
        }
    }

    /**
     * 写法错误必须给中文说明，不能把解析器的英文原文抛给用户。
     *
     * 前端也做了同样的收口（统一成「公式写法有误，检查括号、引号和运算符是否成对」），
     * 这里按后端自己的文案断言：有中文、没有英文报错关键词。
     */
    @Test
    void syntaxErrorsAreExplainedInChinese() {
        for (String expression : List.of("[", "[code", "([amount]", "IF([a] > 1, 2", "'abc", "1 +")) {
            RuntimeException error = Assertions.assertThrows(RuntimeException.class,
                    () -> FormulaEvaluator.checkSyntax(expression), "应拒绝 " + expression);
            String message = error.getMessage();
            Assertions.assertTrue(message != null && message.codePoints().anyMatch(c -> c >= 0x4e00 && c <= 0x9fa5),
                    expression + " 的提示要用中文：" + message);
            for (String english : List.of("Unexpected", "Unclosed", "Expected", "Invalid", "jsep")) {
                Assertions.assertFalse(message.contains(english), expression + " 的提示不该出现英文报错原文：" + message);
            }
        }
        // 方括号没闭合单独点名，方便用户定位
        Assertions.assertTrue(Assertions.assertThrows(RuntimeException.class,
                () -> FormulaEvaluator.checkSyntax("[")).getMessage().contains("方括号"));
        // 求值侧同样只返回错误标记，不外泄异常
        Assertions.assertEquals("#VALUE!", FormulaEvaluator.evaluate("[", Map.of(), Map.of()));
    }

    /** 公司核心字：五条输入到结果，口径与前端 formatFormula 的 companyCore 一致 */
    @Test
    void companyCoreCleansCompanyName() {
        Assertions.assertEquals("字节跳动",
                FormulaEvaluator.evaluate("COMPANY_CORE(\"上海字节跳动科技有限公司\")", Map.of(), Map.of()));
        Assertions.assertEquals("腾讯",
                FormulaEvaluator.evaluate("COMPANY_CORE(\"腾讯科技（深圳）有限公司\")", Map.of(), Map.of()));
        Assertions.assertEquals("", FormulaEvaluator.evaluate("COMPANY_CORE(\"\")", Map.of(), Map.of()));
        // 通用写法「三字以内 + 省市区县」先剥，「北京市」不能剩「市字节跳动」
        Assertions.assertEquals("字节跳动",
                FormulaEvaluator.evaluate("COMPANY_CORE(\"北京市字节跳动科技有限公司\")", Map.of(), Map.of()));
        // 剥空就返回空串：头像那边回退原串前两字的规则不下放到公式
        Assertions.assertEquals("",
                FormulaEvaluator.evaluate("COMPANY_CORE(\"（上海）\")", Map.of(), Map.of()));
    }

    @Test
    void checkSyntaxAcceptsValidExpression() {
        Assertions.assertDoesNotThrow(() -> FormulaEvaluator.checkSyntax("ROUND([amount] * 1.13, 2)"));
    }

    /** 用例文件必须与前端逐字节同一份：sha256 与条数一起断言，任何一端偷偷改用例都会立刻失败 */
    @Test
    void fixtureMatchesFrontendCopy() {
        Assertions.assertEquals(FIXTURE_SHA256, sha256(FIXTURE_TEXT),
                "formula-cases.json 应与前端 tests/fixtures/formula-cases.json 同一份");
        Assertions.assertEquals(FIXTURE_CASE_COUNT, CASES.size(), "用例条数");
    }

    /**
     * 25 个函数全部登记在解析器白名单里。
     *
     * 只靠 fixture 不够：漏注册时那几条会报 #NAME?，分不清是函数没实现还是用例写错，
     * 这里直接把登记表本身核对一遍。
     */
    @Test
    void allTwentyFiveFunctionsAreRegistered() throws Exception {
        java.lang.reflect.Field field = FormulaEvaluator.class.getDeclaredField("FUNCTION_ARITY");
        field.setAccessible(true);
        Map<?, ?> arity = (Map<?, ?>) field.get(null);
        Assertions.assertEquals(ALL_FUNCTIONS.size(), arity.size(), "登记的函数个数");
        for (String name : ALL_FUNCTIONS) {
            Assertions.assertTrue(arity.containsKey(name), name + " 没登记在 FUNCTION_ARITY 里");
        }
    }

    private static String sha256(String text) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte value : digest) {
                hex.append(String.format("%02x", value));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException error) {
            throw new IllegalStateException("JDK 不支持 SHA-256", error);
        }
    }


    /**
     * 解析缓存是静态的，Spring 单例会并发进来：多线程同时写不同表达式（超过缓存上限触发清空重建）
     * 不能抛异常，也不能把别的表达式的解析结果算到这一条上。
     */
    @Test
    void parseCacheSurvivesConcurrentCalls() throws Exception {
        int threads = 8;
        int rounds = 200;
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("amount", 5D);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<?>> futures = new ArrayList<>();
        for (int thread = 0; thread < threads; thread += 1) {
            final int seed = thread;
            futures.add(pool.submit(() -> {
                for (int round = 0; round < rounds; round += 1) {
                    int factor = seed * rounds + round + 1;
                    String expression = "[amount] * " + factor;
                    Object value = FormulaEvaluator.evaluate(expression, row, Map.of());
                    Assertions.assertEquals(5D * factor, ((Number) value).doubleValue(), 1e-9, expression);
                }
                return null;
            }));
        }
        pool.shutdown();
        Assertions.assertTrue(pool.awaitTermination(60, TimeUnit.SECONDS), "并发用例未在 60 秒内结束");
        for (Future<?> future : futures) {
            future.get();
        }
    }

    /**
     * 计划点名的边界里，共用 fixture 没有单独用例的那几条：期望值取自前端同一函数的实测结果
     * （node 直跑 formatFormula.ts 得到，不是按文档推导），覆盖空值参与逻辑与拼接、NULL 字面量、
     * ROUND 半值远离零、字符串里的方括号、方括号后面的下标。
     */
    @Test
    void boundariesOutsideFixtureMatchFrontend() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("amount", 2.5D);
        row.put("code", "AI_001");
        // 行数据里有这个字段、值为 null，与「没有这个字段」是两回事，这里必须保留键
        row.put("remark", null);
        row.put("empty", "");

        assertShows(row, "AND([amount] > 0, [remark])", "否");
        assertShows(row, "OR([amount] > 0, [remark])", "是");
        assertShows(row, "AND(TRUE, [remark])", "否");
        assertShows(row, "CONCAT('a', [remark], 'b')", "ab");
        assertShows(row, "CONCAT([empty], 'x')", "x");
        assertShows(row, "ISBLANK(NULL)", "是");
        assertShows(row, "COALESCE(NULL, 'x')", "x");
        assertShows(row, "[amount] = NULL", "否");
        assertShows(row, "ROUND(2.5)", "3");
        assertShows(row, "ROUND(-2.5)", "-3");
        assertShows(row, "ROUND(1.45, 1)", "1.5");
        assertShows(row, "ROUND(-1.45, 1)", "-1.5");
        assertShows(row, "'[code]' & 'x'", "[code]x");
        assertShows(row, "[remark] > 1", "否");
        assertShows(row, "IF([remark], 'y', 'n')", "n");
        assertShows(row, "MIN([remark], [empty])", "#NUM!");
        assertShows(row, "MAX([remark], [empty])", "#NUM!");
        assertShows(row, "LEN([remark])", "0");
        assertShows(row, "MID('abcdef', 1, 0)", "—");
        // 数字下标被白名单挡下是 #VALUE!；两个方括号挨着写是漏了 &，同样 #VALUE!（前端也给了拼接提示）
        assertShows(row, "[code][0]", "#VALUE!");
        assertShows(row, "[code][下标]", "#VALUE!");
    }

    private static void assertShows(Map<String, Object> row, String expression, String expected) {
        Object result = FormulaEvaluator.evaluate(expression, row, Map.of());
        Assertions.assertEquals(expected, displayValue(result), "公式 " + expression);
    }

    /** 行数据转 Map：null 值也要保留键，[字段] 是否「存在」决定取值还是报 #NAME? */
    private static Map<String, Object> toRow(JSONObject row) {
        Map<String, Object> result = new HashMap<>();
        if (row != null) {
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                result.put(entry.getKey(), entry.getValue());
            }
        }
        return result;
    }

    private static Map<String, CalcDef> toCalcs(JSONArray calcs) {
        Map<String, CalcDef> result = new LinkedHashMap<>();
        if (calcs != null) {
            for (int index = 0; index < calcs.size(); index += 1) {
                JSONObject item = calcs.getJSONObject(index);
                String name = item.getString("name");
                result.put(name, new CalcDef(name, item.getString("expression"), item.getString("format")));
            }
        }
        return result;
    }

    /** expect 的显示口径：布尔按 是/否，空值按占位符 —，数字与文本取原文 */
    private static String displayText(Object expect) {
        if (expect instanceof Boolean) {
            return Boolean.TRUE.equals(expect) ? "是" : "否";
        }
        if (expect == null) {
            return "—";
        }
        if (expect instanceof BigDecimal) {
            return ((BigDecimal) expect).stripTrailingZeros().toPlainString();
        }
        return String.valueOf(expect);
    }

    /** 求值结果的显示口径：与前端 formatValue(value, 'text') 一致 */
    private static String displayValue(Object value) {
        if (value instanceof String && FormulaEvaluator.errorOf((String) value) != null) {
            return (String) value;
        }
        if (value == null || "".equals(value)) {
            return "—";
        }
        if (value instanceof Boolean) {
            return Boolean.TRUE.equals(value) ? "是" : "否";
        }
        if (value instanceof Number) {
            double number = ((Number) value).doubleValue();
            double rounded = Math.abs(number) >= 1e15 ? number : Math.round(number * 1e6) / 1e6;
            if (rounded == Math.rint(rounded) && Math.abs(rounded) < 1e15) {
                return String.valueOf((long) rounded);
            }
            return BigDecimal.valueOf(rounded).stripTrailingZeros().toPlainString();
        }
        return String.valueOf(value);
    }
}
