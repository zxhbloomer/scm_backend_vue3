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

    /** 状态标签的圆点与虚线描边是新增参数，必须是布尔值 */
    @Test
    void acceptsTagDotAndOutline() throws Exception {
        JSONObject panel = minimalPanel();
        variantOf(panel).put("control", "tag");
        JSONObject props = variantOf(panel).getJSONObject("controlProps");
        props.put("dot", true);
        props.put("outline", true);
        Assertions.assertNotNull(validate(panel), "圆点与描边开关应通过");
    }

    @Test
    void rejectsNonBooleanDot() {
        JSONObject panel = minimalPanel();
        variantOf(panel).put("control", "tag");
        variantOf(panel).getJSONObject("controlProps").put("dot", "yes");
        assertRejected("控件参数类型错误", panel);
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

    /** 样式白名单里的键全部给合法值，一个键都不该被误拒 */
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
        style.put("paddingX", 8);
        style.put("paddingY", 2);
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
        Assertions.assertEquals(25, style.size(), "用例本身要覆盖 25 项样式键");
        Assertions.assertNotNull(validate(panel), "25 项样式都应被接受");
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

    // ---- 列级样式与边框取值：整列外观复用同一套样式校验 ----

    /** 列级样式跟着面板顶层 style 一起存，合法值必须通过 */
    @Test
    void acceptsColumnStyleOnPanel() throws Exception {
        JSONObject panel = minimalPanel();
        JSONObject style = new JSONObject();
        style.put("bg", "#f6f9fe");
        style.put("border", "#dbe7f5");
        style.put("borderWidth", 1);
        style.put("borderStyle", "solid");
        style.put("radius", 6);
        panel.put("style", style);
        Assertions.assertNotNull(validate(panel), "合法列级样式应通过");
    }

    /** 没有列级样式的老面板照旧通过 */
    @Test
    void acceptsPanelWithoutColumnStyle() throws Exception {
        JSONObject panel = minimalPanel();
        panel.remove("style");
        Assertions.assertNotNull(validate(panel), "没有列级样式应通过");
    }

    @Test
    void rejectsColumnStyleColorThatIsNotSixDigitHex() {
        JSONObject panel = minimalPanel();
        JSONObject style = new JSONObject();
        style.put("bg", "#fff");
        panel.put("style", style);
        assertRejected("颜色写法不支持", panel);
    }

    @Test
    void rejectsColumnStyleRadiusBeyondRange() {
        JSONObject panel = minimalPanel();
        JSONObject style = new JSONObject();
        style.put("radius", 21);
        panel.put("style", style);
        assertRejected("样式取值越界：radius", panel);
    }

    /** 整列外观也能设横竖内边距，把内容从边框边缘推开 */
    @Test
    void acceptsColumnStylePadding() throws Exception {
        JSONObject panel = minimalPanel();
        JSONObject style = new JSONObject();
        style.put("paddingX", 10);
        style.put("paddingY", 8);
        panel.put("style", style);
        Assertions.assertNotNull(validate(panel), "整列外观的内边距应通过");
    }

    /** 整列外观的内边距同样受范围约束 */
    @Test
    void rejectsColumnStylePaddingXBeyondRange() {
        JSONObject panel = minimalPanel();
        JSONObject style = new JSONObject();
        style.put("paddingX", 41);
        panel.put("style", style);
        assertRejected("样式取值越界：paddingX", panel);
    }

    /** 横竖内边距各自有范围，超过 40 要报出是哪个方向 */
    @Test
    void rejectsPaddingXBeyondRange() {
        JSONObject panel = minimalPanel();
        variantOf(panel).getJSONObject("style").put("paddingX", 41);
        assertRejected("样式取值越界：paddingX", panel);
    }

    @Test
    void rejectsPaddingYBeyondRange() {
        JSONObject panel = minimalPanel();
        variantOf(panel).getJSONObject("style").put("paddingY", -1);
        assertRejected("样式取值越界：paddingY", panel);
    }

    /** 字号、内边距这些只管格子内部，写进整列样式不生效，必须拒收 */
    @Test
    void rejectsColumnStyleKeyOnlyForCell() {
        JSONObject panel = minimalPanel();
        JSONObject style = new JSONObject();
        style.put("padding", 4);
        panel.put("style", style);
        assertRejected("样式字段不支持：padding", panel);
    }

    /** 外观作用层：整列一块是缺省，显式写 column 也要通过 */
    @Test
    void acceptsStyleScopeColumn() throws Exception {
        JSONObject panel = minimalPanel();
        panel.put("styleScope", "column");
        Assertions.assertNotNull(validate(panel), "外观范围 column 应通过");
    }

    /** 每个格子各自一块时，外观并进格子，面板结构与整列一致 */
    @Test
    void acceptsStyleScopeCell() throws Exception {
        JSONObject panel = minimalPanel();
        JSONObject style = new JSONObject();
        style.put("bg", "#fbfcfe");
        style.put("borderWidth", 1);
        style.put("radius", 8);
        panel.put("style", style);
        panel.put("styleScope", "cell");
        Assertions.assertNotNull(validate(panel), "外观范围 cell 应通过");
    }

    /** 只认这两层，别的取值存进去也画不出来 */
    @Test
    void rejectsUnknownStyleScope() {
        JSONObject panel = minimalPanel();
        panel.put("styleScope", "block");
        assertRejected("外观范围不支持：block", panel);
    }

    @Test
    void rejectsColumnStyleUnknownKey() {
        JSONObject panel = minimalPanel();
        JSONObject style = new JSONObject();
        style.put("shadow", "#000000");
        panel.put("style", style);
        assertRejected("样式字段不支持", panel);
    }

    /** 线型只有实线、虚线、点线三种 */
    @Test
    void acceptsEachSupportedBorderStyle() throws Exception {
        for (String line : new String[] {"solid", "dashed", "dotted"}) {
            JSONObject panel = minimalPanel();
            variantOf(panel).getJSONObject("style").put("borderStyle", line);
            Assertions.assertNotNull(validate(panel), "线型应通过：" + line);
        }
    }

    @Test
    void rejectsUnsupportedBorderStyle() {
        JSONObject panel = minimalPanel();
        variantOf(panel).getJSONObject("style").put("borderStyle", "double");
        assertRejected("线型不支持：double", panel);
    }
    /** 色点开关与色点颜色是格子样式的新键，取值合规则通过 */
    @Test
    void acceptsDotStyle() throws Exception {
        JSONObject panel = minimalPanel();
        JSONObject style = variantOf(panel).getJSONObject("style");
        style.put("dot", true);
        style.put("dotColor", "#606266");
        Assertions.assertNotNull(validate(panel), "色点样式应通过");
    }

    /** 色点颜色与其它颜色键同一套写法，也同一套报错 */
    @Test
    void rejectsDotColorThatIsNotSixDigitHex() {
        JSONObject panel = minimalPanel();
        variantOf(panel).getJSONObject("style").put("dotColor", "606266");
        assertRejected("颜色写法不支持：606266", panel);
    }

    /** 色点开关只认布尔，写成字符串存进去渲染层当没开 */
    @Test
    void rejectsDotFlagThatIsNotBoolean() {
        JSONObject panel = minimalPanel();
        variantOf(panel).getJSONObject("style").put("dot", "yes");
        assertRejected("色点开关取值必须是 true 或 false：dot", panel);
    }

    /** 列级样式走同一条线型校验 */
    @Test
    void rejectsUnsupportedColumnBorderStyle() {
        JSONObject panel = minimalPanel();
        JSONObject style = new JSONObject();
        style.put("borderStyle", "double");
        panel.put("style", style);
        assertRejected("线型不支持：double", panel);
    }

    /** 空串表示这一项不设，交给渲染默认，不能被当成非法线型 */
    @Test
    void acceptsEmptyBorderStyleAsUnset() throws Exception {
        JSONObject panel = minimalPanel();
        variantOf(panel).getJSONObject("style").put("borderStyle", "");
        Assertions.assertNotNull(validate(panel), "空串线型应按未设处理");
    }

    /** 四个边只认 true/false，四种组合都要能存 */
    @Test
    void acceptsBooleanBorders() throws Exception {
        JSONObject panel = minimalPanel();
        JSONObject style = variantOf(panel).getJSONObject("style");
        style.put("borderTop", true);
        style.put("borderRight", false);
        style.put("borderBottom", true);
        style.put("borderLeft", false);
        Assertions.assertNotNull(validate(panel), "布尔四边应通过");
    }

    /** 关掉的边用 null 表示没设，仍按画处理 */
    @Test
    void acceptsNullBordersAsUnset() throws Exception {
        JSONObject panel = minimalPanel();
        JSONObject style = variantOf(panel).getJSONObject("style");
        for (String key : new String[] {"borderTop", "borderRight", "borderBottom", "borderLeft"}) {
            style.put(key, null);
        }
        Assertions.assertNotNull(validate(panel), "四边为 null 应按未设处理");
    }

    /** "true" 是字符串不是布尔：直连接口写错要报出是哪个键 */
    @Test
    void rejectsStringBorders() {
        for (String key : new String[] {"borderTop", "borderRight", "borderBottom", "borderLeft"}) {
            JSONObject panel = minimalPanel();
            variantOf(panel).getJSONObject("style").put(key, "true");
            assertRejected("边框四边取值必须是 true 或 false：" + key, panel);
        }
    }

    /** 头像参数：九个键全部合法时应通过 */
    @Test
    void acceptsAvatarProps() throws Exception {
        JSONObject panel = minimalPanel();
        variantOf(panel).put("control", "avatar");
        JSONObject props = variantOf(panel).getJSONObject("controlProps");
        props.put("size", 24);
        props.put("shape", "square");
        props.put("bg", "#115aa5");
        props.put("bgAlpha", 20);
        props.put("fill", "solid");
        props.put("extract", "company");
        props.put("coreField", "supplier_name");
        props.put("imageField", "logo_url");
        props.put("avatarOnly", true);
        Assertions.assertNotNull(validate(panel), "头像九参数应通过");
    }

    @Test
    void rejectsAvatarAlphaBeyondRange() {
        JSONObject panel = avatarPanel();
        propsOf(panel).put("bgAlpha", 120);
        assertRejected("控件参数越界", panel);
    }

    @Test
    void rejectsAvatarBadBgColor() {
        JSONObject panel = avatarPanel();
        propsOf(panel).put("bg", "#115aa");
        assertRejected("颜色写法不支持", panel);
    }

    @Test
    void rejectsAvatarUnknownShape() {
        JSONObject panel = avatarPanel();
        propsOf(panel).put("shape", "circle2");
        assertRejected("头像形状不支持", panel);
    }

    @Test
    void rejectsAvatarUnknownExtract() {
        JSONObject panel = avatarPanel();
        propsOf(panel).put("extract", "domain");
        assertRejected("取字规则不支持", panel);
    }

    @Test
    void rejectsAvatarUnknownFill() {
        JSONObject panel = avatarPanel();
        propsOf(panel).put("fill", "ghost");
        assertRejected("头像填充不支持", panel);
    }

    @Test
    void rejectsAvatarNonBooleanOnly() {
        JSONObject panel = avatarPanel();
        propsOf(panel).put("avatarOnly", "yes");
        assertRejected("控件参数类型错误：avatarOnly", panel);
    }

    @Test
    void rejectsAvatarLongCoreField() {
        JSONObject panel = avatarPanel();
        propsOf(panel).put("coreField", "x".repeat(65));
        assertRejected("字段名过长", panel);
    }

    /** 头像最小编排：把唯一那格的控件换成头像 */
    private static JSONObject avatarPanel() {
        JSONObject panel = minimalPanel();
        variantOf(panel).put("control", "avatar");
        return panel;
    }

    private static JSONObject propsOf(JSONObject panel) {
        return variantOf(panel).getJSONObject("controlProps");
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
