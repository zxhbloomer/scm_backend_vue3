package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * 列编排（panel）结构校验收紧后的用例：纯方法级，不起 Spring，也不连库。
 *
 * 校验入口是私有的，所以用反射调；实例是 new 出来的，方法体只用到静态常量，不依赖注入的字段。
 */
class PanelValidateTest {

    @Test
    void acceptsMinimalPanel() throws Exception {
        Assertions.assertNotNull(validate(minimalPanel()), "合法最小编排应通过");
    }

    @Test
    void rejectsNonLayoutKind() {
        JSONObject panel = minimalPanel();
        panel.put("kind", "field");
        assertRejected("列配置格式不支持", panel);
    }

    /** 老结构（带 canvas 与 version）一律不认，避免旧数据被当成新结构存进去 */
    @Test
    void rejectsLegacyCanvasOrVersion() {
        JSONObject withCanvas = minimalPanel();
        withCanvas.put("canvas", new JSONObject());
        assertRejected("列配置格式不支持", withCanvas);

        JSONObject withVersion = minimalPanel();
        withVersion.put("version", 1);
        assertRejected("列配置格式不支持", withVersion);
    }

    @Test
    void rejectsOverlappingCells() {
        JSONObject panel = grid(2, 2);
        panel.getJSONArray("cells").add(cell("c1", 1, 1));
        panel.getJSONArray("cells").add(cell("c2", 1, 1));
        assertRejected("被重复占用", panel);
    }

    /** 纵向跨行：两行压成一格是合法网格，不能被误拒 */
    @Test
    void acceptsRowSpan() throws Exception {
        JSONObject panel = grid(2, 1);
        JSONObject merged = cell("c1", 1, 1);
        merged.put("rs", 2);
        panel.getJSONArray("cells").add(merged);
        Assertions.assertNotNull(validate(panel), "纵向跨两行应通过");
    }

    /** 纵向跨度超出网格总行数：拒绝，并说明超出范围 */
    @Test
    void rejectsRowSpanBeyondRows() {
        JSONObject panel = grid(2, 1);
        JSONObject merged = cell("c1", 1, 1);
        merged.put("rs", 3);
        panel.getJSONArray("cells").add(merged);
        assertRejected("超出范围", panel);
    }

    /** 单元格的列号超出列宽个数，说明网格定义与单元格对不上 */
    @Test
    void rejectsCellOutsideWidths() {
        JSONObject panel = minimalPanel();
        panel.getJSONArray("cells").getJSONObject(0).put("c", 2);
        assertRejected("超出范围", panel);
    }

    @Test
    void rejectsUnknownStyleKey() {
        JSONObject panel = minimalPanel();
        variantOf(panel).getJSONObject("style").put("shadow", "#000000");
        assertRejected("样式字段不支持", panel);
    }

    @Test
    void rejectsThreeDigitColor() {
        JSONObject panel = minimalPanel();
        variantOf(panel).getJSONObject("style").put("color", "#fff");
        assertRejected("颜色写法不支持", panel);
    }

    @Test
    void rejectsUnknownControlProp() {
        JSONObject panel = minimalPanel();
        variantOf(panel).getJSONObject("controlProps").put("rounded", true);
        assertRejected("控件参数不支持", panel);
    }

    @Test
    void rejectsTooManyCondItems() {
        JSONObject panel = minimalPanel();
        JSONArray items = new JSONArray();
        for (int index = 0; index < 11; index++) {
            items.add(condItem("field", "code", "eq", "fixed", "x"));
        }
        configOf(panel).put("cond", cond("all", items));
        assertRejected("条件个数", panel);
    }

    @Test
    void rejectsCondItemWithoutRightSource() {
        JSONObject panel = minimalPanel();
        JSONObject item = condItem("field", "code", "eq", null, null);
        JSONArray items = new JSONArray();
        items.add(item);
        configOf(panel).put("cond", cond("all", items));
        assertRejected("右值来源", panel);
    }

    @Test
    void rejectsMissingCalcReference() {
        JSONObject panel = minimalPanel();
        JSONObject variant = variantOf(panel);
        variant.put("kind", "calc");
        variant.put("value", "含税金额");
        assertRejected("引用了不存在的计算列", panel);
    }

    @Test
    void rejectsCalcCycleWithChainInMessage() {
        JSONObject panel = minimalPanel();
        JSONArray calcs = new JSONArray();
        calcs.add(calc("甲", "[乙] + 1"));
        calcs.add(calc("乙", "[甲] + 1"));
        panel.put("calcs", calcs);
        assertRejected("甲", panel);
    }

    @Test
    void rejectsIllegalFormula() {
        JSONObject panel = minimalPanel();
        JSONArray calcs = new JSONArray();
        calcs.add(calc("坏公式", "[code] +"));
        panel.put("calcs", calcs);
        assertRejected("公式写法不支持", panel);
    }

    @Test
    void rejectsOversizedPanel() {
        // 每格 10 条条件、每条右值 60 字符：160 格合计远超 64KiB 上限，但每项都在各自规则之内
        JSONObject panel = grid(20, 8);
        JSONArray cells = panel.getJSONArray("cells");
        String longText = "x".repeat(60);
        int id = 1;
        for (int row = 1; row <= 20; row++) {
            for (int column = 1; column <= 8; column++) {
                JSONObject cell = cell("c" + id++, row, column);
                JSONArray items = new JSONArray();
                for (int index = 0; index < 10; index++) {
                    items.add(condItem("field", "code", "eq", "fixed", longText));
                }
                cell.getJSONObject("config").put("cond", cond("all", items));
                cells.add(cell);
            }
        }
        assertRejected("列配置过大", panel);
    }

    @Test
    void rejectsTooManyRows() {
        JSONObject panel = minimalPanel();
        panel.put("rows", 21);
        assertRejected("行数", panel);
    }

    @Test
    void rejectsTooManyColumns() {
        JSONObject panel = minimalPanel();
        JSONArray widths = new JSONArray();
        for (int index = 0; index < 9; index++) {
            widths.add(1);
        }
        panel.put("widths", widths);
        assertRejected("列数", panel);
    }

    // ---- 正向用例：反向用例证明「错的被拒」，这里证明「对的没被误拒」 ----

    /** 23 项样式白名单全部给合法值，一个键都不该被误拒 */
    @Test
    void acceptsAllSupportedStyleKeys() throws Exception {
        JSONObject panel = minimalPanel();
        JSONObject style = variantOf(panel).getJSONObject("style");
        style.put("bg", "#ffffff");
        style.put("color", "#303133");
        style.put("border", "#dcdfe6");
        style.put("borderWidth", 1);
        style.put("borderStyle", "solid");
        style.put("radius", 4);
        style.put("icon", "el-icon-document");
        style.put("iconColor", "#409eff");
        style.put("iconSize", 16);
        style.put("iconPos", "left");
        style.put("gap", 4);
        style.put("padding", 4);
        style.put("size", 14);
        style.put("weight", "bold");
        style.put("align", "right");
        style.put("badge", true);
        style.put("underline", false);
        // 四边开关是本次新增的样式键，缺省画，显式关掉也要能存
        style.put("borderTop", false);
        style.put("borderRight", true);
        style.put("borderBottom", true);
        style.put("borderLeft", true);
        style.put("strike", false);
        style.put("italic", true);
        Assertions.assertEquals(23, style.size(), "用例本身要覆盖全部 23 项样式键");
        Assertions.assertNotNull(validate(panel), "23 项样式都应被接受");
    }

    /** 右值来源是计算列，且名字确实在 calcs 里：必须放行 */
    @Test
    void acceptsCondItemReferencingExistingCalc() throws Exception {
        JSONObject panel = minimalPanel();
        JSONArray calcs = new JSONArray();
        calcs.add(calc("含税金额", "[amount] * 1.13"));
        panel.put("calcs", calcs);
        JSONArray items = new JSONArray();
        items.add(condItem("field", "amount", "gt", "calc", "含税金额"));
        configOf(panel).put("cond", cond("all", items));
        Assertions.assertNotNull(validate(panel), "右值引用已定义的计算列应通过");
    }

    /** 状态映射颜色是 6 位小写十六进制：必须放行 */
    @Test
    void acceptsTagMapWithSixDigitColors() throws Exception {
        JSONObject panel = minimalPanel();
        JSONObject variant = variantOf(panel);
        variant.put("control", "tag");
        JSONObject props = variant.getJSONObject("controlProps");
        props.put("tone", "success");
        props.put("tagMap", "已审核=#67c23a\n未审核=#909399");
        Assertions.assertNotNull(validate(panel), "6 位颜色的 tagMap 应通过");
    }

    /** 状态映射颜色不是 6 位小写十六进制：必须拒绝，文案要指出是哪个颜色（与 acceptsTagMapWithSixDigitColors 成对） */
    @Test
    void rejectsTagMapColorThatIsNotSixDigitHex() throws Exception {
        for (String illegal : new String[] {"#f00", "#ff0000aa", "红色", "#FFFFFF", "67c23a"}) {
            JSONObject panel = minimalPanel();
            JSONObject variant = variantOf(panel);
            variant.put("control", "tag");
            JSONObject props = variant.getJSONObject("controlProps");
            // tone 是合法值，所以报错只可能来自 tagMap 这一项
            props.put("tone", "success");
            props.put("tagMap", "已审核=" + illegal);
            RuntimeException error = Assertions.assertThrows(RuntimeException.class, () -> validate(panel),
                "非 6 位色号应被拒：" + illegal);
            String message = error.getMessage();
            Assertions.assertTrue(message != null && message.contains("状态颜色"),
                "报错文案要指出是哪个字段，实际：" + message);
            Assertions.assertTrue(message.contains(illegal),
                "报错文案要带上非法色号，实际：" + message);
        }
    }

    // ---- 构造与反射调用 ----

    private static String validate(JSONObject panel) throws Exception {
        Method method = STableColumnConfigServiceImpl.class
                .getDeclaredMethod("validateAndSerializePanel", JSONObject.class);
        method.setAccessible(true);
        try {
            return (String) method.invoke(new STableColumnConfigServiceImpl(), panel);
        } catch (InvocationTargetException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw ex;
        }
    }

    private static void assertRejected(String fragment, JSONObject panel) {
        RuntimeException error = Assertions.assertThrows(RuntimeException.class, () -> validate(panel));
        Assertions.assertTrue(error.getMessage() != null && error.getMessage().contains(fragment),
                "期望报错含「" + fragment + "」，实际：" + error.getMessage());
    }

    private static JSONObject minimalPanel() {
        JSONObject panel = new JSONObject();
        panel.put("kind", "layout");
        panel.put("rows", 1);
        JSONArray widths = new JSONArray();
        widths.add(1);
        panel.put("widths", widths);
        JSONArray cells = new JSONArray();
        JSONObject cell = cell("c1", 1, 1);
        cells.add(cell);
        panel.put("cells", cells);
        panel.put("calcs", new JSONArray());
        panel.put("sort", null);
        return panel;
    }

    private static JSONObject grid(int rows, int columns) {
        JSONObject panel = minimalPanel();
        panel.put("rows", rows);
        JSONArray widths = new JSONArray();
        for (int index = 0; index < columns; index++) {
            widths.add(1);
        }
        panel.put("widths", widths);
        panel.put("cells", new JSONArray());
        return panel;
    }

    private static JSONObject cell(String id, int row, int column) {
        JSONObject cell = new JSONObject();
        cell.put("id", id);
        cell.put("r", row);
        cell.put("c", column);
        cell.put("rs", 1);
        cell.put("cs", 1);
        JSONObject config = new JSONObject();
        config.put("cond", null);
        config.put("t", variant());
        config.put("f", null);
        cell.put("config", config);
        return cell;
    }

    private static JSONObject variant() {
        JSONObject variant = new JSONObject();
        variant.put("kind", "field");
        variant.put("value", "code");
        variant.put("control", "text");
        variant.put("controlProps", new JSONObject());
        variant.put("wrap", "clip");
        variant.put("style", new JSONObject());
        return variant;
    }

    /** 取最小编排里那个单元格的 t（Variant），就地改它 */
    private static JSONObject variantOf(JSONObject panel) {
        return configOf(panel).getJSONObject("t");
    }

    private static JSONObject configOf(JSONObject panel) {
        return panel.getJSONArray("cells").getJSONObject(0).getJSONObject("config");
    }

    private static JSONObject cond(String mode, JSONArray items) {
        JSONObject cond = new JSONObject();
        cond.put("mode", mode);
        cond.put("items", items);
        return cond;
    }

    private static JSONObject condItem(String lk, String left, String op, String rk, String right) {
        JSONObject item = new JSONObject();
        item.put("lk", lk);
        item.put("left", left);
        item.put("op", op);
        item.put("rk", rk);
        item.put("right", right);
        return item;
    }

    private static JSONObject calc(String name, String expression) {
        JSONObject calc = new JSONObject();
        calc.put("name", name);
        calc.put("expression", expression);
        calc.put("format", "text");
        return calc;
    }
}
